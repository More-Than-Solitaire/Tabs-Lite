# Releasing the iOS app: what only the maintainer can do

The iOS app builds and its tests run in CI without any of this: CI uses the Firebase emulators (INTEGRATION.md
section 7), and the services below stay off or unavailable until they're set up. Each item says where its value goes. Values that aren't secrets go in
`ios/project.yml` (or a gitignored `ios/Local.xcconfig` if you'd rather not commit them); files go where noted.

## Which edition

The `TabsLite Free` scheme builds the edition with nothing to buy (INTEGRATION.md, "Two editions"), and `TabsLite` the
full one with Tabs Lite Pro. Both have the bundle ID `com.gbros.tabslite`, so release one of them at a time.

The free edition can be published by a nonprofit whose membership fee Apple
[waives](https://developer.apple.com/help/account/membership/fee-waivers/). The nonprofit has to be a legal entity
recognized by its government (the IRS in the US), not an individual or a single-person business. It must not have signed
the Paid Applications Agreement or sell digital goods or services through any of its apps. Releasing the full edition
from that account needs that agreement, which ends the waiver.

For the free edition, skip the items below about In-App Purchase, the subscription and the App Store functions.

## Checklist

- [ ] **Apple developer team and bundle ID.** Set `DEVELOPMENT_TEAM` in `project.yml` to the team ID, and register
  the bundle ID `com.gbros.tabslite` (App ID) with the **Associated Domains**, **Sign in with Apple** and
  **In-App Purchase** capabilities. Signing is automatic (`CODE_SIGN_STYLE: Automatic`); CI builds unsigned.
- [ ] **Universal Links.** Replace `TEAMID` in `web/public/.well-known/apple-app-site-association` with the team ID
  and deploy the web app (it's served as `application/json`, see `firebase.json`). The app already has
  `applinks:tabslite.com`.
- [ ] **Passkeys.** Once the team ID is in the deployed association file (its `webcredentials` too), set `TABSLITE_PASSKEYS` to
  `YES` in `project.yml`, and try them on a real iPhone, which nobody has yet: add one in the app and sign in with it on
  tabslite.com, and the other way round. The app already has `webcredentials:tabslite.com`, and the backend needs nothing.
- [x] **Register the iOS app in Firebase.** Done: "Tabs Lite iOS" (`1:442430777802:ios:8be7845186f70a9255c733`), with
  its `GoogleService-Info.plist` committed in `ios/TabsLite`. Still to do once the team ID exists: add the team ID (and
  later the App Store ID) to the app in the Firebase console, so Hosting serves the association file for
  `tabslite.firebaseapp.com`, which email sign-in links open through (`applinks:tabslite.firebaseapp.com`).
- [x] **Google sign-in.** Done: the plist has the iOS OAuth client, and `TABSLITE_GOOGLE_REVERSED_CLIENT_ID` in
  `project.yml` is its `REVERSED_CLIENT_ID`.
- [x] **Sign in with Apple in Firebase Auth.** Done: the Apple provider is on (native iOS sign-in needs no Services
  ID or key). The app still needs the Sign in with Apple capability on its App ID (team item above).
- [ ] **Sign in with Apple key.** Create a key with Sign in with Apple in the Apple developer account, and enter its
  team ID, key ID and private key in the Apple provider's settings in Firebase Auth. Deleting an account needs it to
  revoke the account's Apple tokens, which App Review requires (`AppleTokenRevocation`). Without it accounts are still
  deleted, but the tokens aren't revoked, and Sentry gets an `account.revoke_apple` warning.
- [ ] **Email link sign-in.** Add the iOS bundle ID to the email link settings if the console asks for it (the app
  sends `ActionCodeSettings` with the iOS bundle ID and the Android package).
- [ ] **App Store Connect subscription.** Create the app, a subscription group "Tabs Lite Pro" and an auto-renewable
  subscription with product ID `tabslite_pro_yearly`, one year, at $8.99 (the price the Android listing and
  `ios/StoreKit/TabsLitePro.storekit` use), and in the same group `tabslite_pro_monthly`, one month, at $0.99. Turn on App Store Server Notifications V2 to the backend's endpoint
  once it exists (INTEGRATION.md, "App Store purchases").
- [ ] **Backend.** Deploy the App Store functions tabslite-backend is building (`linkAppStorePurchase`,
  `onAppStoreNotification`; INTEGRATION.md, "App Store purchases"); Pro can't be bought on iOS before that. Add the
  iOS Firestore calls (INTEGRATION.md, section 7) to `CLIENT_OPERATIONS` in tabslite-backend.
- [x] **Sentry.** Done: project `ios` in org `more-than-solitaire`; its DSN is `SENTRY_DSN` in `project.yml` (CI builds
  with it empty, so Sentry is off there).
- [ ] **Casting.** Try it on a real iPhone with a Google Cast TV and with a TV browser showing tabslite.com/cast:
  the simulator tests connect over the web view's WebRTC only inside the app.
- [ ] **dSYM uploads** for symbolicated crashes, once there's an iOS release workflow: `sentry-cli debug-files upload`
  (org `more-than-solitaire`, project `ios`) with the `SENTRY_AUTH_TOKEN` secret, which exists only in the GitHub
  environments `release` and `web-production`. Run the upload job in the `release` environment (or add the secret to
  a new iOS environment); never expose it to PR workflows.
- [ ] **App Store listing**: screenshots, privacy details (the same data as the Android Data safety form), and the
  microphone usage text in `project.yml` (`NSMicrophoneUsageDescription`). The privacy details must match the
  apps' privacy manifests (`ios/PrivacyManifests`, one per edition): both list the Sentry diagnostics and usage
  statistics (not linked to the user) and the account data (linked), and only the full edition's lists purchases. Both
  declare the required-reason APIs they use (file timestamps for SQLite and Kotlin/Native, and the system boot time for measuring elapsed time). Update them when the privacy policy
  (`web/src/content/privacy.md`) or the APIs used change, and check Xcode's privacy report (Product > Archive,
  then Generate Privacy Report in the Organizer) before each release.

## The Apple TV app

`TabsLiteTV` (INTEGRATION.md, "The Apple TV app") needs the developer team above, and then:

- [ ] **Test it again.** CI doesn't build it since January 2027. Run its UI tests and `ios/scripts/tv-cast-test.sh` on a Mac, or bring
  back the `tvos` job of `.github/workflows/ios.yml` from the git history.
- [ ] **Try it on a real Apple TV** with an Android phone that has Pro and the full build, on the same Wi-Fi. It has only run
  in a simulator, with a scripted phone. Check swiping and pressing on the remote's touch pad, whether text and tablature
  are easy to read from a sofa, that the phone lists the TV and casts to it, and that a phone waiting for the app ("Open
  Tabs Lite on this TV first") connects when it's opened, also after the Apple TV has slept.
- [ ] **Add tvOS** to the app in App Store Connect, with a description, screenshots (1920×1080) and privacy details that
  match its privacy manifest (`ios/PrivacyManifests/TVFull` or `TVFree`), and upload an archive of the `TabsLiteTV` scheme, or
  `TabsLiteTV Free` if the iPhone app released is the free edition.
- [ ] **Pro.** The TV sells the iPhone app's subscription, so it needs the App Store and backend items above first. Buy and
  restore it on an Apple TV with a Sandbox account, and check that it unlocks Pro on the iPhone too.
- [ ] **Signing in.** Sign in on a real Apple TV with a code approved at tabslite.com/tv, with production Firebase: its UI
  tests use fakes, as the emulators have no functions.
- [ ] **Review notes.** Say that everything works with the remote alone. Give the reviewer an account and how to approve
  the TV's code. Only the Android app can cast to it so far, and that needs Tabs Lite Pro. The app must not name Android either (guideline 2.3.10).
- [ ] **Once it's in the App Store**, set `APPLE_TV_APP_RELEASED` in the Android app's `ui/cast/CastPicker.kt`, so its Cast
  menu tells people to open the app on their Apple TV.
