---
paths:
  - "app/build.gradle.kts"
  - "app/src/{full,foss,firebase,amazon}/**"
  - "app/src/{testFull,testFoss}/**"
  - "**/platform/**"
  - "shared/**/Edition.kt"
  - "ios/project.yml"
  - "ios/TabsLiteTV/**"
  - "scripts/check-foss-deps.sh"
---

# Editions and flavors

On Android they're the product flavors `full` and `foss` of `:app` (dimension `edition`, same application ID). A third flavor, `amazon`, is the full edition (`Edition.FULL`) for Fire TV (Amazon Appstore), without what needs Google Play: no Google sign-in (a TV signs in with a code), Play Billing, Play review or Google Cast. `app/src/main` is shared and must not import `com.google.firebase`, `com.google.android.gms`, `com.google.android.libraries.identity`, `androidx.credentials`, `io.sentry` or `com.android.billingclient`; code that does lives in `app/src/firebase`, a source set `full` and `amazon` share (the `platform/Firebase*`/`Firestore*`/`Sentry*` implementations, including the Firebase SDK side of the bridges in `FirebaseBridges.kt`, `SentryFeedback`, `SentryScreens`, and `SocketLineConnection`, which casting over the Wi-Fi uses), or in `app/src/full` if it needs Google Play (`CredentialManagerGoogleSignIn`, `PlayBillingPurchases`, and Cast to TV: `DialDiscovery` (finding Fire TVs), `GoogleCastTransport` (the phone), `GoogleCastReceiverTransport` (the TV app), and `TinyWebRtcPeerChannel` for TV browsers, from the `data/cast/` interfaces in `:shared`), with the manifest additions in `app/src/full/AndroidManifest.xml` (the email sign-in link, Cast), `app/src/amazon/AndroidManifest.xml` (Fire TV only, DIAL) and `app/src/firebase/AndroidManifest.xml` (Sentry's settings, added to both by `app/build.gradle.kts`), and the Firebase client config in `app/src/firebase/res/values/firebase.xml` (there's no google-services plugin). Each flavor has a `platform/EditionServices.kt` with the same API, which `main` uses for everything that differs: the backend and account services `AndroidAppContainer` passes to `AppContainer`, starting diagnostics, screen tracking and time to full display. Those dependencies are `fullImplementation` (and `amazonImplementation`, for those both have) in `app/build.gradle.kts`, the Sentry Gradle plugin ignores `foss` and doesn't add its SDK by itself, and `scripts/check-foss-deps.sh` fails if any reach the foss build. Flavor-only tests go in `app/src/testFull` and `app/src/testFoss`. On iOS there's no foss edition; the free edition is the `TabsLiteFree` target in `ios/project.yml` (scheme `TabsLite Free`, compiled with `FREE`, without StoreKit, Google Cast or WebRTC), with the full app's bundle ID, so only one of them is released at a time (`ios/INTEGRATION.md`). The Apple TV app (`TabsLiteTV`, `ios/TabsLiteTV`) has the same two editions, as the targets `TabsLiteTV` and `TabsLiteTVFree` (`createTvAppContainer` in `tvosMain`), and signs in with a code, as Android TV does.
