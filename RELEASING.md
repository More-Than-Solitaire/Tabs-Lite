# CI and releases

Pull requests are checked by [`.github/workflows/ci.yml`](.github/workflows/ci.yml), and releases are built, signed and published by [`.github/workflows/release.yml`](.github/workflows/release.yml). Nothing needs to be built on a personal machine.

## Pull request checks

Every PR to `master` (and every push to `master`) runs four jobs in parallel:

| Check    | Gradle tasks                       | Artifact                     |
|----------|------------------------------------|------------------------------|
| `format` | `spotlessCheck`                    | –                            |
| `lint`   | `lintDebug`                        | lint HTML/XML report         |
| `test`   | `testDebugUnitTest`                | test report                  |
| `build`  | `assembleDebug assembleRelease`    | debug APK (sideloadable)     |

`assembleRelease` runs R8, so minification problems show up on the PR. On PRs it is debug-signed and skips the Sentry upload, because no secrets are available there.

Run the same checks locally with:

```
./gradlew spotlessCheck lintDebug testDebugUnitTest assembleDebug assembleRelease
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
   - builds a signed AAB and APK and uploads the mapping file and source context to Sentry
   - attaches the commits since the last release to the Sentry release (needs the GitHub integration in Sentry; a failure here doesn't stop the release)
   - creates a **draft** GitHub Release with the AAB, the APK and `mapping.txt` attached
   - uploads the AAB to the Play **internal** track
6. Check the draft GitHub Release and publish it. Promote the build from internal to production in the Play Console.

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

## Dependency updates
[`.github/dependabot.yml`](.github/dependabot.yml) opens weekly grouped PRs for GitHub Actions (which keeps the SHA-pinned actions current) and for Gradle dependencies in `gradle/libs.versions.toml`.
