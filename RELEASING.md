# CI and releases

Pull requests are checked by [`.github/workflows/ci.yml`](.github/workflows/ci.yml), and releases are built, signed and published by [`.github/workflows/release.yml`](.github/workflows/release.yml). Nothing needs to be built on a personal machine.

The app has two editions, as Gradle product flavors with the same application ID: `full` (Google Play: Firebase, accounts, Tabs Lite Pro, Sentry) and `foss` (F-Droid and GitHub Releases: none of those, reading public data through `https://tabslite.com/api`). A third flavor, `amazon`, is the full edition for Fire TV (Amazon Appstore), without what needs Google Play.

## Pull request checks

Every PR to `master` (and every push to `master`) runs four jobs in parallel, each covering both editions (`amazon` is linted and built, and its tests are the full edition's). All four are required to merge.

| Check    | Gradle tasks                                                       |
|----------|--------------------------------------------------------------------|
| `format` | `spotlessCheck`                                                    |
| `lint`   | `lintFullDebug lintFossDebug lintAmazonDebug`                      |
| `test`   | `testFullDebugUnitTest testFossDebugUnitTest`                      |
| `build`  | `assembleDebug assembleRelease`, then `scripts/check-foss-deps.sh` |

`assembleRelease` runs R8, so minification problems show up on the PR (debug-signed, no Sentry upload). `scripts/check-foss-deps.sh` fails if the foss build depends on Firebase, Google Play services, Play Billing or Sentry. It runs the same kind of check as F-Droid's scanner, so a PR that would break the F-Droid build fails CI first.

Run the same checks locally with:

```
./gradlew spotlessCheck lintFullDebug lintFossDebug lintAmazonDebug testFullDebugUnitTest testFossDebugUnitTest assembleDebug assembleRelease
scripts/check-foss-deps.sh
```

## Cutting a release

1. In a PR, bump `versionCode` and `versionName` in `app/build.gradle.kts` (`versionCode` is the version with the dots removed and a trailing zero: 5.0.0 is 5000; after 5.0.9 (5090), 5.0.10 is 5091 and so on, since 5100 is 5.1.0). Add release notes at `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, used for the GitHub Release body and Play's "What's new" (500 characters at most). If they mention anything the foss edition doesn't have (accounts, the tab editor, Pro, casting), also add F-Droid's own at `src/foss/fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, in the same PR: F-Droid reads them from the tag. This PR changes no code, so it doesn't need the CI checks run locally first; open it and let PR CI check it. Merge the PR.
2. Tag the merge commit and push the tag. The tag must equal `v` + `versionName`, or the workflow fails.
   ```
   git checkout master && git pull
   git tag v5.0.0
   git push origin v5.0.0
   ```
3. The Release workflow starts by itself. It builds the full edition's signed AAB and APK, the foss edition's signed APK and the Fire TV APK, uploads the full and Fire TV builds' mapping files and source context to Sentry, attaches the commits since the last release to the Sentry release (a failure there doesn't stop the release), publishes a GitHub Release with the files as a **pre-release**, and uploads the full AAB to the Play **internal** track.
4. Promote the build from internal to production in the Play Console, then edit the GitHub Release and untick *Set as a pre-release* (ticking *Set as the latest release*).
5. Upload `tabslite-amazon-<version>.apk` from the GitHub Release to the Amazon Appstore, as an update to the app there (see [Fire TV](#fire-tv-amazon-appstore)).
6. F-Droid picks up the new tag by itself (see [F-Droid](#f-droid)) and builds the foss flavor within a few days.

**Dry run:** Actions → Release → *Run workflow* with `dry_run` checked builds and signs the app and uploads the files as a workflow artifact only: no GitHub Release, no Play upload, no Sentry upload.

**Local signed builds (optional):** the `release` signing config reads `TABSLITE_KEYSTORE_FILE`, `TABSLITE_KEYSTORE_PASSWORD`, `TABSLITE_KEY_ALIAS` and `TABSLITE_KEY_PASSWORD`, and falls back to the debug key when they're unset. Sentry uploads run only when `SENTRY_AUTH_TOKEN` is set or a local `sentry.properties` exists.

## Android TV and Google Cast

The same AAB runs on Android TV, so a release to Google Play reaches TVs once the TV form factor is turned on. Once, before the first release with TV support:

1. **Try it on a TV**, with an Android TV that has Google Cast built in and a phone on the same Wi-Fi, using release builds, since R8 only runs there. Already checked on a real TV with debug and release builds: discovery, launching from the screensaver, opening and switching tabs, every control both ways, stopping from either end, the phone's Wi-Fi going off, and the phone app being killed. Still to check:
   - casting to a TV without the app, once `startcast.html` is deployed and the console points to it (step 2; it should offer to install it)
   - waking a TV that's off
   - moving to the playlist's next song from the phone
   - a private tab sent to a TV that isn't signed in
   - a physical remote: the D-pad through every screen, typing a search, scrolling and autoscroll
   - an Android 17 phone, and an iPhone as the remote
2. **Publish the Cast application** in the [Google Cast console](https://cast.google.com/publish): `57B97574`. Its receiver application URL must be `https://tabslite.com/startcast` (it was `/cast`, which is now the page for TV browsers): the page a TV without the app shows. A TV with the app runs it under another ID (`624D42D1`), which the Cast backend makes from the Android TV settings of `57B97574`; it may show up in the console as a second application, which can be deleted (checked on 2026-12-17: casting still worked after deleting it and restarting the TV). Until then only TVs registered there as test devices can be cast to, and everyone else's Cast button finds nothing.
3. **Turn on Android TV in the Play Console** (Test and release → Advanced settings → Form factors), and add the TV banner (`fastlane/metadata/android/en-US/images/tvBanner.png`, 1280 × 720) and the screenshots in `fastlane/metadata/android/en-US/images/tvScreenshots` to the store listing. Google reviews the app against its TV quality guidelines.
4. **Delete expired TV sign-in codes** automatically, as the privacy policy says happens, with a TTL policy on `tvSignIns` (the command is in the backend repository's README).

F-Droid builds the foss edition, which runs on Android TV but has no Google Cast.

## Fire TV (Amazon Appstore)

The `amazon` flavor is the TV app for Fire TV, which has no Google Play or Google Cast. The phone finds it with DIAL (`DialTvs` in `:shared`), which Fire OS answers for the app from `app/src/amazon/res/xml/whisperplay.xml`, and launches it. The app then takes a plain connection from the phone on port 8791 (`SocketLineServer`), as the Roku app does. Fire TVs on Vega OS don't run Android apps; they can use tabslite.com/cast in their browser.

Once, before the first release:

1. **Check DIAL on a real Fire TV.** Amazon says the `dialid` (`TabsLite`) must be registered in the DIAL registry, whose sign-up has been down since December 2026 ([Netflix/dial-reference#62](https://github.com/Netflix/dial-reference/issues/62)), and doesn't say what happens to one that isn't. **Not tested yet.** With ADB debugging on (Settings → My Fire TV → Developer options), from a computer on the same Wi-Fi:
   ```
   adb install app/build/outputs/apk/amazon/debug/app-amazon-debug.apk
   ```
   A phone with the full build should then list the Fire TV in its Cast picker, and picking it should open the app and the tab. If the TV isn't listed, `GET <Application-URL>/TabsLite` most likely answers 404, and the name has to be registered once the registry is back. To check the app's end without a phone, open the app on the TV and run `node scripts/fake-phone.mjs <the TV's IP address> 8791`.
2. **Create an [Amazon Developer](https://developer.amazon.com/apps-and-games) account**, choose **Add a New App** and Android, and fill in the first four steps with what's in `app/src/amazon/store/`: `listing.md` has every text and answer, and the images are beside it.
3. **Upload the APK** in Release Details, `tabslite-amazon-<version>.apk` from the GitHub Release. It must be newer than 5.0.9 (see the payment rule below). For devices, leave only Fire TV: the manifest requires `android.software.leanback`, which should leave tablets out.
4. **Allow Amazon's signature before submitting.** The Appstore signs the app again with its own certificate, whose SHA-1 is at the top of the App files section, under Appstore Certificate Hashes. If the Firebase API key is restricted to Android apps (Google Cloud console → APIs & Services → Credentials), add `com.gbros.tabslite` with that SHA-1, or every Firebase call from the Appstore's build is refused, for Amazon's testers too.
5. **Submit for review.**

**Amazon's payment rule.** Its [monetization policy](https://developer.amazon.com/docs/policy-center/monetization) and developer agreement say an app may not direct customers to other ways of paying for digital content than Amazon's In-App Purchasing. So the Fire TV app only says that Pro can't be bought in it (`ProPurchases.sellsPro`), and neither it nor the listing may say where Pro is sold. Selling it on Fire TV would need Amazon's In-App Purchasing.

Amazon's [App Submission API](https://developer.amazon.com/docs/app-submission-api/overview.html) can upload updates from the release workflow once the app is published. It isn't set up.

A build installed with adb can't be updated from the Appstore, since they're signed differently; uninstall it first.

## Roku

The Roku app is in `roku/` (BrightScript and SceneGraph) and shares no code with the others. Its version is in `roku/src/manifest`, apart from the Android version, and **must go up for every upload**. The release workflow attaches it to the GitHub Release as `tabslite-roku-<Android version>.zip`; `npm run package` in `roku/` makes the same zip in `roku/dist`.

**It has only run in a simulator** (`npm test`, and the Roku workflow), never on a Roku.

Try it on a Roku first:

1. On the Roku's home screen, press Home 3 times, Up twice, then Right, Left, Right, Left, Right. Turn on the installer and choose a password.
2. Open the address it shows in a browser, sign in as `rokudev`, and upload the zip.
3. Check what the simulator can't: how fast it starts (Roku allows 15 seconds) and scrolls, voice in the keyboards, dialogs and where the highlight goes when they close, pressing buttons quickly (in the simulator, presses can get lost while a screen is closing), a long tab on an older Roku, and the Roku screensaver during a long autoscroll (Roku doesn't let apps turn it off).
4. Check **casting** with a phone on the same Wi-Fi that has Pro and the full build: the Roku should be in the Cast picker, and picking it should open the app and the tab. Roku documents DIAL and `dial_title`, but none of this has been tried: whether a sideloaded app is found, what a launch does to an app that's open, and whether the Wi-Fi lets the phone reach port 8791. Opening the app by hand first leaves DIAL out of the last part.
5. Check the **tuner** with a remote that has a microphone: that it hears a string held close, how fast it answers (finding a pitch is slow work for an old Roku), and what Roku shows meanwhile.

Once, before the first release:

1. **Create the API key for accounts.** The website's key only works on the website. The app needs one of its own, limited to signing in:
   ```
   gcloud services api-keys create --project=tabslite --display-name="Tabs Lite Roku" --api-target=service=identitytoolkit.googleapis.com --api-target=service=securetoken.googleapis.com
   ```
   Put its `keyString` in `FirebaseApiKey` in `roku/src/source/lib/Config.brs`. It's not a secret. While it's empty, the app is built without accounts and Tabs Lite Pro.
2. **Try the password email.** Roku requires signing in on the Roku itself, so accounts there use a password, which nobody has yet: people set one with "Set or reset a password" on the Roku, or later on the website's account page. Check with a Google account that the emailed link sets a password and that the Roku then opens the same account.
3. **Enroll as a Roku developer** at [developer.roku.com](https://developer.roku.com), and in the **Partner Payouts** program, which selling subscriptions needs.
4. **Add the app** in the Developer Dashboard with what's in `roku/store/`. Set the minimum firmware to 15.1.
5. **Set up Roku Pay**: create the subscription and turn on the backend's functions, as its README says under "Roku Pay setup". Put the product identifier in `ProProductCode` in `Config.brs` if it isn't `tabslite_pro_yearly`. Roku takes a share of each sale.
6. **Run Static Analysis** in the dashboard, then publish a **beta** app (up to 20 people) and buy Pro as a test user before submitting it for certification.
7. Once it's in the store, set `VITE_ROKU_ENABLED=true` in `web/.env`, which shows "Password for Roku" on the website's account page.

Roku's certification rules that shaped the app, so changes don't break them: sign in and buy only on the Roku, never with a code, a website or another payment method, and don't mention those; ask for the Roku account's email address with Roku's own screen before a keyboard; keep the session in the Roku cloud too, so other Rokus of the account are signed in; open deep links; close on Back at Home; and no "Roku" in the app's name.

## Release secrets

The Release workflow runs in the `release` environment (Settings → Environments), which only deploys `master` and `v*` tags. Its secrets are `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` (the upload key), `SENTRY_AUTH_TOKEN` (an org token with `project:releases`, `project:write` and `org:read`) and `PLAY_SERVICE_ACCOUNT_JSON` (the Play service account's JSON key, allowed to release to testing tracks). Replace one by editing it there. Tabs Lite uses Play App Signing, so the keystore is only the upload key, which Play support can reset if it leaks.

## F-Droid

F-Droid builds the `foss` flavor from source and signs it with its own key, so its APK can't update the Play or GitHub Releases installs (or the other way round) even though they share the application ID `com.gbros.tabslite`.

**Signing.** F-Droid builds without the `TABSLITE_*` variables, so the foss release build is left unsigned (`app-foss-release-unsigned.apk`) for F-Droid to sign, rather than falling back to the debug key as the full build does. The release workflow sets the variables, so `tabslite-foss-<version>.apk` on GitHub Releases is signed with the upload key.

**Store listing.** fdroidserver reads the listing from `fastlane/metadata/android/<locale>/` (the same files as the Play listing), then from `src/<flavor>/fastlane/metadata/android/<locale>/` for the build's flavors, which replaces any file of the same name. So `src/foss/fastlane/metadata/android/en-US/full_description.txt`, at the repository root, is the F-Droid description, without Pro, accounts or sync. Release notes in `changelogs/` there work the same way. It has to be at the root: fdroidserver only reads `src/<flavor>/fastlane` directly under the checkout, not `app/src/foss/fastlane`. See [All About Descriptions, Graphics, and Screenshots](https://f-droid.org/docs/All_About_Descriptions_Graphics_and_Screenshots/) and `insert_localized_app_metadata` in [`fdroidserver/update.py`](https://gitlab.com/fdroid/fdroidserver/-/blob/master/fdroidserver/update.py).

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
    en-US: Searches songs and reads tabs, chord shapes and shared playlists through the tabslite.com API, whose server code isn't public.

RepoType: git
Repo: https://github.com/More-Than-Solitaire/Tabs-Lite.git

Builds:
  - versionName: 5.0.0
    versionCode: 5000
    commit: v5.0.0
    subdir: app
    sudo:
      - apt-get update
      - apt-get install -y openjdk-25-jdk-headless
      - update-java-alternatives -a
    gradle:
      - foss

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9.]+$
CurrentVersion: 5.0.0
CurrentVersionCode: 5000
```

Use the first release that has the `foss` flavor for the build entry (5.0.0 above). With `UpdateCheckMode: Tags`, F-Droid adds a build for each new `v*` tag by reading `versionName` and `versionCode` from `app/build.gradle.kts`, so later releases need nothing else.

**JDK.** Releases after 5.0.9 need JDK 25 to build. F-Droid's build server runs Debian trixie, whose default is 21, and it deletes `gradle/gradle-daemon-jvm.properties`, so Gradle doesn't download one there. The recipe's `sudo` lines install it, and F-Droid copies them to the builds it adds.

## Dependency updates

[`.github/dependabot.yml`](.github/dependabot.yml) opens weekly grouped PRs for GitHub Actions (which keeps the SHA-pinned actions current) and for Gradle dependencies in `gradle/libs.versions.toml`. The Sentry SDK and the Sentry Gradle plugin have a group of their own, so they're updated together.
