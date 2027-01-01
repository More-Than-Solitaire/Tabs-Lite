# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Tabs Lite is an app for viewing guitar tabs/chords (package `com.gbros.tabslite`): an Android app in Kotlin + Jetpack Compose, Room, Firebase Firestore, Sentry, and a SwiftUI iOS app and Apple TV app in `ios/` on the same Kotlin code. JVM target 25, minSdk 24, compile/targetSdk 37. Dependency versions live in `gradle/libs.versions.toml`.

Details for each area are in files that load when you read a file they cover: `.claude/rules/*.md` (matched by the `paths` at their top) and the `CLAUDE.md` in `web/`, `roku/` and `ios/`. If you're planning or adding something in an area before reading any of its files, read its rules first: `editions`, `ui` (navigation, ViewModels, tab rendering), `data` (Room, settings, repositories, backends), `cast`, `accounts` (sponsored Pro, admins, passkeys, review notifications), `diagnostics` (Sentry, metrics), `testing`, `chord-following`. Put new guidance in the file for its area, and here only if it applies to most tasks.

It has four Gradle modules, all with the same package names:
- `:shared` (`shared/`, Kotlin Multiplatform: Android, `iosArm64`, `tvosArm64` and their simulators): everything the apps use. The data models, Room database and repositories, the tabslite.com API client, the audio analysis, the ViewModels and the `AppContainer` core are in `commonMain`. `androidMain` and `appleMain` (iOS and tvOS; `iosMain` and `tvosMain` for what only one needs) hold the few platform pieces (`expect`/`actual`: logging, the Ktor engine, network errors, how the database is opened).
- `:app` (`app/`): the Android shell. Compose UI, `HomeActivity` and navigation, resources, and the Android implementations of the platform interfaces `:shared` declares (Firebase, Credential Manager, Play Billing, files, PDF, microphone, Sentry), mostly in `platform/`.
- `:testing` (`testing/`, multiplatform): fakes of the backends and platform services, for tests in `:shared` and `:app`, and the iOS app's `-fakes`.
- `:apple` (`apple/`): builds the `Shared` framework the iOS and Apple TV apps use from `:shared`, and in debug builds `:testing`'s `SampleApp`. No code goes here.

The app has three editions (`Edition` in `:shared`), each build being one of them with no fallback between them:
- **full**: the Google Play (and App Store) build, with Firebase (Firestore, accounts, functions), Google sign-in, Tabs Lite Pro through Play Billing, and Sentry.
- **foss**: the free software build for F-Droid and GitHub Releases, with none of those and no accounts or Pro features. It reads public data through `https://tabslite.com/api/v1` (see `.claude/rules/data.md`), creating and editing tabs links to tabslite.com, and feedback is an email. Screens hide (not lock) what it can't do, from flags in the UiStates.
- **free** (iOS only): the full edition without Tabs Lite Pro, for an Apple developer account that only publishes free apps. It has accounts, Sentry and everything a free account can do; Pro features are hidden, and an account's Pro does nothing there, since App Review only allows Pro bought elsewhere if the app sells it too.

On Android the editions are the product flavors `full`, `foss` and `amazon` (the full edition for Fire TV, without Google Play). `app/src/main` is shared by all of them and must not import Firebase, Play services, Credential Manager, Play Billing or Sentry; that code goes in `app/src/firebase` (`full` and `amazon`) or `app/src/full`. On iOS and Apple TV the editions are full and free.

New code goes in `:shared` (`commonMain`) unless it needs Android or Compose: models, data, repositories and ViewModels all do. Code in `commonMain` can only use Kotlin, kotlinx and other multiplatform libraries (no `java.*` or `android.*`); put a platform's part behind an interface the platform implements, or an `expect`/`actual` for something small.

## Workflow

- Do all work on a `task/<short-description>` branch (e.g. `task/fix-autoscroll-speed`), never directly on `master`.
- When the work is done and the PR CI checks pass locally, commit, push the branch and open a pull request against `master` yourself, without asking first. Do the screenshots step below as part of opening the PR. The maintainer reviews and merges; never merge it yourself, and never push to `master`.
- Merge the latest `master` into the branch right before the final build and verification (the local CI checks and on-device testing), and again before pushing if `master` moved, so the PR is checked against what it will merge into and doesn't open (or land) with conflicts. Other sessions merge PRs in parallel, so `master` often moves while a task is in progress. Do the same when updating an open PR: merge `master`, resolve conflicts, then re-run the checks. If merging `master` is the only change since the checks last passed (it merged cleanly, with no conflicts to resolve), there is no need to run them again.
- Any PR with a user-visible change (app or web UI, text, website pages) includes screenshots in its description. Show before and after when something changed, and both orientations if the layout differs. Tablets are supported too, but add tablet screenshots only when the change looks different on a tablet (a tablet layout, or a screen whose width matters). Take app screenshots on the physical phone (`adb exec-out screencap -p > shot.png`), and check that no personal data (emails, account names) is visible. `gh` can't attach images, so push them to the `pr-screenshots` branch under a folder named after the PR branch, then embed them with `https://raw.githubusercontent.com/More-Than-Solitaire/Tabs-Lite/pr-screenshots/<folder>/<file>.png`.
- GitHub issues get the **In review** issue status once the fix is on `master`, and are closed (status **Done**) only once it's released to Google Play. So an open issue in **In review** is fixed but not yet released; don't close it when the fix merges. In PR descriptions and commit messages, link the issue with "For #123", never a GitHub closing keyword ("Fixes", "Closes", "Resolves" #123), which closes the issue when the PR merges. Once the PR is merged, set its issue's status to In review and leave the issue open; if it was closed anyway, reopen it. Issue statuses are a GitHub preview with no `gh issue` flag yet, so set it through GraphQL with the In review status ID (`IS_kgAI`; list them with `planningStatuses` on the repository): `gh api graphql -f query='mutation($i:ID!){setIssueStatus(input:{issueId:$i,statusId:"IS_kgAI"}){issue{number}}}' -f i=$(gh issue view 123 --json id -q .id)`. There's no `done` label any more.
- Don't add `Co-Authored-By` trailers or any other attribution lines (e.g. "Generated with Claude Code") to commit messages, PR descriptions, or issues.

## Comments

Every class, function, field (including data class properties) and constant has a doc comment (`/** … */`, `///` in Swift) of about one line that says what it is or does, from the caller's side: what a function returns or changes, not how. Prefer what the declaration itself can't show (what null, an empty result or an exception means; units; ranges) over repeating its name. Overrides of a documented declaration and test functions are exempt, and fields declared on the same line as their class are covered by the class's doc.

Comments inside code say why it is the way it is and what breaks if someone changes it (e.g. "Firestore allows at most 30 disjunctions, so fetch in chunks of 15"), never what the code does or how; the code shows that. Leave one out when there's no why to give.

Keep any comment to one or two lines. A declaration's description and its why can share those lines.

## Commands

```
./gradlew assembleDebug      # build the debug APKs of every flavor (assembleFullDebug / assembleFossDebug / assembleAmazonDebug for one)
./gradlew :shared:testAndroidHostTest  # the shared module's tests on the JVM (also run by testFullDebugUnitTest / testFossDebugUnitTest)
./gradlew installFullDebug   # build and install the full edition on a connected device (installFossDebug for foss)
./gradlew check              # lint + JVM tests
./gradlew lintFullDebug      # Android lint only (lintFossDebug for foss); report in app/build/reports
./gradlew spotlessCheck      # Kotlin formatting check (spotlessApply to fix)
scripts/check-foss-deps.sh   # fails if the foss build depends on Firebase, Play services, Play Billing or Sentry

# What PR CI (.github/workflows/ci.yml) runs, as the required checks format/lint/test/build
# (the build job also runs scripts/check-foss-deps.sh):
./gradlew spotlessCheck lintFullDebug lintFossDebug lintAmazonDebug testFullDebugUnitTest testFossDebugUnitTest assembleDebug assembleRelease
```

For on-device testing, screenshots, or anything performance-sensitive, use a connected physical phone (`adb devices`), not an emulator. The local emulator is too slow for this app (startup takes ~15s and network-heavy screens trigger ANRs), so results there are misleading. Only use an emulator when the user has explicitly given permission for it.

Releases are built in CI from a `v<versionName>` tag; the process and signing are in `RELEASING.md`. `assembleRelease` works anywhere: without the signing variables, full falls back to the debug key and foss is unsigned.

## Rules that apply everywhere

- Screens' ViewModels go through the repositories, never `TabsBackend` or `DataAccess`. Only `RootNavHost.kt` wires screens together.
- A Room schema change needs a version bump, a `Migration` and the exported schema in `shared/schemas`.
- Every Firestore query needs a `limit`, in the app, the web or a one-off check, since every document returned is a billed read.
- Report unexpected failures with `ErrorReports` (`reportError` on the web) and log with `AppLog`. Never put emails or account IDs in log messages, exception messages, tags or metrics.
- Update the privacy policy (`web/src/content/privacy.md`) when what's sent no longer fits what it says (a new kind of data, use, recipient or retention). It's short on purpose, so don't list individual fields or features. Update `METRICS.md` when adding a metric.
- Logic ported between `:shared`, `web/` and `roku/` keeps the same tests on each side: change them together.
- Only edit `res/values/*.xml`, not the `values-xx/` translation folders, which Crowdin syncs.
- The backend (Firestore rules and Cloud Functions) is the private repo `More-Than-Solitaire/tabslite-backend`.

## Website and docs

Deep links to `https://tabslite.com` open in `HomeActivity`. tabslite.com (with www redirecting to it) is served by Firebase Hosting from `web/`, including the privacy policy, account deletion and acknowledgements pages and `.well-known/assetlinks.json`. The `docs/` folder is the old GitHub Pages site (no longer on the domain; its images are still used by the README, and its privacy policy and account deletion pages only link to the ones in `web/`), and `fastlane/metadata` holds store listings (F-Droid replaces the description with the foss one in `src/foss/fastlane/metadata`, so change both; see `RELEASING.md`).
