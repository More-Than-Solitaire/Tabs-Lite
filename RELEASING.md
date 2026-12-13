# CI and releases

Pull requests are checked by [`.github/workflows/ci.yml`](.github/workflows/ci.yml), and releases are built, signed and published by [`.github/workflows/release.yml`](.github/workflows/release.yml). Nothing needs to be built on a personal machine.

The app has two editions, as Gradle product flavors with the same application ID: `full` (Google Play: Firebase, accounts, Tabs Lite Pro, Sentry) and `foss` (F-Droid and GitHub Releases: none of those, reading public data through `https://tabslite.com/api`).

## Pull request checks

Every PR to `master` (and every push to `master`) runs four jobs in parallel, each covering both editions. All four are required to merge.

| Check    | Gradle tasks                                                       |
|----------|--------------------------------------------------------------------|
| `format` | `spotlessCheck`                                                    |
| `lint`   | `lintFullDebug lintFossDebug`                                      |
| `test`   | `testFullDebugUnitTest testFossDebugUnitTest`                      |
| `build`  | `assembleDebug assembleRelease`, then `scripts/check-foss-deps.sh` |

`assembleRelease` runs R8, so minification problems show up on the PR (debug-signed, no Sentry upload). `scripts/check-foss-deps.sh` fails if the foss build depends on Firebase, Google Play services, Play Billing or Sentry. It runs the same kind of check as F-Droid's scanner, so a PR that would break the F-Droid build fails CI first.

Run the same checks locally with:

```
./gradlew spotlessCheck lintFullDebug lintFossDebug testFullDebugUnitTest testFossDebugUnitTest assembleDebug assembleRelease
scripts/check-foss-deps.sh
```

## Cutting a release

1. In a PR, bump `versionCode` and `versionName` in `app/build.gradle.kts` (`versionCode` is the version with the dots removed and a trailing zero: 5.0.0 is 5000). Add release notes at `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, used for the GitHub Release body and Play's "What's new" (500 characters at most). Merge the PR.
2. Tag the merge commit and push the tag. The tag must equal `v` + `versionName`, or the workflow fails.
   ```
   git checkout master && git pull
   git tag v5.0.0
   git push origin v5.0.0
   ```
3. The Release workflow starts by itself. It builds the full edition's signed AAB and APK and the foss edition's signed APK, uploads the full build's mapping file and source context to Sentry, attaches the commits since the last release to the Sentry release (a failure there doesn't stop the release), creates a **draft** GitHub Release with the files, and uploads the full AAB to the Play **internal** track.
4. Publish the draft GitHub Release, and promote the build from internal to production in the Play Console.
5. F-Droid picks up the new tag by itself (see [F-Droid](#f-droid)) and builds the foss flavor within a few days.

**Dry run:** Actions → Release → *Run workflow* with `dry_run` checked builds and signs the app and uploads the files as a workflow artifact only: no GitHub Release, no Play upload, no Sentry upload.

**Local signed builds (optional):** the `release` signing config reads `TABSLITE_KEYSTORE_FILE`, `TABSLITE_KEYSTORE_PASSWORD`, `TABSLITE_KEY_ALIAS` and `TABSLITE_KEY_PASSWORD`, and falls back to the debug key when they're unset. Sentry uploads run only when `SENTRY_AUTH_TOKEN` is set or a local `sentry.properties` exists.

## One-time GitHub setup (repo admin)

Already done for this repository; this is what to recreate on a new one.

**`release` environment** (Settings → Environments). There is no required reviewer, because only an admin can push a release tag. Instead, set *Deployment branches and tags* to *Selected branches and tags*, with the tag rule `v*` and the branch rule `master` (which allows dry runs). Add these environment secrets, not repository secrets, so no PR workflow can read them:

| Secret                      | How to get it |
|-----------------------------|---------------|
| `KEYSTORE_BASE64`           | `[Convert]::ToBase64String([IO.File]::ReadAllBytes("path\to\keystore.jks"))` in PowerShell, or `base64 -w0 keystore.jks` |
| `KEYSTORE_PASSWORD`         | keystore password |
| `KEY_ALIAS`                 | key alias |
| `KEY_PASSWORD`              | key password |
| `SENTRY_AUTH_TOKEN`         | Sentry → Settings → Auth Tokens (org token with `project:releases`, `project:write` and `org:read`) |
| `PLAY_SERVICE_ACCOUNT_JSON` | the full JSON key of the Play service account (below) |

**Rulesets** (Settings → Rules → Rulesets), both with Repository admin on the bypass list:
- `master` (default branch): require a pull request (0 approvals, since a solo maintainer can't approve their own PR), require the `format`, `lint`, `test` and `build` checks, and block force pushes and deletion.
- `release tags` (tags matching `v*`): restrict creation, updates and deletion, so only admins can push the tags that trigger a release.

**Actions settings** (Settings → Actions → General): workflow permissions *Read repository contents and packages* (the release workflow asks for `contents: write` itself), and require approval for fork pull request workflows from first-time contributors.

**Google Play service account:**
1. In Google Cloud, create a service account and a JSON key for it.
2. In Play Console → Users and permissions → *Invite new users*, add its email, and grant **Release apps to testing tracks** and *View app information* for Tabs Lite.
3. Store the JSON key as `PLAY_SERVICE_ACCOUNT_JSON` in the `release` environment.
4. Check that Tabs Lite uses **Play App Signing** (Play Console → Test and release → App integrity). Then the keystore in CI is only the *upload* key, which Play support can reset if it leaks.

## F-Droid

F-Droid builds the `foss` flavor from source and signs it with its own key, so its APK can't update the Play or GitHub Releases installs (or the other way round) even though they share the application ID `com.gbros.tabslite`.

**Signing.** F-Droid builds without the `TABSLITE_*` variables, so the foss release build is left unsigned (`app-foss-release-unsigned.apk`) for F-Droid to sign, rather than falling back to the debug key as the full build does. The release workflow sets the variables, so `tabslite-foss-<version>.apk` on GitHub Releases is signed with the upload key.

**Store listing.** fdroidserver reads the listing from `fastlane/metadata/android/<locale>/` (the same files as the Play listing), then from `src/<flavor>/fastlane/metadata/android/<locale>/` for the build's flavors, which replaces any file of the same name. So `src/foss/fastlane/metadata/android/en-US/full_description.txt`, at the repository root, is the F-Droid description, without Pro, accounts or sync. It has to be at the root: fdroidserver only reads `src/<flavor>/fastlane` directly under the checkout, not `app/src/foss/fastlane`. See [All About Descriptions, Graphics, and Screenshots](https://f-droid.org/docs/All_About_Descriptions_Graphics_and_Screenshots/) and `insert_localized_app_metadata` in [`fdroidserver/update.py`](https://gitlab.com/fdroid/fdroidserver/-/blob/master/fdroidserver/update.py).

**Adding the app** is a merge request on [fdroiddata](https://gitlab.com/fdroid/fdroiddata) with `metadata/com.gbros.tabslite.yml` (the maintainer's step). A starting point, to check with `fdroid lint` and `fdroid build` there:

```yaml
Categories:
  - Multimedia
License: Apache-2.0
WebSite: https://tabslite.com
SourceCode: https://github.com/More-Than-Solitaire/Tabs-Lite
IssueTracker: https://github.com/More-Than-Solitaire/Tabs-Lite/issues
Changelog: https://github.com/More-Than-Solitaire/Tabs-Lite/releases

AntiFeatures:
  NonFreeNet:
    en-US: Searches ultimate-guitar.com, and reads tabs, chord shapes and shared playlists from the tabslite.com API, whose server code isn't public.

RepoType: git
Repo: https://github.com/More-Than-Solitaire/Tabs-Lite.git

Builds:
  - versionName: 5.0.0
    versionCode: 5000
    commit: v5.0.0
    subdir: app
    gradle:
      - foss

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9.]+$
CurrentVersion: 5.0.0
CurrentVersionCode: 5000
```

Use the first release that has the `foss` flavor for the build entry (5.0.0 above). With `UpdateCheckMode: Tags`, F-Droid adds a build for each new `v*` tag by reading `versionName` and `versionCode` from `app/build.gradle.kts`, so later releases need nothing else.

## Dependency updates

[`.github/dependabot.yml`](.github/dependabot.yml) opens weekly grouped PRs for GitHub Actions (which keeps the SHA-pinned actions current) and for Gradle dependencies in `gradle/libs.versions.toml`. The Sentry SDK and the Sentry Gradle plugin have a group of their own, so they're updated together.
