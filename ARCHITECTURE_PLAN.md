# Architecture plan

A plan for moving the Android app to a plain, readable MVVM. The aim is less code and fewer
concepts, not more layers. No use-case classes, no domain/data mapper layers, no splitting files
just to follow a pattern.

**Status: done.** All six steps below have landed. The sections below are kept as the record of
why the app is shaped this way; "Where things stand" describes the app before the work started.

## Where things stand

The app works and has good bones: Compose, one `NavHost`, Room as the source of truth, ViewModels
behind state interfaces, and pure logic already pulled out and tested (`PlaylistSync`,
`TabContent`, `PianoChord`, the tuner). What makes it harder to read than it needs to be:

| Problem | Where | Cost |
|---|---|---|
| Hilt only builds ViewModels. Every dependency is still passed in by hand as an `@Assisted` param, so each VM needs a factory interface, and 11 screens call `AppDatabase.getInstance(LocalContext.current)` | every VM and screen | Boilerplate, plus Hilt held back the Kotlin upgrade (#228) |
| ~40 `CoroutineScope(Dispatchers.IO).launch` calls instead of `viewModelScope` | VMs, `HomeActivity`, `DataAccess` | Work isn't cancelled when a screen closes; results are posted from background threads |
| State is dozens of separate `LiveData` fields per screen (`ITabViewState` has 45), joined with a hand-written `combine` | `viewmodel/`, `utilities/LiveDataExtensions.kt` | 124 `observeAsState` calls; `observeForever` leaks in `SongVersionViewModel` and `TunerViewModel` |
| A one-file-per-concept `I*ViewState` interface for every screen | `view/*/I*ViewState.kt` | 11 extra files that only exist so previews can fake a VM |
| Four copies of the tab model: `Tab`, `TabDataType` (same fields), `TabWithDataPlaylistEntry` (same fields again plus entry columns), and `ITab`; plus `IPlaylist`, `IPlaylistEntry` and `IDataPlaylistEntry` (an `open class` named like an interface). **Fixed by step 3** | `data/tab/`, `data/playlist/` | Every new tab field means editing 4 places |
| Model objects still orchestrate I/O: `ITab.load(dataAccess, backend)`, `Search(dataAccess, backend)`. (#249 already made `TabsBackend` return data instead of writing to the database). **Fixed by steps 3 and 4** | `data/` | Hard to follow where data comes from |
| Global `object` singletons for the account and sync (`AccountManager`, `PlaylistSyncManager`, `PlaylistShareManager`, `BillingManager`). `BackendConnection` is an `object` too, but it's now behind the `TabsBackend` interface that tests fake. **Fixed by step 4** | `utilities/` | Hidden dependencies; all of `utilities/` is really the data layer |
| Startup work (default rows, top tabs, the empty-tab downloader) lives in `HomeActivity`. **Fixed by step 1** | `HomeActivity.kt` | Runs again on every activity recreate, each time adding another downloader that's never cancelled |
| `TabViewModel` is 904 lines: tab display, PDF rendering, autoscroll curve math, chord sheet, add-to-playlist dialog | `viewmodel/TabViewModel.kt` | And its 25 callbacks are wired twice, once per route |
| Preferences are parsed from strings in each VM (`Instrument.valueOf(p.value)`), with defaults repeated in `DefaultData` | `HomeViewModel`, `TabViewModel`, `DefaultData` | Same default in several places |
| ViewModels live in `viewmodel/`, far from the screens they drive in `view/<feature>/` | | Two folders to open for one screen |

## The target, in one picture

```
Compose screen  ──state──▶  draws one XxxUiState
     │ callbacks
     ▼
ViewModel       ──▶  exposes StateFlow<XxxUiState>, launches work in viewModelScope
     │
     ▼
Repository      ──▶  one per area (tabs, playlists, settings, account); owns cache-then-network
     │
     ▼
Room DAO · TabsBackend (ultimate-guitar + Firestore tabs) · account/sync Firestore
```

Three rules cover most of it:

1. **Room is the source of truth.** Repositories write network results into Room; screens observe
   Room through `Flow`. (This is already how the app mostly works. Keep it.)
2. **One state object per screen.** A ViewModel exposes a single `StateFlow<XxxUiState>` (an
   immutable data class) and plain functions for user actions. The screen composable takes the
   state and lambdas, so previews just build a `XxxUiState(...)`. No state interfaces.
3. **Dependencies come from one place.** A small `AppContainer` created in `TabsLiteApplication`
   owns the database, the APIs and the repositories. Nothing else is a global.

## Decisions

### Drop Hilt for a hand-written container

Hilt currently earns nothing: it only creates ViewModels, and every real dependency is passed by
hand anyway. It also pins the Kotlin version. A manual container is short and has no annotation
processing. Step 1 adds `AppContainer` with the database, the backend, an app-wide scope and the
startup work; later steps add the repositories to it:

```kotlin
class AppContainer(context: Context) {
    val database by lazy { AppDatabase.getInstance(context) }  // lazy: can't open when storage is full
    val backend: TabsBackend = BackendConnection
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // later steps
    val settings by lazy { SettingsRepository(database.dataAccess()) }
    val tabs by lazy { TabRepository(database, backend) }
    val playlists by lazy { PlaylistRepository(database, backend, tabs) }
    val account by lazy { AccountRepository(context, database.dataAccess()) }

    /** App-wide background work that used to live in HomeActivity. Only the first call does anything */
    fun startBackgroundWork() { /* account/sync, default rows, top tabs, empty-tab downloader */ }
}
```

ViewModels are created with the lifecycle library's `viewModel { }` initializer, so there are no
factory interfaces. The destination reads its typed route and passes the plain values, which keeps
the ViewModel easy to build in tests (`SongVersionScreen.kt` is the template):

```kotlin
composable<SongVersionRoute> { entry ->
    val songId = entry.toRoute<SongVersionRoute>().songId
    val app = LocalContext.current.appContainer
    val viewModel = viewModel { SongVersionViewModel(songId, app.tabs) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    SongVersionScreen(state, ...)
}
```

`UriHandler`, `Context` and navigation callbacks stop going into ViewModels. The VM exposes what
should happen (a URL in state, an "open playlist entry N" callback result), and the screen does it.

*Alternative:* keep Hilt but use it fully (`@Module` for the DB, `@Inject` repositories,
`SavedStateHandle` instead of assisted params). It's similar in size, but keeps the processor and
the Kotlin version coupling. Recommend dropping it.

### `StateFlow` instead of `LiveData`

Room already returns `Flow`. Using `Flow` end to end gives `combine`, `map`, `flatMapLatest` for
free (delete `LiveDataExtensions.kt`), removes `observeForever`, and screens collect once with
`collectAsStateWithLifecycle()`.

```kotlin
data class SongVersionUiState(
    val songName: String = "",
    val versions: List<Tab> = emptyList(),
)

class SongVersionViewModel(private val songId: String, private val tabs: TabRepository) : ViewModel() {
    val state = tabs.observeVersions(songId)
        .map { versions -> SongVersionUiState(versions.firstOrNull()?.songName.orEmpty(), versions.sortedByDescending { it.votes }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SongVersionUiState())

    init {
        viewModelScope.launch { tabs.refreshVersions(songId) }  // errors are logged in the repository
    }
}
```

Big screens group their state with nested data classes (`TabUiState(tab, playlist, autoscroll,
chordSheet, prefs)`) rather than 45 flat fields.

One-off feedback stays as it is now: a `userMessage: UserMessage?` field in the state plus an
`onUserMessageShown()` call. `LoadingState` stays.

### Coroutines

- ViewModels use `viewModelScope`. Room's suspend functions and Firestore's `await()` are already
  main-safe, so most `Dispatchers.IO` disappears; keep `withContext(Dispatchers.IO)` only around
  blocking calls (OkHttp/`URL` reads, file streams, PDF writing), inside the repository or helper
  that does them. ViewModels take an `ioDispatcher` today so `TestApp` can control background
  work; once they use `viewModelScope`, `TestApp`'s `Dispatchers.setMain(dispatcher)` covers that,
  and the parameter stays only where a VM still does blocking work.
- App-wide work (sync, empty-tab downloads, top tabs) runs in `AppContainer.appScope`, started once
  per process. `HomeActivity` starts it after its storage-full check, since it opens the database.

### One tab model

- Merge `Tab` and `TabDataType` into one immutable `@Entity(tableName = "tabs") data class Tab`
  with `val`s. Same table and column names, so **no migration**.
- Replace `TabWithDataPlaylistEntry` with `data class PlaylistTab(@Embedded val tab: Tab,
  @Embedded val entry: PlaylistEntry)`. Column names already don't collide (`id` vs `entry_id`,
  etc.); the joined playlist title can be an extra nullable field if any screen still needs it.
- Delete `ITab`, `IPlaylist`, `IPlaylistEntry`, `IDataPlaylistEntry`. Code that accepted "any tab"
  takes `Tab`; code that needs the entry takes `PlaylistTab`.
- Model classes do no I/O. `ITab.load()` and `Tab.fetchAllEmptyPlaylistTabsFromInternet()` move
  into a first `TabRepository` (`Search` isn't a model class, so it moves with the rest in step 4).
  `getCapoText(context)` becomes a `@Composable` helper in the UI.
- Wire DTOs in `data/servertypes/` stay; each gets a `toTab()`.

The exported schema in `app/schemas` (added in #249) must come out unchanged, which proves the
tables didn't change.

### Repositories, split by area, not by pattern

Four repositories, each one file, replacing `utilities/` singletons and the logic inside entities.
The DAO stays a single `DataAccess` interface; it's long but it's just queries, and splitting it
buys little. Non-SQL logic that's crept into it (ordering a linked list, building suggestion lists)
moves out into pure functions in the repository or model file, where it can be unit tested.

| Repository | Takes over from | Owns |
|---|---|---|
| `TabRepository` | `Search`, `ITab.load`, the store-what-the-backend-returned code in VMs, `SearchSuggestions` | get/observe tab, load-with-fetch, search paging, suggestions, song versions, chord variations, create song/tab |
| `PlaylistRepository` | playlist parts of `DataAccess` default methods, `HomeViewModel` import/export, the empty-tab downloader and top tabs in `AppContainer`, `PlaylistShareManager`, `PlaylistSyncManager` | playlists, favorites, reordering (keeps both links), import/export, sharing, sync |
| `SettingsRepository` | string parsing in VMs, `DefaultData.insertDefaultPreferences` | `val settings: Flow<Settings>` where `Settings` is a data class of typed values with defaults; setters per value. Missing rows just mean "default", so the startup insert goes away. Storage stays the `Preference` table |
| `AccountRepository` | `AccountManager`, `BillingManager` | sign-in, Pro status, purchases |

`TabsBackend` stays the network seam: repositories take it, and tests keep faking it with
`FakeTabsBackend`. Splitting `BackendConnection`'s implementation into one file per backend
(ultimate-guitar, Firestore) is optional, only if it reads better.

`PlaylistSync` (pure planning logic) and its tests stay exactly as they are.

### Platform services behind interfaces

To prepare for an iOS port with Kotlin Multiplatform, the repositories in `data/` reach Firebase
(Firestore, Auth, Functions), Credential Manager's Google sign-in and Play Billing only through
plain-Kotlin interfaces, declared in `data/` next to the code that uses them. The Android
implementations live together in `platform/`, so that one package is everything that moves to
`androidMain` (and that iOS has to provide), while `data/` stays shareable:

| Interface (`data/`) | Used by | Android implementation (`platform/`) |
|---|---|---|
| `sync/RemotePlaylistStore`: the account's `playlists` documents, `users/{uid}.favoritesPlaylistId`, shared playlists | `PlaylistSyncer`, `PlaylistSharing` | `FirestoreRemotePlaylistStore` |
| `AccountAuth`: the signed in user, Google ID token and email link sign-in, sign-out | `AccountRepository` | `FirebaseAccountAuth` |
| `GoogleSignIn`: the system's Google account picker, returning an ID token | `AccountRepository` | `CredentialManagerGoogleSignIn` |
| `EntitlementSource`: `entitlements/{uid}` as plain values | `AccountRepository` | `FirestoreEntitlementSource` |
| `AccountFunctions`: the `linkPlayPurchase` and `deleteAccount` callables | `AccountRepository` | `FirebaseAccountFunctions` |
| `ProPurchases`: the Pro product and price, buying it, this device's purchase | `AccountRepository` | `PlayBillingPurchases` |

Documents cross these interfaces as plain maps and data classes, with server times as epoch
milliseconds. Flows that show system UI (the account picker, the purchase sheet) take a `UiHost`,
an opaque handle the UI passes in and the Android side unwraps to its `Activity`
(`ActivityUiHost`), so no interface mentions `Activity` or `Context`. `TabRequestType` is plain
too: `TabRequestTypeFields` converts it to and from document fields where `BackendConnection`
reads and writes Firestore. Tests implement every interface with fakes in `testing/`.

On iOS these will be implemented either with GitLive's Kotlin Multiplatform Firebase SDK (in
Kotlin) or in Swift against Firebase's iOS SDK and StoreKit, decided at the port; either way the
shared code only sees these interfaces. `TabsBackend`/`BackendConnection` is already such a seam
for tab content and is left as it is.

### Shared module

The iOS app uses the same ViewModels, repositories and database as the Android app, through a
Kotlin Multiplatform module, `:shared`. It has the Android target and `iosArm64` and
`iosSimulatorArm64`; there's no `iosX64` (Intel simulators), because the multiplatform
`androidx.lifecycle` the ViewModels use no longer publishes it.

- **`commonMain`** has everything that doesn't need a platform: the models, `AppDatabase` and the
  DAO, the repositories, the ultimate-guitar.com client, the audio analysis, the ViewModels and
  the `AppContainer` core. Packages didn't change in the move, so a screen in `:app` and its
  ViewModel in `:shared` still share a package.
- **`androidMain` and `iosMain`** hold the `expect`/`actual` pieces: `AppLog` (logcat / NSLog), the
  Ktor engine (OkHttp / Darwin) and its offline errors, and how the database is opened. Android
  keeps opening `local-tabs-db` the way it always has (Room without a driver, on the framework's
  SQLite), so upgrades from every past version work unchanged. iOS uses `BundledSQLiteDriver`.
  Both run the same migrations, which only run SQL on a connection.
- **Bigger platform services are interfaces** in `commonMain` (the table above, plus `TabsBackend`,
  `DocumentFiles`, `TabPdfWriter`, `AudioInput`/`AudioOutput`, `FeedbackSender`, `ErrorReporter`,
  `MetricsSink`), which the common `AppContainer` takes as constructor parameters.
  `AndroidAppContainer` in `:app` passes the Android implementations, and `createIosAppContainer`
  takes the Swift ones.
- **`:app` is the Android shell**: Compose UI, navigation, resources, and the Android
  implementations.
- **`:testing` holds the fakes** of those interfaces, so tests in both modules can use them. The
  Robolectric scenario tests stay in `:app`.

Swift sees the module as the static `Shared` XCFramework, with SKIE making flows, `suspend`
functions, sealed classes and enums idiomatic Swift; `ios/INTEGRATION.md` describes how the SwiftUI
screens bind to it. Kotlin/Native only builds iOS targets on macOS, so `.github/workflows/shared-ios.yml`
runs the common tests on the iOS simulator and builds the framework there.


### Packages: by feature, VM next to its screen

```
com.gbros.tabslite
  TabsLiteApplication.kt   AppContainer.kt   HomeActivity.kt   NavGraph.kt
  data/
    AppDatabase.kt  DataAccess.kt  Converters.kt
    Tab.kt  Playlist.kt  Settings.kt  ...        (entities and small model types)
    TabRepository.kt  PlaylistRepository.kt  SettingsRepository.kt  AccountRepository.kt
    remote/  TabsBackend.kt  BackendConnection.kt  (+ existing DTOs)
    chord/  sync/  tuner/  tab/editor/            (pure logic, unchanged)
  audio/                                          (unchanged)
  ui/
    home/      HomeScreen.kt  HomeViewModel.kt  AboutDialog.kt ...
    tab/       TabScreen.kt  TabViewModel.kt  TabPdf.kt  TabContent.kt  (+ existing components)
    playlist/  PlaylistScreen.kt  PlaylistViewModel.kt  SharedPlaylistScreen.kt ...
    search/    SearchScreen.kt  SearchViewModel.kt  SongVersionScreen.kt  SearchBar.kt ...
    create/    CreateTab*.kt  CreateSong*.kt  VisualTabEditor.kt
    account/   tuner/
    common/    cards, rating stars, song list, swipe-to-dismiss, snackbar, playlist dialogs
    theme/
```

Merge files that only exist to hold one tiny type into the file that uses it (the `I*ViewState`
files go away entirely; `card/`, `ratingicon/`, `swipetodismiss/` collapse into `common/`).
Don't split large screen files just for size; split only where a piece has its own job.

### Navigation

Keep the current shape (each screen registers itself; `NavGraph.kt` is the only place screens are
wired together). Two changes:

- **Type-safe routes** (Navigation 2.10 supports them): `@Serializable data class TabRoute(val
  tabId: String)` replaces the `"tab/%s"` templates and `navArgument` blocks, and the VM reads it
  with `savedStateHandle.toRoute<TabRoute>()`. Deep links keep working via `navDeepLink<TabRoute>`.
- **Wire each screen once.** A `TabRoute(vm, ...)` composable connects the VM to the stateless
  `TabScreen`, and both the tab and playlist-entry destinations call it, instead of repeating 25
  callbacks.

### `TabViewModel`

Split by job, not by pattern:

- PDF drawing → `ui/tab/TabPdf.kt`, a function `writeTabPdf(tab, transposedContent, out)`.
- Autoscroll slider→delay curve → a small pure function (testable) next to the autoscroll button.
- Transposition of content → already pure-ish; move beside `TabContent` with a test.
- What's left (tab display, playlist next/previous, favorites, chord sheet, zoom/scroll restore,
  add-to-playlist) stays in the VM, exposed as one grouped `TabUiState`. Expect roughly half the
  current size.

### `HomeActivity`

Shrinks to: the storage-full check, `setContent`, the hardware key layout, and forwarding new
intents to the nav graph. Email sign-in link handling moves to `AccountRepository` (the activity
just passes the link). The startup jobs moved to `AppContainer.startBackgroundWork()` in step 1;
preference defaults disappear in step 2 (see `SettingsRepository`).

## Order of work

Each step is its own PR, keeps the app working, and passes CI. Screens move one at a time, so old
and new styles coexist for a while; that's fine.

1. **Container and app-scoped work.** Add `AppContainer` and `appScope`; move startup jobs out of
   `HomeActivity` so they run once per process instead of once per activity creation.
2. **Settings.** `Settings` data class + `SettingsRepository`; drop the startup preference insert.
   Small, and every later VM uses it.
3. **One tab model.** Merge `Tab`/`TabDataType`, introduce `PlaylistTab`, delete the `I*`
   types, move I/O out of entities. Verify the exported schema is unchanged. Largest mechanical
   change; do it before touching VMs so they're converted once.
4. **Repositories.** `TabRepository`, `PlaylistRepository`, `AccountRepository`, built on
   `TabsBackend`; callers move straight to them, and the account/sync singletons are gone. **Done**
   (the sync and share code are `PlaylistSyncer` / `PlaylistSharing` in `data/sync/`, owned by
   `PlaylistRepository`; Play Billing is `PlayBilling`, owned by `AccountRepository`). Plain DAO
   reads stay in the VMs until each screen moves in step 5.
5. **Screens, smallest first**, each in one PR: move to `ui/<feature>/`, `StateFlow` +
   `XxxUiState`, `viewModelScope`, type-safe route, delete its `I*ViewState`. Suggested order:
   SongVersion (sets the template), Playlist, SharedPlaylist, Search, Account, Create*, Home,
   Tuner, Tab. **Done** (every screen is in `ui/<feature>/`). `TestSongVersionScreen` shows how a
   `StateFlow` screen is opened in tests. The shared search bar keeps its query as Compose state
   (so the text field never lags) and its suggestions in a `StateFlow`. Edits that must outlive
   the screen go through `PlaylistRepository.edit`.
6. **Clean up.** Remove Hilt (plugin, KSP, dependencies), `LiveDataExtensions.kt`, the LiveData
   libraries, `lifecycle-extensions`, and the unused `navigation-fragment`/`navigation-ui`
   artifacts. Update the Architecture section of `CLAUDE.md`. **Done** (along with the unused
   view-era libraries: RecyclerView, ViewPager2, ConstraintLayout, legacy-support and fragment-ktx;
   Room still uses KSP).

## Testing as we go

- New pure functions (linked-list ordering, settings parsing, autoscroll curve, transposition,
  search paging) get JVM tests in `app/src/test`, like `PlaylistSyncTest`.
- The scenario tests (`testing/TestApp`: real ViewModels, in-memory Room, `FakeTabsBackend`) keep
  passing through every step, and are where ViewModel behaviour gets tested: fake the backend, not
  the repositories or the DAO. When a screen moves to `StateFlow`, give `TestApp` a `shown()` for
  `StateFlow` and update that screen's helper in `TestScreens.kt` in the same PR.
- Each screen PR gets a quick on-device check on a physical phone (per `CLAUDE.md`), especially
  Tab (autoscroll, page turner, zoom restore) and playlist reordering.

## Not doing

- Use-case / interactor classes, a `domain` module, or multi-module Gradle.
- Separate UI models mapped from entities: screens can show `Tab` directly.
- Splitting `DataAccess` into per-table DAOs.
- Rewriting working pure logic (`PlaylistSync`, tuner, chord, editor).
- Changing the database schema.
