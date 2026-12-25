import Foundation
import Observation
import Signet
import UIKit

/// What the screens show, and the four things a customer does: sign up, sign in, order, and show an ID.
@MainActor @Observable
final class ShopModel {
    private(set) var store: Storefront?
    private(set) var customer: String?
    /// A sign-in that waits for the code the shop sent.
    private(set) var codeFor: String?
    private(set) var bag: [String: Int] = [:]
    private(set) var order: Order?
    private(set) var busy = false
    private(set) var message: String?

    /// Where the shop's server is. A simulator finds your Mac at localhost.
    private(set) var address = UserDefaults.standard.string(forKey: "address") ?? "http://localhost:8787"

    private var shop: Shop?
    /// One client for the whole app. It needs the public site key, which this shop's server hands out; yours can be built in.
    private var signet: SignetClient?

    /// Opens the shop at `address`, as the customer who was signed in there.
    func open(_ address: String) async {
        await work {
            let typed = address.trimmingCharacters(in: .whitespaces)
            self.address = typed.contains("://") ? typed : "http://\(typed)"
            store = nil
            guard let url = URL(string: self.address) else { throw URLError(.badURL) }
            let shop = Shop(address: url, token: Token.saved)
            let store = try await shop.open()
            UserDefaults.standard.set(self.address, forKey: "address")
            signet = SignetClient(siteKey: store.signet.siteKey, baseURL: store.signet.baseUrl, appId: Bundle.main.bundleIdentifier!, timeout: 3)
            self.shop = shop
            self.store = store
            // iOS may close an app while its ID check is open. The server still knows the order, so pick it up from there.
            guard shop.token != nil else { return }
            do {
                let me = try await shop.me()
                customer = me.firstName
                order = me.order
            } catch let refusal as ShopError where refusal.status == 401 {
                signOut()   // the server has forgotten this sign-in, so the shop starts over
            }
        }
    }

    /// What Signet is told about this phone, as a session ID for the shop's server. Nil when it does not come within three seconds: the
    /// shop goes on without it, because a customer never waits for a fraud check and is never turned away for want of one.
    private func session() async -> String? {
        try? await signet?.collect()
    }

    func signUp(firstName: String, lastName: String, email: String, password: String) async {
        await work { welcome(try await shop?.signUp(firstName: firstName, lastName: lastName, email: email, password: password, session: await session())) }
    }

    func logIn(email: String, password: String) async {
        await work { welcome(try await shop?.logIn(email: email, password: password, session: await session())) }
    }

    func enter(code: String) async {
        guard let codeFor else { return }
        await work { welcome(try await shop?.enter(code: code, for: codeFor, phone: UIDevice.current.model)) }
    }

    private func welcome(_ signIn: SignIn?) {
        codeFor = signIn?.login
        guard let token = signIn?.token else { return }
        shop?.token = token
        Token.saved = token
        customer = signIn?.firstName
    }

    func signOut() {
        Token.saved = nil
        shop?.token = nil
        customer = nil
        codeFor = nil
        bag = [:]
        order = nil
        message = nil
    }

    /// Another one of `product`, or one less.
    func put(_ product: Product, _ more: Int) {
        let quantity = min(max((bag[product.id] ?? 0) + more, 0), 20)
        bag[product.id] = quantity == 0 ? nil : quantity
    }

    func placeOrder() async {
        await work {
            order = try await shop?.place(bag, session: await session())
            bag = [:]
        }
    }

    /// Shows Signet's page over the app. It asks for the camera by itself, so the app needs no camera permission of its own.
    func checkId() async {
        await work {
            guard let order, let check = try await shop?.startIdCheck(for: order) else { return }
            var problem: String?
            do {
                _ = try await presentVerification(check.url, callbackScheme: check.callbackScheme)
            } catch SignetVerificationError.cancelled {
                // Closed early. The check stays open, and so does the order.
            } catch {
                problem = "The ID check could not open. Try again in a minute."
            }
            // Done or closed early, the next step is the same. The ID that comes back is only a hint, so nothing here relies on it.
            try await readOrder()
            message = problem
        }
    }

    /// How an ID check ended is not the phone's to say: ask the shop's server, which asks Signet.
    private func readOrder() async throws {
        for _ in 0...20 {
            guard let id = order?.id else { return }
            order = try await shop?.order(id)
            guard order?.status == .checking else { return }
            try await Task.sleep(for: .seconds(2))
        }
    }

    func lookAgain() async {
        await work { try await readOrder() }
    }

    func closeOrder() {
        order = nil
        message = nil
    }

    /// Runs one thing at a time, and shows what went wrong.
    private func work(_ block: () async throws -> Void) async {
        guard !busy else { return }
        busy = true
        message = nil
        do {
            try await block()
        } catch let refusal as ShopError {
            if refusal.status == 401, shop?.token != nil { signOut() }   // the server has forgotten this sign-in
            message = refusal.message
        } catch {
            message = "The shop's server did not answer at \(address)."
        }
        busy = false
    }
}
