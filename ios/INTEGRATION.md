# Binding the iOS screens to `:shared`

The SwiftUI screens depend only on the ViewModel protocols and UI state structs in `ios/SharedStubs`, Swift
mirrors of the Kotlin ones. The app runs on the shared Kotlin code (`:shared`, the `Shared` framework):
`SharedApp` (`ios/TabsLite/Bindings/SharedViewModelFactory.swift`) calls `createIosAppContainer` at launch, and
`SharedViewModelFactory` wraps each Kotlin ViewModel (built by `IosViewModels` in `shared/src/iosMain`, which
fills in the Kotlin default arguments) in an adapter from `ios/TabsLite/Bindings`. `SharedStubs` also holds
fakes over sample data, for SwiftUI previews, unit tests, the UI tests and most screenshots (`-fakes` on the
command line, see `ViewModelSource`).

Only `Bindings`, `Platform` and a few tests import `Shared`. Section 4 lists what implements each platform
interface.

### Two editions: `TabsLite` and `TabsLiteFoss`

`project.yml` builds the app twice from the same `TabsLite` sources, as the Android app has its `full` and
`foss` flavors (`Edition` in `:shared`):

| | `TabsLite` (scheme `TabsLite`) | `TabsLiteFoss` (scheme `TabsLite FOSS`) |
| --- | --- | --- |
| Edition | `Edition.FULL` | `Edition.FOSS` |
| Bundle ID | `com.gbros.tabslite` | `com.gbros.tabslite.foss` (two apps can't share one) |
| Container | `createIosAppContainer(...)` with the platform services above | `createIosFossAppContainer(documents, tabPdfWriter, feedback, newAudioInput, newAudioOutput)` |
| Tabs, songs, chord shapes, shared playlists | Firestore (`BridgedTabsBackend`, `BridgedRemotePlaylistStore`) | the read-only tabslite.com API (`ProxyTabsBackend`, `ProxyRemotePlaylistStore` in `shared/.../data/proxy`); only playlists shared with a link open |
| Search, suggestions, Popular | the tabslite.com API (`TabsLiteSearch`), and anonymous view counts of the songs opened | the tabslite.com API (`TabsLiteSearch`); no view counts |
| Accounts, Pro | Firebase Auth, Google and Apple sign-in, StoreKit | none: the `No*` stand-ins (`data/NoAccounts.kt`) |
| Error reports, metrics, feedback | Sentry | none; feedback and problem reports are an email to support@tabslite.com (`SupportEmail`) |
| Swift packages | Firebase, GoogleSignIn, Sentry, GoogleCast | none linked (see below) |
| Links | `applinks:tabslite.com` and `tabslite://` | `tabslite://` only |

The `packages:` in `project.yml` are declared for the whole project, so Xcode still resolves (downloads) Firebase,
GoogleSignIn and Sentry when it builds the `TabsLite FOSS` scheme, though `TabsLiteFoss` doesn't link any of
them; the iOS workflow checks the built app has none of their classes. Both targets register the `tabslite://`
URL scheme, so with both installed on one device, iOS picks which one opens a `tabslite://` link.

`TabsLiteFoss` leaves out `Platform/FirebaseBridges.swift`, `Platform/AuthBridges.swift`,
`Platform/SentryServices.swift`, `Platform/StoreKitService.swift`, `Platform/GoogleCast.swift` and `GoogleService-Info.plist`, and compiles with
`SWIFT_ACTIVE_COMPILATION_CONDITIONS` `FOSS`. Swift uses `#if FOSS` only where code needs those files or has no
state to ask: `SharedApp` (which container), `SignInLinks` (no sign-in links), `Router.isInEdition` (no account or
create routes: links, `push` and NavigationLinks never open them, even if a button for one slipped through) and `TabsLiteApp` (the fakes' `FakeStore.accountsAvailable`, so `-fakes` screenshots look like this
edition). Everything else the screens hide comes from the UI states: fields in `SharedStubs/UiStates.swift`
copied from the Kotlin getters (section 3): `HomeUiState.showAccount`/`showImportTab`/`createTabOnWebUrl`/`sendsFeedbackByEmail`,
`TabUiState.showRating`/`showNote`/`newVersionOnWebUrl`/`suggestFixOnWebUrl`/`reportsProblemsByEmail`,
`TabChordsUiState.instrumentOptions`/`tuningOptions`, `SimplifyChordsUiState.showCustomize`,
`TunerUiState.showA4`, `TuningPickerUiState.shows`/`presetsFor`/`customTuningsFor`/`showCustomTunings`,
`AdvancedSettingsUiState.showProSettings`, `PlaylistUiState.canShare`,
`SharedPlaylistUiState.notFoundMayBePrivate` and `SearchUiState.createTabOnWebUrl`. Creating and editing a tab
open tabslite.com (`CreateOnWeb`: `/create`, `/create?q=`, `/create/tab?song=&from=`, `/create/tab?song=&fix=`) in
the browser.

## 1. The `Shared` framework

`shared/build.gradle.kts` builds `:shared` for `iosArm64` and `iosSimulatorArm64` as the static framework
`Shared`, exporting kotlinx.coroutines so Swift sees the `StateFlow` types. Both app targets build it in a
pre-build script (`ios/scripts/build-shared-framework.sh`, which runs `./gradlew :shared:embedAndSignAppleFrameworkForXcode`). There's no
`iosX64`: the multiplatform `androidx.lifecycle` the ViewModels use doesn't publish it, so Intel Macs can't run
the simulator build.

The container is `createIosAppContainer(...)` (`shared/src/iosMain/.../IosAppContainer.kt`). It takes the Swift
implementations of the platform interfaces and returns the shared `AppContainer`. It also sets where
`ErrorReports` and `UsageMetrics` send (an `ErrorReporter` and a `MetricsSink`; nil only logs), and gives Now
Playing a source that's always off. The database is `AppDatabase.create()`, in the app's Documents directory on
`BundledSQLiteDriver`.

## 2. SKIE

The Swift API of `Shared` is generated with [SKIE](https://skie.touchlab.co) (`co.touchlab.skie`), with its
defaults:

- `StateFlow<T>` is a Swift `AsyncSequence` (`SkieSwiftStateFlow<T>`) with a synchronous `.value`.
- Sealed classes and interfaces (`LoadingState`, `JoinStatus`, `FirestoreWrite`, `EditorLine`) are switched
  over exhaustively with `onEnum(of:)`. Use it rather than casting with `as?`, so a new subclass is a compile
  error.
- Kotlin enums are Swift enums with lowerCamelCase cases and `allCases`.
- `suspend` functions are Swift `async throws` functions, cancelled with the Swift task.
- Kotlin default arguments aren't Swift defaults: Swift passes every argument (which is why `IosViewModels`
  exists).

Kotlin `Int` arrives as `Int32`, `Long` as `Int64`, a nullable `Int` as `KotlinInt?`, `List` as `[T]`, `Set`
as `Set<T>` and `Map` as `[K: V]`. Swift can't implement `suspend` functions or return `Flow`s, so interfaces
Swift implements use callbacks (section 7).

## 3. One adapter per ViewModel

Each adapter (`HomeAdapter`, `TabAdapter`, ... in `ios/TabsLite/Bindings`) is an `@Observable` class that owns
the Kotlin ViewModel, collects its `StateFlow` on the main actor (`StateCollector`), converts each Kotlin UI
state to its Swift struct, and forwards the screen's events. It clears the Kotlin ViewModel from its `deinit`
(`ViewModelLifetime(viewModel:).clear()`, since `ViewModel.clear` is internal), which ends the
`viewModelScope`. A value the ViewModel answers once in its state (a link to send, a saved copy to open) goes
to whoever asked through `OneShotCallback`.

The conversions are convert-inits (`SharedStubs.TabUiState(_: Shared.TabUiState)`, in `Conversions.swift` and
beside each adapter). Most names exist in both modules, so that code qualifies every type with its module. The
screens use Swift structs rather than the Kotlin types so that previews and tests don't need the Kotlin
framework, and to get value types that are `Hashable`.

What keeps the mirrors honest:

- **Values Kotlin works out are copied, not worked out again.** A Kotlin UI state's getters (`showAccount`,
  `tuningOptions`, `autoscroll.delayMs`, the tuning picker's presets) are stored fields in the Swift struct,
  marked "Kotlin's" in `UiStates.swift`, which the convert-init copies. The fakes fill them from their own
  copies of the rules (`SharedStubs/Fakes/FakeDerivedState.swift`). When a Kotlin state gets a new getter, add
  the field, copy it in the convert-init and set it in `fillDerivedValues()`.
- **Enums map by position** (`sameCase(in:)`), so a mirror enum has the Kotlin cases in the Kotlin order.
  `KotlinMirrorAgreementTests` checks every pair by name, that every Kotlin `Message` has a `MessageKey`
  (whose raw value is the Android string name, the key in the string catalog), and that the few Swift copies of
  Kotlin rules the app itself uses (Pro instruments, chord qualities, tab links) agree with Kotlin. Add new
  pairs there.
- **Resource IDs become names.** Kotlin exposes string names where Android uses `R.string` IDs
  (`TuningName.key`, `Message.key`); the Swift types hold the name (`nameKey`).

The Swift port of the tab editor (`SharedStubs/Editor`) is only run by the fake editor, which the screenshots
and UI tests use; on the Kotlin code the editor state is converted and Kotlin does the editing.
`TabEditorTests` ports the Kotlin editor tests to keep the port alike.

## 4. Platform services

| Platform interface | iOS implementation |
| --- | --- |
| `TabsBackend` | `BridgedTabsBackend` (Kotlin, `commonMain/.../data/firebase`) over `FirestoreBridge` and `FunctionsBridge` (Swift, `Platform/FirebaseBridges.swift`); search, suggestions and Popular from the tabslite.com API (`TabsLiteSearch`); `container.onAppBackground()` sends the held view counts |
| `AccountAuth` | `BridgedAccountAuth` over `AuthBridge` (Swift `FirebaseAuthBridge`, Firebase Auth): Google, Apple and email-link sign-in |
| `GoogleSignIn` | `BridgedGoogleSignIn` over `GoogleSignInBridge` (Swift `GoogleSignInService`, GoogleSignIn-iOS) |
| `EntitlementSource` | `BridgedEntitlementSource`: a listener on `entitlements/{uid}` through `FirestoreBridge` |
| `AccountFunctions` | `BridgedAccountFunctions` over `FunctionsBridge` (`deleteAccount`) |
| `ProPurchases` | `BridgedProPurchases` over `StoreBridge` (Swift `StoreKitService`, StoreKit 2), section 8 |
| `RemotePlaylistStore` | `BridgedRemotePlaylistStore` over `FirestoreBridge`: playlist sync and shared playlists |
| `AudioInput` | `BridgedAudioInput` (Kotlin: windows like Android's `MicrophoneAudioInput`) over `MicrophoneBridge` (Swift `MicrophoneService`, `AVAudioEngine` in measurement mode) |
| `AudioOutput` | Swift `SpeakerOutput` (`AVAudioPlayerNode`), implementing the Kotlin interface directly |
| `DocumentFiles` | Swift `PickedDocumentFiles`: files from `fileImporter`/`fileExporter`, by the URL the picker returned (kept by `PickedFiles`, since one made again from its text can't be opened on a device), inside security-scoped access |
| `TabPdfWriter` | Swift `IosTabPdfWriter`: Kotlin's `TabContent` blocks drawn by `UIKitTabPdfRenderer` |
| `FeedbackSender`, `ErrorReporter`, `MetricsSink` | Sentry Cocoa (`Platform/SentryServices.swift`), off without `SENTRY_DSN`; no PII, no screenshots |
| `CastTransport` (`BridgedCastTransport` over `CastBridge`) | Google Cast iOS SDK (`Platform/GoogleCast.swift`), started at launch but only looking for TVs after the Cast button is first tapped, when iOS asks for access to the local network; none in the foss edition |

Storage isn't watched on iOS: `IosViewModels.home()` passes `StorageStatus.Available`, so the storage-full
banner never shows. `SharedStubs/Services.swift` has Swift protocols of a few of these for the fakes only.

## 5. Universal Links

The app has the Associated Domains entitlement `applinks:tabslite.com` (in `project.yml`) and handles links in
`Router.route(for:)`. Invite links to private tabs and playlists (`/tab/{id}?invite={secret}`,
`/playlist/{id}?invite={secret}`, `SharingRules.parseInviteLink`) open the tab or shared playlist with the join sheet
(`joinWithInvite`, over a `JoinViewModel`), as `TabRoute(tabId, invite)` and `SharedPlaylistRoute(shareId, invite)` do on
Android. The website needs this file at `https://tabslite.com/.well-known/apple-app-site-association`
(no extension, served as `application/json`, no redirects), next to the existing `assetlinks.json` in
`web/public/.well-known/`, where it now is with `TEAMID` as a placeholder for the Apple developer team ID
(ios/RELEASING.md); `firebase.json` serves it as JSON:

```json
{
  "applinks": {
    "details": [
      {
        "appIDs": ["<TEAMID>.com.gbros.tabslite"],
        "components": [
          { "/": "/tab/*", "comment": "A tab (TabLink)" },
          { "/": "/playlist/*", "comment": "A shared playlist (SharedPlaylist.LINK_PATTERN)" }
        ]
      }
    ]
  },
  "webcredentials": {
    "apps": ["<TEAMID>.com.gbros.tabslite"]
  }
}
```

Firebase Hosting serves it with the right content type if `firebase.json` adds a header for that path
(`"source": "/.well-known/apple-app-site-association", "headers": [{"key": "Content-Type", "value": "application/json"}]`).
Email sign-in links also need the Firebase Dynamic Link replacement (the Firebase Hosting auth domain) listed in
the app's associated domains.

## 6. Building

The Windows machine can't run Xcode or build Kotlin/Native iOS targets. `.github/workflows/ios.yml` does both on a
`macos-26` runner, with its default Xcode 26: it runs `:shared:iosSimulatorArm64Test` and compiles `:shared` for devices, then checks
the string catalog is up to date, runs `xcodegen generate` and `xcodebuild build-for-testing` with the
`TabsLite CI` scheme, which builds both editions and the tests, and checks that the FOSS app has no Firebase, Google
sign-in, Sentry or StoreKit in it. Only then does it boot the simulators, one at a time (xcodebuild stalls for
minutes while one boots): `xcodebuild test-without-building` runs the unit and UI tests (`TabsLiteUITests`, on the
fakes) on an iPhone simulator (with iOS 26.2, since StoreKit's test sessions don't work on 26.3 to 26.5), then the UI
tests on an iPad with the newest iOS, and `ios/scripts/screenshots.sh` opens each main screen
with `-tab`/`-route tabslite://...` launch arguments and saves light and dark screenshots as the `ios-screenshots`
artifact: a few on the iPad, then on the iPhone the screens that load data on the real backends, every screen on the
fakes, and the FOSS app's (`screenshots.sh ... foss`) in `foss/`. On `master`, a second job compiles the Kotlin and
saves the Gradle cache PRs restore. Both app targets build the `Shared` framework themselves in a pre-build script
(`ios/scripts/build-shared-framework.sh`), so a Mac needs JDK 21 and the job sets one up. The
screenshots are only taken when `ios/` or `shared/` changed, or when the workflow is run by hand.

On a Mac, with Xcode 26: `brew install xcodegen`, `cd ios && xcodegen generate && open TabsLite.xcodeproj`. Simulator builds
don't need signing; device builds need a team with the Associated Domains and Sign in with Apple capabilities.

## 7. Firebase from Kotlin: the bridges

The Firestore and Functions code is Kotlin, in `shared/src/commonMain/kotlin/com/gbros/tabslite/data/firebase`,
written against two small callback interfaces, `FirestoreBridge` and `FunctionsBridge` (`FirebaseBridge.kt`),
which Swift implements over the Firebase iOS SDK (Swift Package Manager, `project.yml`). So the queries and writes
are built in Kotlin, the same ones the Android app sends through its own implementation of the same interfaces (`app/src/firebase/java/com/gbros/tabslite/platform/FirebaseBridges.kt`), and they're
unit tested on the JVM with a fake bridge (`commonTest/.../data/firebase`). Values cross as plain Kotlin values
(Longs, Doubles, Booleans, strings, lists and maps; Firestore timestamps as epoch milliseconds), and
`FirestoreFieldValue` stands for server timestamps, array unions and deletes.

GitLive's `firebase-kotlin-sdk` was the alternative. It wasn't used because its iOS artifacts are cinterop bindings
to the Firebase iOS SDK, so every Kotlin/Native binary that links `:shared` (the test executables of
`:shared:iosSimulatorArm64Test` too) would have to link the Firebase frameworks, which Gradle can't provide, and its
releases lag the Kotlin version this project uses (2.4). The Android app keeps the Firebase Android SDK as it is;
the bridge code is only used by iOS.

Swift can't implement Kotlin `suspend` functions or return `Flow`s, which is why the bridges are callbacks and the
Kotlin classes over them (`BridgedTabsBackend`, ...) turn them into the suspend and Flow interfaces.

**Firebase configuration.** The iOS app is registered in the `tabslite` project, and its
`GoogleService-Info.plist` is committed in `ios/TabsLite` (public client config, like `app/src/firebase/res/values/firebase.xml`).
CI builds with `TABSLITE_FIREBASE_USE_PLIST=NO`, which makes `FirebaseSetup` use the `TABSLITE_FIREBASE_*` build
settings instead: the `demo-tabslite` project on the local Firestore and Auth emulators, which `ios.yml` starts and
seeds (`ios/scripts/seed-emulator.mjs`), so CI never touches production.

### Firestore calls the iOS app makes

The same as the Android app's, so the backend's rules compatibility test (`CLIENT_OPERATIONS` in tabslite-backend)
should already decide them the same way; add them there as iOS operations:

- `tabs`: `status in [approved, pending]` and `id in [...]` (signed out, from the server); signed in, `id in [...]`
  and (`status in [approved, pending]` or (`status == private` and `readers array-contains uid`)), falling back to
  the public query and then `status == private`, `readers array-contains uid`, `id in [...]`; the user's taken-down
  tabs, `status == takedown`, `contributor.user_id == uid`, `id in [...]`
- `tabs`: `status == approved`, `song_id == X`, limit 150; `status in [approved(, pending)]`, `song_name == X`, limit 20
- `chordVariations/{instrument}/{tuning}`: `chord in [...]` (at most 30)
- `songs`: `song_name`, `artist_name`, `artist_id` and `song_genre` equal, limit 1; get and create `songs/{id}`
- `artists`: `artist_name == X`, limit 1; create `artists/{id}`
- `tabs/{id}`: create (pending or private); update the user's own tab's `content`, `version_description`,
  `difficulty`, `tuning`, `capo` and `updated_at`; update its `status` (and `readers`, array union)
- `ratings/{uid}/tabs/{tabId}`: get; the `rateTab` callable
- `notes/{uid}/tabs/{tabId}`: get, set, delete
- `tabs/{tabId}/edits/{uid}`: get, set
- `entitlements/{uid}`: listen
- `playlists`: listen where `ownerUid == uid` (with metadata changes); `playlists/{id}`: set with merge (plus `updatedAt`, server time), update one field, get from
  the server
- `playlists/{id}/invites/{secret}`: set (`by`, `expiresAt` timestamp), server get; a batch of
  `playlists/{id}/access/{uid}` set (with `joinedAt`) and `members` array union; a batch of `members` array remove and
  deleting `playlists/{id}/access/{uid}`; `playlists/{id}/access`: server query and doc get
- the same for private tabs: `tabs/{id}/invites/{secret}`, `tabs/{id}/access/{uid}` with `readers`, and `shared_via` array union
- `users/{uid}`: in a transaction, get, and set `favoritesPlaylistId` with merge if it's missing
- the `deleteAccount` and `linkAppStorePurchase` callables

### Sign in with Apple

The App Store requires it of apps that offer Google sign-in. `AccountAuth.signInWithAppleIdToken(idToken, rawNonce)`
has a default that throws, so Android ignores it; `AccountRepository.signInWithApple` and
`AccountViewModel.signInWithApple` call it. On iOS the account screen's `SignInWithAppleButton` makes the nonce
(`AppleNonce`), and `FirebaseAuthBridge` signs in with `OAuthProvider.appleCredential`. Firebase needs the Apple
provider turned on (ios/RELEASING.md). Deleting an account that uses it asks the user to confirm with Apple first, to
revoke its tokens (`Platform/AppleTokenRevocation.swift`).

Email sign-in links open the app through `applinks:tabslite.firebaseapp.com`; `SignInLinks` finishes them with
`AccountRepository.completeEmailSignIn`, as `HomeActivity` does, and handles Google's sign-in redirect.

## 8. App Store purchases

`ProPurchases` on iOS is `BridgedProPurchases` (`commonMain/.../data/BridgedProPurchases.kt`) over `StoreBridge`,
which Swift implements with StoreKit 2 (`Platform/StoreKitService.swift`): it loads the `tabslite_pro_yearly`
product, buys it with `appAccountToken` set, finishes transactions, listens to `Transaction.updates` from launch,
and reports the current subscription from `Transaction.currentEntitlements` as its signed transaction (JWS). As on
Android, the store never grants Pro: `AccountRepository` links the purchase (now `ProPurchases.Purchase` says which
store it came from) by calling `AccountFunctions.linkAppStorePurchase`, and Pro follows the account's entitlement,
so the Pro gates are the same as Android's. In the simulator and the unit tests the products come from
`ios/StoreKit/TabsLitePro.storekit` (the scheme's StoreKit configuration, and `SKTestSession` in
`StoreKitServiceTests`).

### Backend contract

Agreed with tabslite-backend, which implements it; its functions must be deployed before Pro works on iOS.

1. **`appAccountToken`.** Every purchase sets StoreKit's `appAccountToken` to a UUID derived from the Firebase uid:
   the first 16 bytes of SHA-256 of the uid's UTF-8 bytes, with byte 6 = `(b6 & 0x0F) | 0x80` and byte 8 =
   `(b8 & 0x3F) | 0x80` (an RFC 9562 UUIDv8), as a lowercase hyphenated UUID. It's computed in Kotlin
   (`BridgedProPurchases.appAccountToken`, from the same hash as Play's `obfuscatedAccountId`;
   `appAccountTokenForUid` for Swift and tests). Add the backend README's test vectors to `BridgedProPurchasesTest`
   once they're published.
2. **`linkAppStorePurchase` callable**, signed in, with `{ signedTransaction: transaction.jwsRepresentation }`. The
   app calls it (through `AccountFunctions`) whenever StoreKit reports a verified Pro transaction this account
   doesn't have Pro from yet: after a purchase, at launch from `Transaction.currentEntitlements` (restores), and
   on `Transaction.updates`. It returns `{ active, expiresAt }`, which the app doesn't use: Pro status comes only
   from `entitlements/{uid}` through `EntitlementSource`, as with Play, never from StoreKit alone.
3. **Renewals, expiry and refunds** reach the backend through App Store Server Notifications V2
   (`onAppStoreNotification`), so the app doesn't report them. Sandbox and Production transactions are both
   accepted.
4. **A transaction linked to another account** fails the callable the same way `linkPlayPurchase` does
   (`ALREADY_EXISTS`), and the app shows the same message as Android (`LinkState.BelongsToAnotherAccount`).

The entitlement's store entry is `sources.app_store`, whose presence the app reads as
`Entitlement.hasAppStoreSubscription` (to offer Manage subscription).
