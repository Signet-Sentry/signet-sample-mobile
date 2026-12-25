# Larkspur: a sample shop for iPhone and Android

A made-up outdoor shop as two native apps, SwiftUI and Jetpack Compose, and the small server behind them. Read it to see where Signet
goes in an app of your own, run it with your test keys, and copy what you need (MIT license).

| What the customer does | What the app does | What the server asks Signet |
|---|---|---|
| Creates an account | Collects a session ID and sends it along | `check` with the event `signup`, and `checkEmail` |
| Signs in | The same | `check` with `login`, and `checkTrustedDevice`. A phone it does not know gets a code, then `trustDevice` |
| Orders | The same | `check` with `checkout`, the amount and the order's ID |
| Shows an ID, on a review or for an 18+ item | Opens Signet's page with `presentVerification` | `createVerification`, then `verification` for the outcome |

The secret key stays on the server, and so does every decision: an app is told what happens next, never why. When Signet does not answer
in time, the shop carries on without it.

## 1. Start the server

Node.js 22 or later. Your two test keys are in the [dashboard](https://signetsentry.com/dashboard) under API keys, on every plan.

```sh
cd server
cp .env.example .env     # put the two test keys in it
npm install
npm start
```

## 2. Run an app

- **iPhone**: open `ios/Larkspur.xcodeproj` in Xcode 16 or later and run it on a simulator (iOS 17 or later). Xcode fetches the Signet SDK.
- **Android**: open the `android` folder in a current Android Studio and run it on an emulator (Android 8 or later). Without Studio:
  `./gradlew installDebug`, with JDK 17 or later and `ANDROID_HOME` set.

Both find the server by themselves. It keeps everything in memory, so a restart starts over.

## 3. See the other ways it can go

With test keys nothing is real: the ID page offers you the outcomes instead of a camera, and every phone is fine. To see the rest:

| Do this | You see |
|---|---|
| Sign up as `test_deny@example.com` or `test_block@example.com` | The account is refused |
| Sign up as `test_review@example.com` and order something | An ID is asked for first |
| Sign out, and sign in as `test_review@example.com` | A code is asked for: 123456 |
| Order the folding camp knife | An ID is asked for, because it is for people over 18 |
| Pick another outcome on the ID page | A declined order, or one that waits until somebody has looked at the ID |

The server's terminal prints what Signet answered each time. The app never sees that.

`WalkThrough` in both projects goes from sign-up to a finished ID check and back by itself. Run it from Xcode (Product, Test) or with
`./gradlew connectedDebugAndroidTest`, while the server runs with test keys. On a new emulator, open Chrome once before that and get past
its welcome screens.

## 4. On your own phone

Put the phone on the same Wi-Fi as your computer. The app asks where the shop is: type the address the server printed.

- **iPhone**: in Xcode, under Signing & Capabilities, choose your team and change the bundle ID to one of your own. The first time, iOS
  asks whether the app may find devices on your network. Allow it, then tap "Open the shop" again.
- **Android**: `./gradlew installRelease` with the phone connected.

## 5. With live keys

The camera opens with live keys only, and live checks count towards your plan.

1. Put a pair of live keys in `.env`.
2. If the site key has a list of allowed origins, add `app:com.example.larkspur` to it, or `app:` and your own bundle ID.
3. In the dashboard under Identity, then Settings, add `com.example.larkspur` to "Your apps' URL schemes". It is the server's `APP_SCHEME`.
4. Use a real phone and a release build. In Xcode, choose Release under Product, Scheme, Edit Scheme, Run, and open the app from the
   Home Screen.

The code for a sign-in from a new phone is then a random one, printed in the server's terminal.

## In your own app

| Copy | From |
|---|---|
| Collecting a session ID, and going on without one | `session()` in `ShopModel.swift` and `ShopModel.kt` |
| Showing the ID page and coming back from it | `checkId()` in `ShopModel.swift` and `MainActivity.kt` |
| The calls to Signet and what to do with each answer | `server/server.mjs` |
| The activity that brings a person back (Android) | `AndroidManifest.xml`, with your own package name |

The rest stands in for what you have: a database, payment, sending the code, https. Also listen for the
[webhook](https://signetsentry.com/guide/webhooks) `verification.completed`, which arrives even when somebody never comes back to the
app. If your server is behind a proxy, give `check` the customer's address as `ip`.

Guides: [mobile apps](https://signetsentry.com/guide/mobile) · [ID verification](https://signetsentry.com/guide/verify) ·
[trusted devices](https://signetsentry.com/guide/trusted-devices) · [test mode](https://signetsentry.com/guide/test-mode)
