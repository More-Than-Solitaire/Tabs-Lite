# Binding the iOS screens to `:shared`

The SwiftUI screens depend only on the ViewModel protocols and UI state structs in `ios/SharedStubs`, Swift
mirrors of the Kotlin ones. The app runs on the shared Kotlin code (`:shared`, the `Shared` framework):
`SharedApp` (`ios/TabsLite/Bindings/SharedViewModelFactory.swift`) calls `createIosAppContainer` at launch, and
`SharedViewModelFactory` wraps each Kotlin ViewModel (built by `IosViewModels` in `shared/src/appleMain`, which
fills in the Kotlin default arguments) in an adapter from `ios/TabsLite/Bindings`. SwiftUI previews,
unit tests, the UI tests and most screenshots use the same Kotlin ViewModels over sample data, with fake servers and a database in memory
(`-fakes` on the command line of a debug build, see `ViewModelSource` and section 3, "The Kotlin ViewModels of `-fakes`").

In the iPhone app, `Bindings` and `Platform` import `Shared`, and so do some tests and the few files in `Tab` that run
Kotlin's layout code: `CastScrollSync`, `FitSong` and `TabColumns`. In the Apple TV app, `TabsLiteTVApp`, `TVTabModel`,
`TVAccountModel`, `TVTabScrolling` and `BonjourLineServer` do. Other rules the screens and `Router` ask Kotlin for directly,
such as links to tabs, chord names in other notations and where pinned chords go, are in `Bindings/SharedRules.swift`. Section 4 lists what implements each platform
interface.

### Two editions: `TabsLite` and `TabsLiteFree`

`project.yml` builds the app twice from the same `TabsLite` sources (`Edition` in `:shared`): the full edition, and a
free one with nothing to buy, for a developer account that only publishes free apps (Apple waives the membership fee
of nonprofits that sell nothing in their apps; RELEASING.md). The Android `foss` edition has no iOS version.

| | `TabsLite` (scheme `TabsLite`) | `TabsLiteFree` (scheme `TabsLite Free`) |
| --- | --- | --- |
| Edition | `Edition.FULL` | `Edition.FREE` |
| Accounts, ratings, notes, creating tabs, Smart Scroll, opening invites | yes | yes |
| Tabs Lite Pro | bought with StoreKit | none: its features are hidden, even for an account that has Pro |
| Cast to TV | Google Cast, and TV browsers over WebRTC (Pro) | none |
| Error reports, metrics, feedback | Sentry | Sentry |
| Swift packages | Firebase, GoogleSignIn, Sentry, GoogleCast | Firebase, GoogleSignIn, Sentry |
| Bundle ID | `com.gbros.tabslite` | `com.gbros.tabslite` |

They share the bundle ID (and with it the Firebase app and the links), so only one can be on a device or the App Store
at a time, and either can replace the other as an update that keeps the user's data. App Review doesn't allow the same
app under two bundle IDs (guideline 4.3(a)).

Pro bought elsewhere does nothing in the free edition because App Review only allows features bought on another platform
if the app sells them too (guideline 3.1.3(b)). That includes syncing a subscriber's playlists. The account screen tells
a subscriber so (`AccountUiState.hasUnavailablePro`), without a price or a link.

`TabsLiteFree` leaves out `Platform/StoreKitService.swift` and `Platform/GoogleCast.swift`, and compiles with
`SWIFT_ACTIVE_COMPILATION_CONDITIONS` `FREE`. Swift uses `#if FREE` only where code needs those files or has no state to
ask: `SharedApp` (the edition, and no purchases or cast transport), and `TabsLiteApp` (the fakes'
`FakeStore.proAvailable`, so `-fakes` screenshots look like this edition). Everything else comes from the UI states:
`proAvailable`, and the Kotlin getters made from it (section 3), such as `TabChordsUiState.instrumentOptions`,
`SimplifyChordsUiState.showCustomize`, `TunerUiState.showA4`, `AdvancedSettingsUiState.showProSettings`,
`PlaylistUiState.canShare` and `showSharedByPro`.

### The Apple TV app: `TabsLiteTV`

`ios/TabsLiteTV` is a tvOS app with the iPhone app's bundle ID, so both are one app on the App Store. It has Favorites,
playlists, Popular, search, a song's versions and a tab screen for the remote, and phones can cast to it. It has the iPhone
app's two editions, from one template in `project.yml`: `TabsLiteTV` sells Pro through StoreKit with the same subscription,
and `TabsLiteTVFree` (scheme `TabsLiteTV Free`) has no Pro. Both have accounts, Firebase and Sentry, set up as in the iPhone app
(`createTvAppContainer`, `shared/src/tvosMain`). Release the same edition for both devices.

Its database is in Caches, the only folder tvOS lets an app write to, which the system may empty while the app is
closed. `DatabaseBackup` therefore keeps a copy of Favorites, the playlists and the settings in the app's user defaults,
which last but may be 500 KB at most, and restores it when the app starts on an empty database. The tabs themselves are
downloaded again. Anything else the user can't get back needs to go in that copy (`SavedData`).

It uses the iPhone app's adapters, strings and tab drawing (`TabContentView`, `ChordDiagrams`, `AutoscrollDriver`), which
`project.yml` lists one by one: a file both use can't have what tvOS lacks (`Slider`, sheets with detents, UIKit's
pasteboard). `SharedStubsTV` builds `SharedStubs` for it under the same module name.

- **Scrolling.** `TVTabSurface` lies over the tab and holds the remote's focus, so up and down scroll the tab; up at the top
  goes to the buttons, right to the chords beside it, and select runs autoscroll. Nothing inside the tab may take focus,
  or tvOS scrolls to it, so tablature that's too wide shrinks to fit (`fitsTablature`) rather than scrolling sideways.
- **Signing in.** The TV shows a code that's approved at tabslite.com/tv (`TvSignIn`), and signs in with the custom token the
  backend then gives it; Firebase Auth has no Google or email link sign-in on tvOS. An account made with Sign in with
  Apple is deleted in the iPhone app, which confirms it with Apple.
- **Casting.** `BonjourLineServer` advertises `_tabslite._tcp` while the app is on screen and gives Kotlin each phone's
  connection (`LineServerBridge`). `TvTabRemote` applies the phone's commands to the tab screen and tells it what's shown.
- **Launch arguments.** `-fakes` for sample data in a debug build (with `-signedOut`, `-pro` or `-free` for nobody signed in, a Pro account or the edition without Pro), `-tab <id>` to open a tab, `-query <text>` to search for it (with `-page search`), `-page <name>` to start on `popular`, `playlists`, `search` or `settings`, and
  `-castPort <port>` to fix the server's port.

## 1. The `Shared` framework

`apple/build.gradle.kts` (the `:apple` module) builds `:shared` for iOS and tvOS devices and Apple Silicon simulators as the
static framework `Shared`, exporting kotlinx.coroutines so Swift sees the `StateFlow` types. A debug framework also has
`SampleApp` from `:testing`, for `-fakes`. A release one can't: when Xcode builds the Release configuration, `:apple` has neither the
dependency on `:testing` nor the source that uses it, and only then does it have a release framework to link. It's a module
of its own because `:testing` depends on `:shared`, which therefore can't export it. Both app targets build it in a
pre-build script (`ios/scripts/build-shared-framework.sh`, which runs `./gradlew :apple:embedAndSignAppleFrameworkForXcode`). There's no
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

Each adapter (`HomeAdapter`, `TabAdapter`, ... in `ios/TabsLite/Bindings`) is a `ViewModelAdapter`, an `@Observable` class that owns
the Kotlin ViewModel, collects its `StateFlow` on the main actor (`StateCollector`), converts each Kotlin UI
state to its Swift struct, and forwards the screen's events. It clears the Kotlin ViewModel from its `deinit`
(`ViewModelLifetime(viewModel:).clear()`, since `ViewModel.clear` is internal), which ends the
`viewModelScope`. A value the ViewModel answers once in its state (a link to send, a saved copy to open) goes
to whoever asked through `OneShotCallback`, from the adapter's `received(_:)`.

The conversions are convert-inits (`SharedStubs.TabUiState(_: Shared.TabUiState)`, in `Conversions.swift` and
beside each adapter). Most names exist in both modules, so that code qualifies every type with its module. The
screens use Swift structs rather than the Kotlin types to get value types that are `Hashable`, with Swift's own
types (`Int`, `Date`, `URL`) and default values. The app, its previews and its tests all link the Kotlin
framework, so the structs don't save them from needing it.

What keeps the mirrors honest:

- **Values Kotlin works out are copied, not worked out again.** A Kotlin UI state's getters (`showRating`,
  `tuningOptions`, `autoscroll.delayMs`, the tuning picker's presets) are stored fields in the Swift struct,
  marked "Kotlin's" in `UiStates.swift`, which the convert-init copies. When a Kotlin state gets a new getter, add
  the field and copy it in the convert-init.
- **Enums map by position** (`sameCase(in:)`), so a mirror enum has the Kotlin cases in the Kotlin order.
  `KotlinMirrorAgreementTests` checks every pair by name, that every Kotlin `Message` has its text in the
  string catalog (its key is the Android string's name, which `MessageKey` wraps), and that the few Swift copies of
  Kotlin rules the app itself uses (Pro instruments, tag names and colors, tunings) agree with Kotlin. Add new
  pairs there.
- **Resource IDs become names.** Kotlin exposes string names where Android uses `R.string` IDs
  (`TuningName.key`, `Message.key`); the Swift types hold the name (`nameKey`).

### The Kotlin ViewModels of `-fakes`

`SampleViewModelFactory` (`ios/TabsLite/Bindings`, debug builds only) makes each screen's Kotlin ViewModel in a `SampleApp`
(`testing/src/appleMain`): the real `AppContainer` over `FakeTabsBackend`, `FakeAccountServer`, `FakeRemotePlaylistStore`, a TV
(`SampleTv`) and a Room database in memory. `SampleApp` is given everything once, when the first ViewModel is made: the sample data
from `SampleData.swift` and `SampleChords.swift`, and what launch arguments and tests changed in the `FakeStore` before that. From then on
only Kotlin has it, so changing the store does nothing. Every way of signing in signs in to the sample account. The microphone hears a
guitar's A string, a little flat, or only noise while calibrating chord following (`-chordCalibration`), which so never improves it.

The ViewModels load in the background, so tests and screenshots wait for what they expect. The Apple TV app
uses the factory too. `SharedStubs/Editor` only has the types the editor's screens draw.

## 4. Platform services

| Platform interface | iOS implementation |
| --- | --- |
| `TabsBackend` | `BridgedTabsBackend` (Kotlin, `commonMain/.../data/firebase`) over `FirestoreBridge` and `FunctionsBridge` (Swift, `Platform/FirebaseBridges.swift`); search, suggestions and Popular from the tabslite.com API (`TabsLiteSearch`); `container.onAppBackground()` sends the held view counts |
| `AccountAuth` | `BridgedAccountAuth` over `AuthBridge` (Swift `FirebaseAuthBridge`, Firebase Auth): Google, Apple and email-link sign-in |
| `GoogleSignIn` | `BridgedGoogleSignIn` over `GoogleSignInBridge` (Swift `GoogleSignInService`, GoogleSignIn-iOS) |
| `EntitlementSource` | `BridgedEntitlementSource`: a listener on `entitlements/{uid}` through `FirestoreBridge` |
| `SponsorshipSource` | `BridgedSponsorshipSource`: who sponsors Pro for everyone (`sponsorships`), through `FirestoreBridge`. The app shows the notice (`SponsorNotice.swift`) but sells no sponsorships |
| `AccountFunctions` | `BridgedAccountFunctions` over `FunctionsBridge` (`deleteAccount`) |
| `ProPurchases` | `BridgedProPurchases` over `StoreBridge` (Swift `StoreKitService`, StoreKit 2), section 8 |
| `RemotePlaylistStore` | `BridgedRemotePlaylistStore` over `FirestoreBridge`: playlist sync and shared playlists |
| `AudioInput` | `BridgedAudioInput` (Kotlin: windows like Android's `MicrophoneAudioInput`) over `MicrophoneBridge` (Swift `MicrophoneService`, `AVAudioEngine` in measurement mode) |
| `AudioOutput` | Swift `SpeakerOutput` (`AVAudioPlayerNode`), implementing the Kotlin interface directly |
| `DocumentFiles` | Swift `PickedDocumentFiles`: files from `fileImporter`/`fileExporter`, by the URL the picker returned (kept by `PickedFiles`, since one made again from its text can't be opened on a device), inside security-scoped access |
| `DocumentFolders` | Swift `PickedDocumentFolders`: a folder from `fileImporter`, for importing a folder of tabs and exporting a playlist. What's in it is only reachable through the picked folder's own access, so `PickedFiles` remembers which folder each file came from |
| `TabPdfWriter` | Swift `IosTabPdfWriter`: Kotlin's `TabContent` blocks drawn by `UIKitTabPdfRenderer` |
| `FeedbackSender`, `ErrorReporter`, `MetricsSink` | Sentry Cocoa (`Platform/SentryServices.swift`), off without `SENTRY_DSN`; no PII, no screenshots |
| `CastTransport` (`createIosCastTransport`, a `CompositeCastTransport` of the two below) | none in the free edition. Fire TVs and Rokus aren't found: `DialSearch` needs multicast, which iOS only allows with an entitlement Apple grants on request |
| Google Cast: `BridgedCastTransport` over `CastBridge` | Google Cast iOS SDK (`Platform/GoogleCast.swift`), started at launch but only looking for TVs once the picker (`Cast/CastPicker.swift`) has been opened, when iOS asks for access to the local network |
| TV browsers: `WebRtcCastTransport` with `TinyWebRtcPeerChannel` (Kotlin, `iosMain`) | none: [tiny-webrtc](https://github.com/More-Than-Solitaire/tiny-webrtc) runs WebRTC in a `WKWebView` nobody sees; the code is exchanged through `FirestoreBridge` |

Storage isn't watched on iOS: `IosViewModels.home()` passes `StorageStatus.Available`, so the storage-full
banner never shows.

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
          { "/": "/playlist/*", "comment": "A shared playlist (SharedPlaylist.LINK_PATTERN)" },
          { "/": "/tv" }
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

The Windows machine can't run Xcode or link Kotlin/Native iOS binaries, only compile them. `.github/workflows/ios.yml` does both on
`macos-26` runners, with their default Xcode 26. One job checks
the string catalog is up to date, runs `xcodegen generate` and `xcodebuild build-for-testing`, and checks that the app has no
WebRTC library in it. On a PR the same job then tests the app on an iPhone. Nightly and by hand it uploads the full app and its
tests instead, and other jobs run them at the same time. Both use `xcodebuild test-without-building`, on one simulator for each job
(`.github/actions/apple-test-setup`):

- the unit and UI tests (`TabsLiteUITests`, on the fakes; on a PR only `testMainScreens`) on an iPhone (with iOS 26.2, since StoreKit's test sessions
  don't work on 26.3 to 26.5);
- the UI tests whose layout differs there on an iPad with the newest iOS (`iPadTests` in `MainFlowsUITests.swift`);
- the screenshots of every main screen: `ios/scripts/screenshots.sh` opens each with `-tab`/`-route tabslite://...` launch
  arguments, first those on the fakes, then those that load data on the real backends.

PRs only run the first of these. Their screenshots are the ones `testMainScreens` keeps (`keepScreenshot`) as it goes through the main
screens in one launch. The other UI tests keep some too, also of what only a test gets to. They all have the same names where
`screenshots.sh` takes the screen too. They're in the `ios-screenshots-ui-tests` artifact (`-ipad` for the iPad's), also when a test
failed, with what Xcode recorded of failed tries in `failed-tries`. The job's are of each screen once, on an iPhone in light mode, in
`ios-screenshots-iphone`. A manual run can take just some of them, in dark mode too or on an iPad (the inputs of `ios.yml`; then
`ios-screenshots-ipad`). Download any of them with `gh run download <run> -p 'ios-screenshots*'`. On PRs the job
then runs the shared module's tests in `appleTest`, which Linux can't run. A push to `master` only compiles the Kotlin and saves the caches PRs restore.

PRs leave out what few changes break by themselves, which runs nightly on `master` if something changed:

- building the free edition (the `TabsLite CI` scheme has both) and checking that it has no StoreKit or Google Cast;
- the other UI tests, on an iPhone, and the iPad's;
- the screenshots of every main screen;
- all of the shared module's tests on the iOS simulator, and compiling it for devices.

If a change could break one of these (`#if FREE`, code that uses `StoreKitService` or `GoogleCast`, an iPad's layout, or what a UI test
other than `testMainScreens` checks), run everything on its branch: `gh workflow run ios.yml --ref <branch>`.

Both app targets build the `Shared` framework themselves in a pre-build script
(`ios/scripts/build-shared-framework.sh`), so a Mac needs JDK 25 and the job sets one up. On a PR the script uses the
framework the job has already built (`TABSLITE_BUILT_FRAMEWORK`) rather than running Gradle again.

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
`screenshots.sh` fills (`ios/scripts/seed-emulator.mjs`), so CI never touches production.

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
and `tabslite_pro_monthly` products, buys one with `appAccountToken` set, finishes transactions, listens to `Transaction.updates` from launch,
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
   doesn't have Pro from yet: after a purchase, at launch from `Transaction.currentEntitlements`, after the account
   screen's Restore purchases (`AppStore.sync`), and
   on `Transaction.updates`. It returns `{ active, expiresAt }`, which the app doesn't use: Pro status comes only
   from `entitlements/{uid}` through `EntitlementSource`, as with Play, never from StoreKit alone.
3. **Renewals, expiry and refunds** reach the backend through App Store Server Notifications V2
   (`onAppStoreNotification`), so the app doesn't report them. Sandbox and Production transactions are both
   accepted.
4. **A transaction linked to another account** fails the callable the same way `linkPlayPurchase` does
   (`ALREADY_EXISTS`), and the app shows the same message as Android (`LinkState.BelongsToAnotherAccount`).

The entitlement's store entry is `sources.app_store`, whose presence the app reads as
`Entitlement.hasAppStoreSubscription` (to offer Manage subscription).

## 9. Strings and the app icon

`ios/TabsLite/Resources/Localizable.xcstrings` is a String Catalog that `node ios/scripts/generate-strings.mjs` makes from the
Android strings and their translations, so run it after changing `strings.xml`; CI fails if the catalog is out of date. Its keys are the
Android names, so a string means the same on both platforms and is translated once, in Crowdin. Strings only iOS needs are in
`ios/scripts/ios-strings.json`, with keys starting `ios_`. Crowdin shouldn't sync the catalog itself, or the same strings would be
translated twice.

What iOS says when it asks for the microphone or the local network is translated in the same way: the script also writes the
`InfoPlist.xcstrings` of the iPhone and Apple TV apps, from the `permission_*` strings. `project.yml` has the same texts in English,
which iOS requires, so change both.

Swift code reads strings with `L.s("key")` / `L.s("key", args...)` (`App/Strings.swift`), not `Text("literal")`,
so Xcode doesn't extract English text as keys.

The app icon is the Android launcher icon, rendered by `ios/scripts/render-app-icon.ps1` with dark and tinted variants. Run the script
again if the Android icon changes.
