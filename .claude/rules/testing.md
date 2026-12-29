---
paths:
  - "app/src/test*/**"
  - "shared/src/*Test/**"
  - "testing/**"
---

# Tests

Unit tests of shared code live in `shared/src/commonTest` (`kotlin.test`), which runs on the JVM with `testFullDebugUnitTest` (or `testFossDebugUnitTest`) and on the iOS simulator on macOS; tests that need the JVM (reading files, comparing with `java.*`) go in `shared/src/androidHostTest` (JUnit 4). Tests that need Android or Robolectric stay in `app/src/test` (JUnit 4): the scenario tests, the migration tests (`data/MigrationTest.kt`) and Android implementations. Scenario tests (`app/src/test/.../scenarios/`) run real ViewModels on an in-memory Room database under Robolectric, with the network replaced by `FakeTabsBackend` (`testing/`): use the `TestApp` rule (`app/src/test/.../testing/`), open screens with its `newHome()` / `newTabScreen()` / `newSearch()` helpers, and assert on what the screen shows (`state.shown()`), not on database rows or calls. The scenario tests run in both flavors (`TestApp(edition = …)` picks the edition the test is about, whichever flavor runs it); tests of one flavor's own code go in `app/src/testFull` or `app/src/testFoss`. There's no `app/src/androidTest` yet. To check a screen at tablet size, render its stateless composable with `createComposeRule()` from the state a `TestApp` screen produced, under `@Config(qualifiers = "w1280dp-h800dp-land")` (or `w800dp-h1280dp-port`), as `scenarios/TabletLayoutTest.kt` does. If the screen does work on a background thread (`withContext(Dispatchers.Default)`), use `createComposeRule` from `androidx.compose.ui.test.junit4.v2`: the older one carries on off the main thread, which fails at random. Run a single test with `./gradlew :shared:testAndroidHostTest --tests "com.gbros.tabslite.data.sync.PlaylistSyncTest"` (or `:app:testFullDebugUnitTest --tests ...` for one in `app/src/test`).
