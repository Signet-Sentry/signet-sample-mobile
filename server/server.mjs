// Larkspur's server: the half of the sample that holds the secret key. The iPhone and Android apps talk to this server, and only this
// server asks Signet for decisions. An app is told what happens next ("placed", "show your ID"), never why.
//
//   cp .env.example .env      then put your two test keys in it
//   npm install
//   npm start
//
// Every call to `signet` below is one to copy. The rest stands in for the shop you already have: customers and orders are kept in
// memory, so a restart starts over, and no payment is taken.
import http from 'node:http';
import { randomBytes, randomInt, randomUUID, scryptSync, timingSafeEqual } from 'node:crypto';
import { networkInterfaces } from 'node:os';
import { Signet } from '@signetsentry/server';

const { SIGNET_SITE_KEY = '', SIGNET_SECRET_KEY = '', SIGNET_BASE_URL = 'https://signetsentry.com', APP_SCHEME = 'com.example.larkspur', PORT = '8787' } = process.env;
const TEST = SIGNET_SECRET_KEY.startsWith('sk_test_');
if (!/^sk_(test|live)_/.test(SIGNET_SECRET_KEY) || !SIGNET_SITE_KEY.startsWith(TEST ? 'pk_test_' : 'pk_live_')) {
  console.error('Put a pair of keys in .env: pk_test_... with sk_test_..., or pk_live_... with sk_live_...');
  process.exit(1);
}

// One client for the whole server. A customer waits for these answers, so it gives up early and the shop carries on without one.
const signet = new Signet({ secretKey: SIGNET_SECRET_KEY, baseUrl: SIGNET_BASE_URL, timeoutMs: 3000, maxRetries: 1 });

const PRODUCTS = [
  { id: 'pack', name: 'Trailhead 40L pack', price: 129 },
  { id: 'base', name: 'Merino base layer', price: 64 },
  { id: 'stove', name: 'Camp stove', price: 49 },
  { id: 'knife', name: 'Folding camp knife', price: 38, min_age: 18 },
];
const customers = new Map();   // email -> customer
const signedIn = new Map();    // the token an app keeps -> customer
const logins = new Map();      // a sign-in that waits for its code
const orders = new Map();      // id -> order

// ------------------------------------------------------------------------------------------------------------- sign up

async function signUp(req) {
  const first_name = text(req.body.first_name), last_name = text(req.body.last_name), email = address(req.body.email), password = String(req.body.password ?? '');
  if (!first_name || !last_name || !email || password.length < 8) throw new Refused(400, 'Fill in your name, your email and a password of 8 characters or more.');
  if (customers.has(email)) throw new Refused(409, 'There is an account with that email already. Sign in instead.');

  // Two questions at once: is this phone all right, and is this address a real person's inbox?
  const id = 'cust_' + randomUUID(), sessionId = sessionOf(req, email);
  const [visit, inbox] = await Promise.all([
    signet.check(req, { event: 'signup', userId: id, email, sessionId }),
    signet.checkEmail(email, { sessionId }).catch(noAnswer),
  ]);
  log('Sign-up, phone', visit);
  log('Sign-up, email', inbox);
  if (visit.decision === 'deny' || inbox?.decision === 'deny') throw new Refused(403, 'We could not open an account with these details.');

  // Review: let them in, and ask for an ID before their first order goes out.
  const customer = { id, first_name, last_name, email, password: hash(password), asked_for_id: visit.decision === 'review' || inbox?.decision === 'review' };
  customers.set(email, customer);
  return signIn(customer);
}

// ------------------------------------------------------------------------------------------------------------- sign in

async function logIn(req) {
  const email = address(req.body.email), customer = customers.get(email), sessionId = sessionOf(req, email);
  const visit = await signet.check(req, { event: 'login', userId: customer?.id, email, sessionId });
  log('Sign-in', visit);
  if (visit.decision === 'deny') throw new Refused(403, 'We could not sign you in. Write to help@larkspur.example and we will look at it.');
  if (!matches(String(req.body.password ?? ''), customer?.password ?? NOBODY) || !customer) throw new Refused(401, 'That email and password do not go together.');

  // A phone this customer has proved themselves on goes straight in. Any other one, or a review, gets a code first.
  const phone = sessionId && await signet.checkTrustedDevice(customer.id, { sessionId }).catch(noAnswer);
  if (visit.decision === 'allow' && phone?.next_step === 'allow') return signIn(customer);

  const login = randomUUID(), code = TEST ? '123456' : String(randomInt(1_000_000)).padStart(6, '0');
  logins.set(login, { customer, code, sessionId, tries: 5, until: Date.now() + 10 * 60_000 });
  console.log(`Code for ${email}: ${code}`);   // yours goes out by email or SMS
  return { login };
}

async function enterCode(req) {
  const login = logins.get(req.body.login);
  if (!login || login.until < Date.now() || login.tries-- === 0) {
    logins.delete(req.body.login);
    throw new Refused(410, 'That code has run out. Sign in again.');
  }
  if (text(req.body.code) !== login.code) throw new Refused(400, 'That is not the code we sent.');
  logins.delete(req.body.login);

  // They have just proved who they are on this phone: remember it, and the next sign-in here needs no code.
  if (login.sessionId) await signet.trustDevice(login.customer.id, { sessionId: login.sessionId, label: text(req.body.phone) || undefined }).catch(noAnswer);
  return signIn(login.customer);
}

function signIn(customer) {
  const token = randomBytes(32).toString('base64url');
  signedIn.set(token, customer);
  return { token, first_name: customer.first_name };
}

// ------------------------------------------------------------------------------------------------------------- check out

async function placeOrder(req, customer) {
  const items = (Array.isArray(req.body.items) ? req.body.items : []).map((i) => ({ product: PRODUCTS.find((p) => p.id === i?.id), quantity: i?.quantity }));
  if (!items.length || items.some((i) => !i.product || !Number.isInteger(i.quantity) || i.quantity < 1 || i.quantity > 20)) throw new Refused(400, 'There is nothing in that bag we can sell you.');

  // The prices are the shop's own: never take a total from an app.
  const total = items.reduce((sum, i) => sum + i.product.price * i.quantity, 0), min_age = Math.max(0, ...items.map((i) => i.product.min_age ?? 0));
  const order = { id: 'ord_' + randomUUID(), customer, total, min_age, status: 'placed', sessionId: sessionOf(req, customer.email) };
  const visit = await signet.check(req, { event: 'checkout', userId: customer.id, email: customer.email, amount: total, currency: 'USD', transactionId: order.id, sessionId: order.sessionId });
  log(`Order of $${total}`, visit);

  // An ID settles a review, and an 18+ item needs one whatever the answer is. Once a customer has shown theirs, that is enough.
  if (visit.decision === 'deny') order.status = 'declined';
  else if (!(customer.shown_id >= min_age) && (visit.decision === 'review' || customer.asked_for_id || min_age > 0)) order.status = 'needs_id';
  orders.set(order.id, order);
  return view(order);
}

// ------------------------------------------------------------------------------------------------------------- show an ID

async function startIdCheck(req, customer, order) {
  await settle(order);
  if (order.status !== 'needs_id') throw new Refused(409, 'This order does not need an ID any more.');
  // Closed half way, a check stays open, and the same link opens it again.
  order.check ??= await signet.createVerification({
    reference: customer.id, checks: ['document', 'selfie'], minAge: order.min_age || undefined,
    expected: { first_name: customer.first_name, last_name: customer.last_name },
    sessionId: order.sessionId, returnUrl: `${APP_SCHEME}://verified`,
  });
  return { id: order.check.id, url: order.check.url, callback_scheme: APP_SCHEME };
}

/**
 * Asks Signet how the order's ID check ended and moves the order on. An app only ever says "they are back": the outcome comes from here.
 * In your own shop also listen for the verification.completed webhook, which arrives when they never come back to the app.
 */
async function settle(order) {
  if (!order.check || order.status === 'placed' || order.status === 'declined') return;
  const { status } = await signet.verification(order.check.id);
  console.log(`ID check: ${status}`);
  order.status = { approved: 'placed', in_review: 'held', declined: 'declined', processing: 'checking' }[status] ?? 'needs_id';
  if (status === 'approved') order.customer.shown_id = Math.max(order.customer.shown_id ?? 0, order.min_age);
  if (status === 'expired' || status === 'canceled') order.check = undefined;   // the next try gets a new link
}

async function readOrder(req, customer, order) {
  await settle(order);
  return view(order);
}

/** Who is signed in, and the order that still waits for an ID: a phone may close an app while its camera page is open. */
async function me(req, customer) {
  const order = [...orders.values()].findLast((o) => o.customer === customer && ['needs_id', 'checking', 'held'].includes(o.status));
  if (order) await settle(order).catch(noAnswer);
  return { first_name: customer.first_name, order: order ? view(order) : null };
}

const view = (order) => ({ id: order.id, status: order.status, total: order.total, min_age: order.min_age });

// ------------------------------------------------------------------------------------------------------------- helpers

/** The session ID the app collected. Test keys always collect test_allow, so an address that starts with test_review or test_deny shows you the other ways it can go. */
const sessionOf = (req, email) => (TEST && /^test_(review|deny)/.exec(email)?.[0]) || text(req.body.signet_session_id) || undefined;
/** Signet did not answer. That is not the customer's fault, so the shop carries on as it would without it. */
const noAnswer = (e) => { console.warn(`Signet did not answer (${e.code}): ${e.message}`); };
/** For your eyes, in this terminal. The app is never sent any of it. */
const log = (what, r) => { if (r && r.checked !== false) console.log(`${what}: ${r.decision}, risk ${r.risk_score}${r.reason_codes.length ? ', ' + r.reason_codes.join(' ') : ''}`); };

const text = (v) => (typeof v === 'string' ? v.trim().slice(0, 200) : '');
const address = (v) => (/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(text(v)) ? text(v).toLowerCase() : '');
const hash = (password, salt = randomBytes(16)) => ({ salt, key: scryptSync(password, salt, 32) });
const matches = (password, { salt, key }) => timingSafeEqual(hash(password, salt).key, key);
const NOBODY = hash(randomUUID());   // checked when there is no such customer, so both answers take as long

/** What the person reads in the app. */
class Refused extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

async function readBody(req) {
  let raw = '';
  for await (const part of req) if ((raw += part).length > 16_384) throw new Refused(413, 'That is too much at once.');
  try { return Object(JSON.parse(raw || '{}')); } catch { throw new Refused(400, 'That was not JSON.'); }
}

// ------------------------------------------------------------------------------------------------------------- routes

const open = {
  // The site key is public. Your app can have it built in; this one asks, so the same build works with test and live keys.
  'GET /api/shop': () => ({ products: PRODUCTS, test: TEST, signet: { site_key: SIGNET_SITE_KEY, base_url: SIGNET_BASE_URL } }),
  'POST /api/signup': signUp,
  'POST /api/login': logIn,
  'POST /api/login/code': enterCode,
};
const members = {
  'GET /api/me': me,
  'POST /api/orders': placeOrder,
  'GET /api/orders/:id': readOrder,
  'POST /api/orders/:id/id-check': startIdCheck,
};

async function answer(req) {
  const path = new URL(req.url, 'http://shop').pathname, id = /^\/api\/orders\/([^/]+)/.exec(path)?.[1];
  const route = `${req.method} ${id ? path.replace(id, ':id') : path}`;
  if (!open[route] && !members[route]) throw new Refused(404, 'There is no such page.');
  req.body = await readBody(req);
  if (open[route]) return open[route](req);

  const customer = signedIn.get(/^Bearer (.+)$/.exec(req.headers.authorization ?? '')?.[1]);
  if (!customer) throw new Refused(401, 'Sign in first.');
  const order = orders.get(id);
  if (id && order?.customer !== customer) throw new Refused(404, 'There is no such order.');   // also when it is somebody else's
  return members[route](req, customer, order);
}

http.createServer(async (req, res) => {
  let status = 200, body;
  try { body = await answer(req); } catch (e) {
    if (!(e instanceof Refused)) console.error(e);
    status = e instanceof Refused ? e.status : 502;
    body = { message: e instanceof Refused ? e.message : 'Something went wrong on our side. Try again in a minute.' };
  }
  res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify(body));
}).listen(Number(PORT), () => {
  const here = Object.values(networkInterfaces()).flat().filter(({ family, internal }) => family === 'IPv4' && !internal).map(({ address }) => address);
  console.log(`Larkspur is open, with ${TEST ? 'test' : 'LIVE'} keys.`);
  console.log(`  On a simulator or an emulator there is nothing to set. On a phone on the same Wi-Fi, type ${here.map((h) => `${h}:${PORT}`).join(' or ')}`);
});
