# Binding the iOS screens to `:shared`

The SwiftUI screens depend only on the protocols and UI state structs in `ios/SharedStubs`. Today the
`SharedStubs` framework also holds fakes over sample data. Once the Kotlin ViewModels, repositories and Room
database live in a `:shared` Kotlin Multiplatform module, the fakes are replaced by one small adapter per
ViewModel, and the screens don't change.

**Status.** The app runs on `:shared`: `SharedApp` (ios/TabsLite/Bindings/SharedViewModelFactory.swift) calls
`createIosAppContainer` at launch, and `SharedViewModelFactory` wraps the Kotlin ViewModels (built by
`IosViewModels` in `shared/src/iosMain`, which fills in the Kotlin default arguments) in the adapters in
`ios/TabsLite/Bindings`. Every screen is bound. The fakes in `SharedStubs` stay for SwiftUI previews, unit tests
and the UI tests (`-fakes` on the command line, see `ViewModelSource`).

| Screens | ViewModels |
| --- | --- |
| All of them | Kotlin |

| Platform interface | iOS implementation |
| --- | --- |
| `TabsBackend` | `BridgedTabsBackend` (Kotlin, `commonMain/.../data/firebase`) over `FirestoreBridge` and `FunctionsBridge` (Swift, `Platform/FirebaseBridges.swift`); search, suggestions and Popular from `UltimateGuitarApi` |
| `AccountAuth` | `BridgedAccountAuth` over `AuthBridge` (Swift `FirebaseAuthBridge`, Firebase Auth): Google, Apple and email-link sign-in |
| `GoogleSignIn` | `BridgedGoogleSignIn` over `GoogleSignInBridge` (Swift `GoogleSignInService`, GoogleSignIn-iOS) |
| `EntitlementSource` | `BridgedEntitlementSource`: a listener on `entitlements/{uid}` through `FirestoreBridge` |
| `AccountFunctions` | `BridgedAccountFunctions` over `FunctionsBridge` (`deleteAccount`) |
| `ProPurchases` | `BridgedProPurchases` over `StoreBridge` (Swift `StoreKitService`, StoreKit 2), section 8 |
| `RemotePlaylistStore` | `BridgedRemotePlaylistStore` over `FirestoreBridge`: playlist sync and shared playlists |
| `AudioInput` | `BridgedAudioInput` (Kotlin: windows like Android's `MicrophoneAudioInput`) over `MicrophoneBridge` (Swift `MicrophoneService`, `AVAudioEngine` in measurement mode) |
| `AudioOutput` | Swift `SpeakerOutput` (`AVAudioPlayerNode`), implementing the Kotlin interface directly |
| `DocumentFiles` | Swift `PickedDocumentFiles`: files from `fileImporter`/`fileExporter`, by URL, inside security-scoped access |
| `TabPdfWriter` | Swift `IosTabPdfWriter`: Kotlin's `TabContent` blocks drawn by `UIKitTabPdfRenderer` |
| `FeedbackSender`, `ErrorReporter`, `MetricsSink` | Sentry Cocoa (`Platform/SentryServices.swift`), off without `SENTRY_DSN`; no PII, no screenshots |

### Two editions: `TabsLite` and `TabsLiteFoss`

`project.yml` builds the app twice from the same `TabsLite` sources, as the Android app has its `full` and
`foss` flavors (`Edition` in `:shared`):

| | `TabsLite` (scheme `TabsLite`) | `TabsLiteFoss` (scheme `TabsLite FOSS`) |
| --- | --- | --- |
| Edition | `Edition.FULL` | `Edition.FOSS` |
| Bundle ID | `com.gbros.tabslite` | `com.gbros.tabslite.foss` (two apps can't share one) |
| Container | `createIosAppContainer(...)` with the platform services above | `createIosFossAppContainer(documents, tabPdfWriter, feedback, newAudioInput, newAudioOutput)` |
| Tabs, songs, chord shapes, shared playlists | Firestore (`BridgedTabsBackend`, `BridgedRemotePlaylistStore`) | the read-only tabslite.com API (`ProxyTabsBackend`, `ProxyRemotePlaylistStore` in `shared/.../data/proxy`); only playlists shared with a link open |
| Search, suggestions, Popular | ultimate-guitar.com | ultimate-guitar.com |
| Accounts, Pro | Firebase Auth, Google and Apple sign-in, StoreKit | none: the `No*` stand-ins (`data/NoAccounts.kt`) |
| Error reports, metrics, feedback | Sentry | none; feedback and problem reports are an email to support@tabslite.com (`SupportEmail`) |
| Swift packages | Firebase, GoogleSignIn, Sentry | none linked (see below) |
| Links | `applinks:tabslite.com` and `tabslite://` | `tabslite://` only |

The `packages:` in `project.yml` are declared for the whole project, so Xcode still resolves (downloads) Firebase,
GoogleSignIn and Sentry when it builds the `TabsLite FOSS` scheme, though `TabsLiteFoss` doesn't link any of
them; the iOS workflow checks the built app has none of their classes. Both targets register the `tabslite://`
URL scheme, so with both installed on one device, iOS picks which one opens a `tabslite://` link.

`TabsLiteFoss` leaves out `Platform/FirebaseBridges.swift`, `Platform/AuthBridges.swift`,
`Platform/SentryServices.swift`, `Platform/StoreKitService.swift` and `GoogleService-Info.plist`, and compiles with
`SWIFT_ACTIVE_COMPILATION_CONDITIONS` `FOSS`. Swift uses `#if FOSS` only where code needs those files or has no
state to ask: `SharedApp` (which container), `SignInLinks` (no sign-in links), `Router.isInEdition` (no account or
create routes: links, `push` and NavigationLinks never open them, even if a button for one slipped through) and `TabsLiteApp` (the fakes' `FakeStore.accountsAvailable`, so `-fakes` screenshots look like this
edition). Everything else the screens hide comes from the UI states, mirrored in `SharedStubs/UiStates.swift`
with the Kotlin getters: `HomeUiState.showAccount`/`showImportTab`/`createTabOnWebUrl`/`sendsFeedbackByEmail`,
`TabUiState.showRating`/`showNote`/`newVersionOnWebUrl`/`suggestFixOnWebUrl`/`reportsProblemsByEmail`,
`TabChordsUiState.instrumentOptions`/`tuningOptions`, `SimplifyChordsUiState.showCustomize`,
`TunerUiState.showA4`, `TuningPickerUiState.shows`/`presetsFor`/`customTuningsFor`/`showCustomTunings`,
`AdvancedSettingsUiState.showProSettings`, `PlaylistUiState.canShare`,
`SharedPlaylistUiState.notFoundMayBePrivate` and `SearchUiState.createTabOnWebUrl`. Creating and editing a tab
open tabslite.com (`CreateOnWeb`: `/create`, `/create?q=`, `/create/tab?song=&from=`, `/create/tab?song=&fix=`) in
the browser.

Where this plan and the built module differ:

- No `iosX64`: the multiplatform `androidx.lifecycle` the ViewModels use doesn't publish it, so Intel Macs
  can't run the simulator build.
- The container is `createIosAppContainer(...)` (`shared/src/iosMain/.../IosAppContainer.kt`). It takes the
  Swift implementations as parameters and returns the shared `AppContainer`, whose repositories and
  `newAudioInput()`/`newAudioOutput()` the ViewModel factory uses. It also sets where `ErrorReports` and
  `UsageMetrics` send (an `ErrorReporter` and a `MetricsSink`, e.g. over Sentry Cocoa; pass nil to only log),
  and gives Now Playing a source that's always off.
- To end a ViewModel's `viewModelScope`, wrap it in `ViewModelLifetime(viewModel:)` and call `clear()` from the
  adapter's `deinit`.
- SKIE runs with its defaults, so Kotlin default arguments aren't Swift defaults: Swift passes every argument.
- The database is `AppDatabase.create()`, in the app's Documents directory on `BundledSQLiteDriver`.
- `AccountUiState.plusExpiresAt` is a `kotlin.time.Instant` (was `Date`): convert with
  `Date(timeIntervalSince1970: Double(instant.toEpochMilliseconds()) / 1000)`.
- `TunerViewModel` takes an `AudioOutput` (the speaker, for reference tones) after its `AudioInput`.
- The Kotlin interfaces section 4's Swift services implement, all parameters of `createIosAppContainer`:
  `TabsBackend` (Firestore and Functions; delegate search, suggestions and Popular to `UltimateGuitarApi`),
  `AccountAuth`, `GoogleSignIn`, `EntitlementSource`, `AccountFunctions`, `ProPurchases` (StoreKit),
  `RemotePlaylistStore`, `DocumentFiles` (files are opaque strings, e.g. a file URL), `TabPdfWriter`,
  `FeedbackSender`, `AudioInput`, `AudioOutput`, and optionally `ErrorReporter` and `MetricsSink`.

## 1. Export `:shared` as an XCFramework

In `shared/build.gradle.kts`:

```kotlin
plugins {
    kotlin("multiplatform")
    id("co.touchlab.skie") version "<latest>"   // see step 2
}

kotlin {
    val xcFramework = XCFramework("Shared")
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "Shared"
            isStatic = true
            export(libs.org.jetbrains.kotlinx.coroutines.core)   // so StateFlow types are visible to Swift
            xcFramework.add(this)
        }
    }
}
```

Build with `./gradlew :shared:assembleSharedXCFramework` (or `embedAndSignAppleFrameworkForXcode` from an
Xcode build phase). In `ios/project.yml`, replace the `SharedStubs` target with the framework:

```yaml
targets:
  TabsLite:
    dependencies:
      - framework: ../shared/build/XCFrameworks/release/Shared.xcframework
    preBuildScripts:
      - script: cd "$SRCROOT/.." && ./gradlew :shared:embedAndSignAppleFrameworkForXcode
        name: Build shared Kotlin
```

Keep `ios/SharedStubs/Models.swift`, `ChordModels.swift`, `OtherModels.swift`, `UiStates.swift`,
`ViewModels.swift` and `Services.swift` as the screens' contract (move them into the app target or a small
`UIModels` framework), keep the fakes for SwiftUI previews and UI tests, and add the adapters below.

## 2. SKIE (preferred) or KMP-NativeCoroutines

**SKIE** (`co.touchlab.skie`) is preferred. It changes the generated Swift API so that:

- `StateFlow<T>` is a Swift `AsyncSequence` (`SkieSwiftStateFlow<T>`) with a synchronous `.value`;
- sealed classes and interfaces (`LoadingState`, `SharedPlaylistUiState.Status`, `ChordMarker`,
  `AccountRepository.LinkState`) can be switched over exhaustively with `onEnum(of:)`;
- Kotlin enums are Swift enums with lowerCamelCase cases (which the Swift mirrors already use);
- `suspend` functions are Swift `async throws` functions, cancelled with the Swift task;
- default arguments are available (with `SkieConfiguration` `DefaultArgumentInterop`).

**KMP-NativeCoroutines** is the alternative: annotate each `StateFlow` with `@NativeCoroutinesState` and each
`suspend fun` with `@NativeCoroutines`, then use `asyncSequence(for:)` and `asyncFunction(for:)` from its
Swift package. It needs those annotations in the Kotlin code, and sealed classes stay classes to cast, so SKIE
needs less code on both sides.

## 3. One adapter per ViewModel

Each adapter is an `@Observable` class that owns the Kotlin ViewModel, collects its `StateFlow` on the main
actor, converts the Kotlin UI state to the Swift struct, and forwards events. It clears the Kotlin ViewModel
(`ViewModelLifetime(viewModel:).clear()` from `:shared`, since `ViewModel.clear` is internal) when it's deinitialized, which ends the `viewModelScope`.

```swift
import Shared
import SharedStubs   // the contract: UI state structs and protocols

@Observable @MainActor
final class SongVersionViewModelAdapter: SongVersionViewModeling {
    private let kotlin: Shared.SongVersionViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state = SongVersionUiState()
    let tabSearchBarViewModel: any TabSearchBarViewModeling
    private var collecting: Task<Void, Never>?

    init(_ kotlin: Shared.SongVersionViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        tabSearchBarViewModel = TabSearchBarAdapter(kotlin.tabSearchBarViewModel)
        collecting = Task { [weak self] in
            for await value in kotlin.state {            // SKIE: StateFlow is an AsyncSequence
                self?.state = SongVersionUiState(value)  // a convert-init per UI state type
            }
        }
    }

    deinit { collecting?.cancel(); lifetime.clear() }

    func onTypeSelected(type: TabType) { kotlin.onTypeSelected(type: Shared.TabType(type)) }
}

extension SongVersionUiState {
    init(_ k: Shared.SongVersionUiState) {
        self.init(
            songName: k.songName,
            typeCounts: Dictionary(uniqueKeysWithValues: k.typeCounts.map { (TabType($0.key), Int($0.value)) }),
            selectedType: k.selectedType.map(TabType.init),
            versions: k.versions.map(Tab.init)
        )
    }
}
```

The convert-inits are mechanical (Kotlin `Int` arrives as `Int32`, `Long` as `Int64`, `Float` as `Float`,
`List` as `[T]`, `Set` as `Set<T>`, `Map` as `[K: V]`, nullable values as optionals). They could be dropped by
using the Kotlin types directly in the screens, but keeping Swift structs means previews and tests don't need
the Kotlin framework, and Swift gets value types with `Hashable`.

`ViewModelFactory` gets a KMP implementation, `SharedViewModelFactory`, built from the iOS `AppContainer`
(`createIosAppContainer(...)`, see "Status"), whose methods construct each Kotlin ViewModel with the
container's repositories, as each Android destination does, and wrap it in its adapter. `TabsLiteApp` swaps
`FakeViewModelFactory` for it.

### Kotlin API each adapter needs

All ViewModels: the class, its constructor (repositories from the shared `AppContainer`, route arguments), its
`state: StateFlow<XxxUiState>`, a `clear()` to end `viewModelScope`, and every event below as a public function.
"Session (c)" refers to the Android prep work that replaces Android types in ViewModels (see below).

| Adapter | Kotlin ViewModel and state | Kotlin functions called | Types converted |
| --- | --- | --- | --- |
| `TabSearchBarAdapter` | `TabSearchBarViewModel`: `query` (session (c) turns this Compose state into a `StateFlow<String>`), `suggestions: StateFlow<SearchSuggestionsUiState>` | `onQueryChange(newQuery)` | `SearchSuggestionsUiState` (`tabs`, `searches`; Now Playing fields ignored), `TabSuggestion`, `Tab` |
| `HomeViewModelAdapter` | `HomeViewModel(tabs, playlists, account, settings, nowPlaying = no-op, ioDispatcher, storage, feedback)`, `state: StateFlow<HomeUiState>`, `tabSearchBarViewModel` | `onStorageFullTryAgain`, `setAppTheme`, `setTextStyle`, `setAutoscrollMode`, `sortFavorites`, `sortPopular`, `sortPlaylists`, `createPlaylist`, `toggleSongSelected`, `clearSongSelection`, `chooseSelectionTargetPlaylist`, `createSelectionTargetPlaylist`, `addSelectedSongsToPlaylist`, `exportPlaylists(destination)` and `importPlaylists(source)` with session (c)'s platform file type instead of `Uri`/`ContentResolver`, `sendFeedback(message, email, screenshot = null)`, `onUserMessageShown` | `HomeUiState`, `SongListUiState`, `PlaylistTab`, `PlaylistEntry`, `Playlist`, `SongSelectionUiState`, `SortBy`, `PlaylistsSortBy`, `ThemeSelection`, `FontStyle`, `AutoscrollMode`, `UserMessage` (with session (c)'s message enum) |
| `SearchViewModelAdapter` | `SearchViewModel(query, artistId, allowPending, letUserChooseTypes, tabs, settings, nowPlaying, edition)`, `state`, `tabSearchBarViewModel` | `onMoreSearchResultsNeeded`, `onRetry`, `onTypeToggled(type)` | `SearchUiState`, `SongSearchResult`, `TabType`, `LoadingState` |
| `SongVersionViewModelAdapter` | `SongVersionViewModel(songId, tabs, nowPlaying, initialType)`, `state`, `tabSearchBarViewModel` | `onTypeSelected(type)` | `SongVersionUiState` |
| `TabViewModelAdapter` | `TabViewModel(tabId, entryId, defaultFontSize, tabs, playlists, account, settings, audioInput, ioDispatcher, feedback)`, `state: StateFlow<TabUiState>` | `onExport(format, exportFile)` (platform file), `sendFeedback`, `onUserMessageShown`, `onTransposeResetClick`, `onTransposeUpClick`, `onTransposeDownClick`, `onReload`, `onChordClick`, `onChordDetailsDismiss`, `onAutoscrollSliderValueChange`, `onAutoscrollSliderValueChangeFinished`, `onAutoscrollButtonClick`, `onScreenHidden`, `onAutoscrollModeChange`, `onMicrophonePermissionResult`, `onFollowPositionSet`, `onFavoriteButtonClick`, `onRate`, `onSaveNote`, `onAddPlaylistDialogPlaylistSelected`, `onAddToPlaylist`, `onCreatePlaylist`, `onZoom`, `onZoomFinished`, `onInstrumentSelected`, `onTuningSelected`, `onUseFlatsToggled`, `onChordNotationChange`, `onChordsPinnedToggled`, `onSimplifyLevelChange`, `onSimplifyCustomizeToggled`, `onSimplifyQualityToggled`, `onSimplifyKeepBassToggled`, `onSimplifyKeepRepeatsToggled` | `TabUiState`, `TabPlaylistUiState`, `AutoscrollUiState` (+ `delayMs`, `systemBarsHidden`), `TabChordsUiState`, `SimplifyChordsUiState` (+ `active`), `ChordDetailsUiState`, `AddToPlaylistUiState`, `TabContentBlock` and its spans (session (c)), `ChordVariation`, `ChordMarker.*`, `Finger`, `Instrument`, `ChordTuning` (with a name key instead of `nameRes`), `ChordNotation`, `PianoChordVoicing`, `ChordCustomization`, `ChordQuality`, `ChordSequence`, `ChordEvent`, `ChordFollowStatus`, `PageTurnerMode`, `UseFlatsToggleLocation`, `TabFileFormat` |
| `PlaylistViewModelAdapter` | `PlaylistViewModel(playlistId, playlists, account)`, `state` | `share(onShared)`, `stopSharing`, `dismissShareError`, `invite(onInvited)`, `loadPeople`, `removeMember(uid)`, `moveEntry`, `entryRemoved`, `playlistDeleted`, `descriptionChanged`, `titleChanged`, `toggleSongSelected`, `clearSongSelection`, `chooseSelectionTargetPlaylist`, `createSelectionTargetPlaylist`, `addSelectedSongsToPlaylist`, `onUserMessageShown` | `PlaylistUiState` |
| `SharedPlaylistViewModelAdapter` | `SharedPlaylistViewModel(shareId, playlists, edition)`, `state` | `retry`, `saveCopy(onSaved)` | `SharedPlaylistUiState` and its sealed `Status` (`Loaded` with `lockedTabIds`, `isJoiningTabs`), `SharedPlaylist.Snapshot` (`isMember`), `SharedPlaylist.Entry` |
| `JoinAdapter` | `JoinViewModel(target, id, secret, tabs, playlists, account)` (`IosViewModels.joinTab` / `joinPlaylist`), `state` | `onNameChange(name)`, `join` | `JoinUiState`, sealed `JoinStatus`; the target is the adapter's |
| `TabSharingAdapter` | `TabSharingViewModel(tabId, tabs, playlists, account)`, `state` | `createInvite(onCreated)`, `loadPeople`, `removePerson(uid)`, `leave`, `onMessageShown` | `TabSharingUiState`, `SharingRules.Access` |
| `CreateTabViewModelAdapter` | `CreateTabViewModel(selectedSongId, startingContentTabId, editTabId, tabs, playlists, settings, account, clock, importFile, editOwn, initialSongQuery)` (`selectedSongId` null for a new tab whose song is picked in the editor), `state` with session (c)'s typed `content` and selection ints, `versionDescription`, `summary`, and the visual editor's `editor: DocumentEditorState` | `CreateTabActions`: `difficultyUpdated`, `capoUpdated`, `contentUpdated(text, selectionStart, selectionEnd)` (session (c)'s replacement for `TextFieldValue`), `versionDescriptionUpdated`, `summaryUpdated`, `tuningUpdated`, `tuningSheetClosed`, `insertChord`, `editorModeUpdated`, `songQueryUpdated`, `songPicked(SongChoice)`, `newSongUpdated(songName, artistName, genre)`, `newSongPicked`, `submitTab`. `IDocumentEditorActions`: `sectionTextChanged(sectionIndex, text, selection: TextSelection, composition: TextSelection?)`, `addChord`, `addChordAtCursor`, `renameChord`, `moveChord`, `removeChord`, `insertSectionHeader`, `insertTablature`, `staffCellTapped`, `fretPadKey(FretPadKey)`, `closeFretPad`, `editStaffAsText`, `deleteStaff` | `CreateTabUiState`, `SongPickerState`, `SongChoice`, `ArtistMatch`, `SongGenre`, `DocumentEditorState`, `TextSelection`, `CreateTabMode`, `SubmitProblem`, `TabDifficulty`, `TabTuning`, `EditorMode`, and from `data/tab/editor`: `EditorContent`, `EditorSection`, `DocLine`, `EditorLine` (`ChordLine`/`RawLine`), `PlacedChord`, `DocPosition`, `DocSelection`, `StaffCursor`, `TabStaff.symbols`; `FretPadKey` moves from `ui/create` to `:shared` |
| `TunerViewModelAdapter` | `TunerViewModel(settings, account, audioInput)`, `state` | `startListening`, `stopListening`, `setMode`, `selectString`, `playReferenceTone`, `setA4`, `setHapticsEnabled`, `onPermissionResult` | `TunerUiState`, `TunerReading`, `Tuning` (name key instead of `nameRes`), `TunerInstrument`, `TunerMode` |
| `TuningPickerViewModelAdapter` | `TuningPickerViewModel(settings, account, initialInstrument)`, `state` | `showInstrument`, `showInstrumentList`, `selectTuning`, `saveCustomTuning`, `deleteCustomTuning` | `TuningPickerUiState` |
| `AdvancedSettingsViewModelAdapter` | `AdvancedSettingsViewModel(settings, account, nowPlaying = no-op)`, `state` | `setAutoscrollButtonOpacity`, `setAutoscrollHideSystemBars`, `setPageTurnerMode`, `setChordNotation` | `AdvancedSettingsUiState` |
| `AccountViewModelAdapter` | `AccountViewModel(account)`, `state` | `subscribe()` (with the platform billing interface instead of an `Activity`), `signInWithApple(idToken, rawNonce)` (new), `signInWithGoogle()` (with the platform sign-in interface instead of a `Context`), `sendEmailLink`, `finishEmailSignIn`, `retryLink`, `signOut`, `deleteAccount`, `dismissError`; plus `AccountRepository.pendingEmailLink` for navigation | `AccountUiState`, `LinkState`; `Date` from the Kotlin instant |

### What the Kotlin side still has to provide

These are the points where the Android ViewModels use Android types today; the prep sessions are replacing
them, and the Swift contract assumes their results:

- **Messages** (session (c)): `UserMessage.messageStringRef` and `LoadingState.Error.messageStringRef` become
  a message enum. The Swift `MessageKey` uses the Android string names as raw values, so if the Kotlin enum's
  entries are named after the strings (or carry the name), the adapter maps by name.
- **Tab content** (session (c)): `TabContentBlock.content: AnnotatedString` becomes plain text with spans; the
  Swift `TabContentBlock`/`TabSpan` expect `chord(name, inline)` and `link(url)` spans with UTF-16 offsets.
- **Typed text** (session (c)): `TabSearchBarViewModel.query` and
  `CreateTabViewModel.content`/`versionDescription`/`summary` move into the UI state, and `TextFieldValue`
  becomes text plus selection ints.
- **Files, PDF, microphone** (session (c)): `Uri`/`ContentResolver` parameters become a platform file
  interface; `AudioInput` becomes an interface.
- **Firebase, sign-in, billing** (session (b)): `AccountRepository` takes platform interfaces for Google sign-in
  and store billing instead of an `Activity`/`Context`; it also needs a Sign in with Apple credential path
  (`OAuthProvider.credential("apple.com", idToken, rawNonce)` with the Firebase iOS SDK).
- **Resource IDs**: `ChordTuning.nameRes`, `Tuning.nameRes`, `Instrument.nameRes`, `TunerInstrument.nameRes`
  are Android `R.string` IDs. The Swift types use the string's name (`nameKey`); the Kotlin side should expose
  the name too (or an enum the adapter maps).
- **Now Playing**: `NowPlayingRepository` gets a no-op iOS implementation, and the Now Playing UI state fields
  are ignored.
- **Visual tab editor**: `data/tab/editor` (`TabDocument`, `EditorContent`, `TabMarkup`, `TabStaff`) is already in
  `:shared` (`shared/src/commonMain`, since #361); `ios/SharedStubs/Editor/TabEditor.swift` is a line-for-line port the adapter
  replaces, and `ios/TabsLiteTests/TabEditorTests.swift` ports its tests. The ViewModel side is already shaped for
  iOS (#357): the editor state is `CreateTabUiState.editor: DocumentEditorState`, and `sectionTextChanged` takes
  `TextSelection`s. `FretPadKey`, `TextSelection` and `DocumentEditorState` move with the ViewModel to `:shared`.

Once those sessions' PRs merge, compare the renamed UI state fields with `ios/SharedStubs/UiStates.swift` and
rename the Swift fields to match (they're named after the Kotlin fields on `master` as of this PR).

## 4. Platform services

`ios/SharedStubs/Services.swift` defines the platform services as Swift protocols with fakes. In the KMP build
each Kotlin interface (from sessions (b) and (c)) is implemented in Swift and passed to the shared
`AppContainer`:

| Protocol | Kotlin counterpart | iOS implementation plan |
| --- | --- | --- |
| `AudioInput` | `com.gbros.tabslite.audio.AudioInput` (a class on master; session (c) makes it an interface with `sampleRate` and `windows(windowSize, hopSize): Flow<FloatArray>`) | `AVAudioSession` category `.playAndRecord` (mode `.measurement`, which turns off voice processing, so the tuner hears the instrument as it is), then `AVAudioEngine`: install a tap on `inputNode` with its own format, convert buffers to mono `Float32` at the hardware sample rate (`AVAudioConverter` if the format isn't already float mono), push the samples into a ring buffer, and emit `windowSize` windows every `hopSize` samples. The Kotlin `Flow<FloatArray>` is built from a Swift callback (`callbackFlow` in Kotlin calling a Swift `AudioSampleSink`). Stop the engine and deactivate the session when the flow is cancelled. Permission: `AVAudioApplication.requestRecordPermission` (the screens already ask and report the result to the ViewModels). `playReferenceTone` uses an `AVAudioSourceNode` sine on the same engine. |
| `FeedbackSender` | `com.gbros.tabslite.utilities.FeedbackSender` | Sentry Cocoa SDK `SentrySDK.capture(feedback:)` |
| `StorageStatus` | `com.gbros.tabslite.ui.home.StorageStatus` | `URLResourceValues.volumeAvailableCapacityForImportantUsage` against the database size; `restartApp()` reopens the database |
| `GoogleSignInProvider` | session (b)'s sign-in interface (Credential Manager on Android) | GoogleSignIn-iOS SDK: `GIDSignIn.sharedInstance.signIn(withPresenting:)` with the Firebase iOS client ID, returning the ID token and access token for `GoogleAuthProvider.credential` |
| `AppleSignInProvider` | new: session (b)'s auth interface needs an Apple credential | SwiftUI `SignInWithAppleButton` (already in `AccountScreen`) with a SHA-256 nonce (`AppleNonce`), then `OAuthProvider.appleCredential(withIDToken:rawNonce:fullName:)` in Firebase Auth. Needs the Sign in with Apple capability and the Apple provider turned on in Firebase. |
| `StoreBilling` | `PlayBilling` (session (b) puts it behind a billing interface) | StoreKit 2: `Product.products(for: ["tabslite_pro_yearly"])` for `plusPrice` (`displayPrice`; the auto-renewable yearly subscription is priced at $8.99 a year in App Store Connect), `product.purchase(options: [.appAccountToken(uid UUID)])`, a `Transaction.updates` listener started at launch, `Transaction.currentEntitlements` for the current subscription, and `AppStore.showManageSubscriptions(in:)`. The backend needs an App Store counterpart of `linkPlayPurchase` (App Store Server API to verify the signed transaction, and App Store Server Notifications V2 instead of Play RTDN) writing `entitlements/{uid}.sources.app_store`, which the backend's store-agnostic entitlements already allow. |
| `TabPdfRenderer` | `TabPdf.kt` (session (c) puts it behind an interface) | `UIKitTabPdfRenderer` (done, in the app): `UIGraphicsPDFRenderer`, A4 pages, chords drawn above their characters |
| File import/export | session (c)'s platform file interface | `fileImporter` / `fileExporter` (done in the screens). The exporter creates the file where the user chooses and the ViewModel writes to the returned URL inside `startAccessingSecurityScopedResource()`. The adapter turns the `URL` into the Kotlin file type (`okio`/`kotlinx-io` `Path`, or a small `PlatformFile` wrapping `NSURL`). |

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
`macos-15` runner: it runs `:shared:iosSimulatorArm64Test` and compiles `:shared` for devices, then checks
the string catalog is up to date, runs `xcodegen generate`, `xcodebuild build-for-testing`, builds the
`TabsLite FOSS` scheme and checks that app has no Firebase, Google sign-in, Sentry or StoreKit in it. Only then
does it boot the simulators (xcodebuild stalls for minutes while one boots): `xcodebuild test-without-building`
runs the unit and UI tests (`TabsLiteUITests`, on the fakes) on an iPhone simulator and the UI tests on an iPad,
and `ios/scripts/screenshots.sh` opens each main screen with `-tab`/`-route tabslite://...` launch arguments and
saves light and dark screenshots as the `ios-screenshots` artifact (first the bound screens on the real backends,
then every screen on the fakes), then the FOSS app's (`screenshots.sh ... foss`) in `foss/`. Both app targets build the `Shared` framework themselves in a pre-build script
(`./gradlew :shared:embedAndSignAppleFrameworkForXcode`), so a Mac needs JDK 21 and the job sets one up. The
screenshots are only taken when `ios/` or `shared/` changed, or when the workflow is run by hand.

On a Mac: `brew install xcodegen`, `cd ios && xcodegen generate && open TabsLite.xcodeproj`. Simulator builds
don't need signing; device builds need a team with the Associated Domains and Sign in with Apple capabilities.

## 7. Firebase from Kotlin: the bridges

The Firestore and Functions code is Kotlin, in `shared/src/commonMain/kotlin/com/gbros/tabslite/data/firebase`,
written against two small callback interfaces, `FirestoreBridge` and `FunctionsBridge` (`FirebaseBridge.kt`),
which Swift implements over the Firebase iOS SDK (Swift Package Manager, `project.yml`). So the queries and writes
are built in Kotlin, the same ones the Android app's `BackendConnection` sends (keep the two in step), and they're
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
`GoogleService-Info.plist` is committed in `ios/TabsLite` (public client config, like `app/src/full/res/values/firebase.xml`).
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
provider turned on (ios/RELEASING.md).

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
