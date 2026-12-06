# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Tabs Lite is a single-module Android app (`:app`, package `com.gbros.tabslite`) for viewing guitar tabs/chords. Kotlin + Jetpack Compose, Hilt, Room, Firebase Firestore, Sentry. JVM target 21, minSdk 24, compile/targetSdk 37. Dependency versions live in `gradle/libs.versions.toml`.

## Workflow

- Do all work on a `task/<short-description>` branch (e.g. `task/fix-autoscroll-speed`), never directly on `master`.
- When the work is done, push the branch and open a pull request against `master`. The maintainer reviews and merges; don't merge it yourself.
- Don't add `Co-Authored-By` trailers or any other attribution lines (e.g. "Generated with Claude Code") to commit messages, PR descriptions, or issues.

## Commands

```
./gradlew assembleDebug      # build debug APK
./gradlew installDebug       # build and install on a connected device/emulator
./gradlew check              # lint + JVM tests
./gradlew lint               # Android lint only; report in app/build/reports
./gradlew spotlessCheck      # Kotlin formatting check (spotlessApply to fix)

# What PR CI (.github/workflows/ci.yml) runs, as the required checks format/lint/test/build:
./gradlew spotlessCheck lintDebug testDebugUnitTest assembleDebug assembleRelease
```

JVM unit tests live in `app/src/test` (JUnit 4, `testImplementation(libs.junit)`); keep logic you want to test free of Android types, as `data/sync/PlaylistSync.kt` is. There's no `app/src/androidTest` yet. Run a single test with `./gradlew :app:testDebugUnitTest --tests "com.gbros.tabslite.data.sync.PlaylistSyncTest"`.

For on-device testing, screenshots, or anything performance-sensitive, use a connected physical phone (`adb devices`), not an emulator. The local emulator is too slow for this app (startup takes ~15s and network-heavy screens trigger ANRs), so results there are misleading. Only use an emulator when the user has explicitly given permission for it.

Releases are built in CI: pushing a `v<versionName>` tag runs `.github/workflows/release.yml`, which signs the AAB/APK, attaches them to a draft GitHub Release and uploads the AAB to the Play internal track (process and one-time setup in `RELEASING.md`). The `release` signing config reads `TABSLITE_KEYSTORE_FILE` / `TABSLITE_KEYSTORE_PASSWORD` / `TABSLITE_KEY_ALIAS` / `TABSLITE_KEY_PASSWORD` from the environment and falls back to the debug key when they're unset, so `assembleRelease` works anywhere. The Sentry Gradle plugin only uploads mappings and source context when `SENTRY_AUTH_TOKEN` is set or a local (gitignored) `sentry.properties` exists.

## Architecture

**Navigation.** `HomeActivity` hosts `TabsLiteNavGraph` (`RootNavHost.kt`), a single Compose `NavHost`. Each screen file in `view/<feature>/` defines its own route constant, a `NavGraphBuilder.xxxScreen(...)` extension that registers the destination, and `NavController.navigateToXxx(...)` extensions. Screens never reference each other; `RootNavHost.kt` is the only place destinations are wired together by passing navigation lambdas. Follow this pattern when adding a screen.

**ViewModels.** Every ViewModel in `viewmodel/` is a `@HiltViewModel` with `@AssistedInject` and a nested `@AssistedFactory`. Runtime values (IDs from nav args, `DataAccess`, `UriHandler`, navigation callbacks) are passed as assisted params via `hiltViewModel<VM, VM.Factory> { it.create(...) }` in the screen's composable. There are no Hilt `@Module`s; screens obtain the DB with `AppDatabase.getInstance(LocalContext.current).dataAccess()` and pass it in. ViewModels implement a view-state interface (e.g. `ITabViewState`, `IHomeViewState`) that the composable consumes, which keeps previews decoupled from real ViewModels. State is exposed mostly as `LiveData` (see `utilities/LiveDataExtensions.kt` for `combine`).

**Local data (Room).** `data/AppDatabase.kt` holds the singleton DB (`local-tabs-db`) with hand-written migrations up to the current version; any entity/schema change needs a version bump plus a new `Migration`. `data/DataAccess.kt` is the single DAO. Tabs are cached in the DB (`TabDataType`); playlists are stored as doubly linked lists (`playlist_entry.next_entry_id` / `prev_entry_id`), so reordering/inserting must maintain both links. Special playlist IDs: `Playlist.FAVORITES_PLAYLIST_ID = -1`, `Playlist.TOP_TABS_PLAYLIST_ID = -2` (created in `HomeActivity`). User settings are rows in the `Preference` table.

**Remote data.** `utilities/BackendConnection.kt` (a singleton `object`) is the only network layer and talks to two backends:
- **ultimate-guitar.com API**: search, search suggestions and top tabs, using a device ID + MD5-derived API key (`authenticatedStream`, `updateApiKey`).
- **Firebase Firestore** (`songs`, `tabs` collections): tab content, user-created songs/tabs, chord variations. Tab queries must filter `status in [approved, pending]` to satisfy security rules, and `whereIn` batches are capped (Firestore allows at most 30 disjunctions), which is why fetches are chunked by 15.

`data/servertypes/` holds the wire DTOs (`*RequestType`), which are converted to Room entities. `HomeActivity` runs a background flow that watches for playlist entries whose tab content hasn't been downloaded yet and fetches them in batches, so adding a tab to a playlist only needs to insert the entry.

**Tab rendering.** Tab content is parsed into `TabContentBlock`s and rendered by `view/tabview/`; transposition, chord lookup (`data/chord/`, chord diagrams via `chrynan.chords`) and autoscroll are handled by `TabViewModel`.

## Web UI (`web/`)

A static Vite + TypeScript + Preact app for Firebase Hosting (`firebase.json`, project `tabslite`) that reads Firestore directly from the browser with `firebase/firestore/lite`. It has no backend. Ultimate Guitar's authenticated endpoints (search, top tabs) can't be called from a browser (CORS), so web features must use Firestore or the UG suggestion endpoint. The roadmap is in `web/PLAN.md`. The public Firebase web config is in `web/.env` (override locally in the gitignored `web/.env.local`). From `web/`: `npm install`, `npm run dev`, `npm test`, `npm run build` (typecheck + build to `web/dist`). Keep pure logic (content parsing, transposition, playlist files) in `web/src/model/` with Vitest tests, and Firestore access in `web/src/data/`. `.github/workflows/web.yml` runs the tests and build on PRs that touch `web/` or `docs/`. The build also includes the `docs/` pages (built like GitHub Pages builds them, and copied in by `.github/scripts/add-docs-to-web.sh`) so they keep their URLs once tabslite.com moves to Hosting; add any new `docs/` page that must survive the move to that script's list. The workflow it deploys PRs to a Hosting preview channel and `master` to the live channel only once the `FIREBASE_SERVICE_ACCOUNT_TABSLITE` secret exists. Sentry (`web/src/sentry.ts`) is off unless the build has `VITE_SENTRY_DSN`, which CI takes from the `WEB_SENTRY_DSN` repository variable.

Web accounts (`web/src/account/`) use the same Firebase Auth users, `entitlements/{uid}` and `users/{uid}/playlists` as the app, and the backend (private repo `More-Than-Solitaire/tabslite-backend`) owns the Firestore rules and Cloud Functions. Logic ported from the app (`PlaylistSync`, `PianoChord`, page-turner keys) keeps the app's tests, ported to Vitest, so keep both sides in step when either changes. To test accounts locally without production, start the emulators in the backend repo (`npx firebase-tools emulators:start --project demo-tabslite --only firestore,auth,functions`, Java 21 on `PATH`) and run `npm run dev:emulators` here (`web/.env.emulators`).

Deep links to `https://tabslite.com` open in `HomeActivity`. The `docs/` folder is the GitHub Pages site (privacy policy etc.), and `fastlane/metadata` holds store listings. String translations are synced by Crowdin (`crowdin.yml`): only edit `res/values/*.xml`, not the `values-xx/` translation folders.
