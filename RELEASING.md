# CI and releases

Pull requests are checked by [`.github/workflows/ci.yml`](.github/workflows/ci.yml), and releases are built, signed and published by [`.github/workflows/release.yml`](.github/workflows/release.yml). Nothing needs to be built on a personal machine.

## Pull request checks

The app has two editions, as Gradle product flavors with the same application ID: `full` (Google Play: Firebase, accounts, Tabs Lite Pro, Sentry) and `foss` (F-Droid and GitHub Releases: none of those, reading public data through `https://tabslite.com/api`). Every PR to `master` (and every push to `master`) runs four jobs in parallel, each covering both:

| Check    | Gradle tasks                                        | Artifact                       |
|----------|-----------------------------------------------------|--------------------------------|
| `format` | `spotlessCheck`                                     | –                              |
| `lint`   | `lintFullDebug lintFossDebug`                       | lint HTML/XML reports          |
| `test`   | `testFullDebugUnitTest testFossDebugUnitTest`       | test report                    |
| `build`  | `assembleDebug assembleRelease`, then `scripts/check-foss-deps.sh` | debug APKs (sideloadable) |

`assembleRelease` runs R8, so minification problems show up on the PR. On PRs it is debug-signed and skips the Sentry upload, because no secrets are available there. `scripts/check-foss-deps.sh` fails if the foss release build depends on Firebase, Google Play services, Play Billing or Sentry.

Run the same checks locally with:

```
./gradlew spotlessCheck lintFullDebug lintFossDebug testFullDebugUnitTest testFossDebugUnitTest assembleDebug assembleRelease
scripts/check-foss-deps.sh
```

## Cutting a release

1. In a PR, bump `versionCode` and `versionName` in `app/build.gradle.kts`. Optionally add release notes at `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, which are used for the GitHub Release body and Play's "What's new" (Play limits these to 500 characters).
2. Merge the PR.
3. Tag the merge commit and push the tag. The tag must equal `v` + `versionName`, or the workflow fails:
   ```
   git checkout master && git pull
   git tag v4.2.0
   git push origin v4.2.0
   ```
4. Approve the pending deployment on the workflow run (Actions → Release → *Review deployments*).
5. The workflow:
   - builds the full edition's signed AAB and APK, uploading its mapping file and source context to Sentry, and the foss edition's signed APK (no Sentry)
   - checks the foss build has no non-free libraries (`scripts/check-foss-deps.sh`)
   - attaches the commits since the last release to the Sentry release (needs the GitHub integration in Sentry; a failure here doesn't stop the release)
   - creates a **draft** GitHub Release with `tabslite-<version>.aab`, `tabslite-<version>.apk` (full), `tabslite-foss-<version>.apk` and the full build's `mapping.txt` attached
   - uploads the full AAB to the Play **internal** track
6. Check the draft GitHub Release and publish it. Promote the build from internal to production in the Play Console.
7. F-Droid picks up the new tag by itself (see [F-Droid](#f-droid)) and builds the foss flavor within a few days.

**Dry run:** Actions → Release → *Run workflow* with `dry_run` checked. This builds and signs the app and uploads the files as a workflow artifact only, with no GitHub Release, no Play upload and no Sentry upload.

### Local signed builds (optional)

The release signing config reads environment variables. If they aren't set, release builds are signed with the debug key.

| Variable                     | Value                     |
|------------------------------|---------------------------|
| `TABSLITE_KEYSTORE_FILE`     | path to the `.jks`        |
| `TABSLITE_KEYSTORE_PASSWORD` | keystore password         |
| `TABSLITE_KEY_ALIAS`         | key alias                 |
| `TABSLITE_KEY_PASSWORD`      | key password              |

Sentry uploads run only when `SENTRY_AUTH_TOKEN` is set or a local `sentry.properties` exists.

## One-time GitHub setup (repo admin)

### 1. `release` environment
Settings → Environments → **New environment** → `release`:
- **Required reviewers:** yourself. Leave "Prevent self-review" off, because you are the only maintainer.
- **Deployment branches and tags:** *Selected branches and tags*, then add the tag rule `v*` and the branch rule `master` (the branch rule allows dry runs).
- **Environment secrets:**

  | Secret                      | How to get it |
  |-----------------------------|---------------|
  | `KEYSTORE_BASE64`           | `[Convert]::ToBase64String([IO.File]::ReadAllBytes("path\to\keystore.jks"))` in PowerShell, or `base64 -w0 keystore.jks` |
  | `KEYSTORE_PASSWORD`         | keystore password |
  | `KEY_ALIAS`                 | key alias |
  | `KEY_PASSWORD`              | key password |
  | `SENTRY_AUTH_TOKEN`         | Sentry → Settings → Auth Tokens (org token with `project:releases` / `org:read`) |
  | `PLAY_SERVICE_ACCOUNT_JSON` | the full JSON key of the Play service account (see below) |

Keep these as *environment* secrets, not repository secrets. Then no PR workflow, including PRs from forks, can read them, and every use needs your approval.

### 2. Rulesets
Settings → Rules → Rulesets:
- **`master` branch ruleset** (target: default branch):
  - Require a pull request before merging, with 0 required approvals (a solo maintainer can't approve their own PR).
  - Require status checks to pass: `format`, `lint`, `test`, `build`.
  - Block force pushes, and restrict deletions.
  - Bypass list: Repository admin (for emergencies only).
- **Release tag ruleset** (target: tags, pattern `v*`):
  - Restrict creations, updates and deletions.
  - Bypass list: Repository admin. Only admins can then push the tags that trigger a release.

### 3. Actions settings
Settings → Actions → General:
- **Workflow permissions:** *Read repository contents and packages permissions* (the release workflow asks for `contents: write` itself).
- **Fork pull request workflows:** require approval for first-time contributors (or for all outside collaborators).

### 4. Google Play service account
1. In Google Cloud (any project), create a service account and a JSON key for it.
2. In Play Console → Users and permissions → *Invite new users*, add the service account's email. Under app permissions for Tabs Lite, grant **Release apps to testing tracks** (plus *View app information*).
3. Store the JSON key as `PLAY_SERVICE_ACCOUNT_JSON` in the `release` environment.
4. Confirm that Tabs Lite uses **Play App Signing** (Play Console → Test and release → App integrity). If it does, the keystore in CI is only the *upload* key, and it can be reset through Play support if it ever leaks.

## F-Droid

F-Droid builds the `foss` flavor from source and signs it with its own key, so its APK can't update the Play or GitHub Releases installs (or the other way round) even though they share the application ID `com.gbros.tabslite`.

**Signing.** F-Droid builds without the `TABSLITE_*` keystore variables, and then the foss release build is left unsigned (`app-foss-release-unsigned.apk`) for F-Droid to sign, rather than falling back to the debug key as the full release build does. The release workflow sets the variables, so the `tabslite-foss-<version>.apk` on GitHub Releases is signed with the upload key.

**Store listing.** fdroidserver reads the listing from the repository's `fastlane/metadata/android/<locale>/` (`title.txt`, `short_description.txt`, `changelogs/<versionCode>.txt`, the images; the same files as the Play listing), and then from `src/<flavor>/fastlane/metadata/android/<locale>/` for the flavors in the build's `gradle` list, which replaces any file of the same name. So `src/foss/fastlane/metadata/android/en-US/full_description.txt`, at the repository root, is the F-Droid description, without Pro, accounts or sync. It has to be at the root: fdroidserver only takes `src/<flavor>/fastlane` directly under the checkout (`app/src/foss/fastlane` isn't read; besides the root, only `<subdir>/fastlane` is). See "Where to put the metadata" in [All About Descriptions, Graphics, and Screenshots](https://f-droid.org/docs/All_About_Descriptions_Graphics_and_Screenshots/) and `insert_localized_app_metadata` in [`fdroidserver/update.py`](https://gitlab.com/fdroid/fdroidserver/-/blob/master/fdroidserver/update.py) (the `found_in_flavor` test, and `sorted(sourcedirs)` for the order).

To add the app, open a merge request on [fdroiddata](https://gitlab.com/fdroid/fdroiddata) that adds `metadata/com.gbros.tabslite.yml` (the maintainer's step). A starting point, to check with `fdroid lint` and `fdroid build` there:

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
  - versionName: 4.2.0
    versionCode: 4200
    commit: v4.2.0
    subdir: app
    gradle:
      - foss

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9.]+$
CurrentVersion: 4.2.0
CurrentVersionCode: 4200
```

Use the first release that has the `foss` flavor for the build entry (4.2.0 above is a placeholder). With `UpdateCheckMode: Tags`, F-Droid adds a build for each new `v*` tag by reading `versionName`/`versionCode` from `app/build.gradle.kts`, so releases need nothing else. `scripts/check-foss-deps.sh` runs the same kind of check as F-Droid's scanner for the libraries it rejects, so a PR that would break the F-Droid build fails CI first.

## Dependency updates
[`.github/dependabot.yml`](.github/dependabot.yml) opens weekly grouped PRs for GitHub Actions (which keeps the SHA-pinned actions current) and for Gradle dependencies in `gradle/libs.versions.toml`. The Sentry SDK and the Sentry Gradle plugin have a group of their own, so they're updated together.
