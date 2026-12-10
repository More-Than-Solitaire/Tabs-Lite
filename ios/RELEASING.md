# Releasing the iOS app: what only the maintainer can do

The iOS app builds and its tests run in CI without any of this: Firebase falls back to the `TABSLITE_FIREBASE_*`
build settings (production Firestore, read-only, see INTEGRATION.md section 7), and the services below stay off or
unavailable until they're set up. Each item says where its value goes. Values that aren't secrets go in
`ios/project.yml` (or a gitignored `ios/Local.xcconfig` if you'd rather not commit them); files go where noted.

## Checklist

- [ ] **Apple developer team and bundle ID.** Set `DEVELOPMENT_TEAM` in `project.yml` to the team ID, and register
  the bundle ID `com.gbros.tabslite` (App ID) with the **Associated Domains**, **Sign in with Apple** and
  **In-App Purchase** capabilities. Signing is automatic (`CODE_SIGN_STYLE: Automatic`); CI builds unsigned.
- [ ] **Universal Links.** Replace `TEAMID` in `web/public/.well-known/apple-app-site-association` with the team ID
  and deploy the web app (it's served as `application/json`, see `firebase.json`). The app already has
  `applinks:tabslite.com`.
- [ ] **Register the iOS app in Firebase** (project `tabslite`, bundle ID `com.gbros.tabslite`, with the team ID and,
  once it exists, the App Store ID). Download its `GoogleService-Info.plist` and put it at
  `ios/TabsLite/GoogleService-Info.plist` (XcodeGen picks it up; keep it out of git if the repo stays public, and
  give CI a copy as a secret if release builds are made there). `FirebaseSetup` uses it instead of the fallback
  build settings. With the team ID registered, Firebase Hosting serves the association file for
  `tabslite.firebaseapp.com`, which email sign-in links open through (`applinks:tabslite.firebaseapp.com`).
- [ ] **Google sign-in.** Turning Google on for the iOS app in Firebase creates its OAuth client; download the plist
  again afterwards so it has `CLIENT_ID` and `REVERSED_CLIENT_ID`. Set `TABSLITE_GOOGLE_REVERSED_CLIENT_ID` in
  `project.yml` to `REVERSED_CLIENT_ID` (the URL scheme Google's sign-in page returns to). Until then the Google
  button reports that Google sign-in isn't set up.
- [ ] **Sign in with Apple in Firebase Auth.** In the Firebase console, Authentication, Sign-in method, enable
  **Apple**. For sign-in from the iOS app only the bundle ID is needed; the Services ID, team ID, key ID and private
  key are only needed for sign-in on the web or Android. The App Store requires Sign in with Apple because the app
  offers Google sign-in.
- [ ] **Email link sign-in.** Add the iOS bundle ID to the email link settings if the console asks for it (the app
  sends `ActionCodeSettings` with the iOS bundle ID and the Android package).
- [ ] **App Store Connect subscription.** Create the app, a subscription group "Tabs Lite Pro" and an auto-renewable
  subscription with product ID `tabslite_pro_yearly`, one year, at $8.99 (the price the Android listing and
  `ios/StoreKit/TabsLitePro.storekit` use). Turn on App Store Server Notifications V2 to the backend's endpoint
  once it exists (INTEGRATION.md, "App Store purchases").
- [ ] **Backend.** Deploy `linkAppStorePurchase` and the App Store notifications endpoint (the contract is in
  INTEGRATION.md, "App Store purchases"), and add the iOS Firestore calls (INTEGRATION.md, section 7) to
  `CLIENT_OPERATIONS` in tabslite-backend.
- [ ] **Sentry.** Create a Sentry project for the iOS app (Cocoa), and set `SENTRY_DSN` in `project.yml` (or as a
  CI build setting) to its DSN. Sentry is off while it's empty. Upload dSYMs for symbolicated crashes (Sentry's
  `sentry-cli debug-files upload`, with a `SENTRY_AUTH_TOKEN`), and list the iOS app in the privacy policy
  (`web/src/content/privacy.md` and `docs/Privacy.md`) if what it sends differs from Android.
- [ ] **App Store listing**: screenshots, privacy details (the same data as the Android Data safety form), and the
  microphone usage text in `project.yml` (`NSMicrophoneUsageDescription`).
