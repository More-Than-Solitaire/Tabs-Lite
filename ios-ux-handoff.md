# iOS UX fixes: handoff

Kept up to date by the coordinating session, on the branch `task/ios-ux-review` (not meant for `master`). Last updated 2027-01-01.

## Goal

The user asked for a review of the iOS app against Android ("more native is good, different is bad"), then for sessions to fix what it
found, another to look for more, and for the coordinating session to **review and merge** their PRs itself. That permission covers only
these PRs, and replaces CLAUDE.md's "never merge it yourself" for them.

- Findings: [ios-ux-review.md](ios-ux-review.md), cited as section.number (1.2 is section 1, item 2).
- Second review: [ios-ux-review-2.md](ios-ux-review-2.md), cited as R2 section.number.

## Streams

Each owns its files, so no two sessions edit the same ones. A session opens one PR at a time and starts its next once that is merged.

| Stream | Owns (`ios/TabsLite/`) | Items | Session | State |
| --- | --- | --- | --- | --- |
| tab | `Tab/`, `Platform/KeepScreenOn.swift` | 1.4, 1.9, 1.11 (note), 2.1–2.17, 3.4, 3.5 (tab), 3.10 (key, versions), 3.14, 3.20, 3.21; R2 1.1, 1.4, 1.5 (Simplify), 2.2, 2.3 | `local_aad31cdd-90bc-4bdc-9b46-3abfa71a740e` | PR 1 merged; PR 2 merged; PR 3 merged (878); PR 4 after 872: `onUnlocked`, a PDF picture test, readable page dots on the chord sheet |
| editor | `Create/`, and `App/Router.swift` and `App/RootView.swift` for its first PR | 1.16, 1.14, 1.2, 1.3, 1.5, 1.8, 2.18–2.23, 3.9 (drafts), 3.11, 3.12; R2 3.2 (review sheet) | `local_48c52052-a257-45cb-b9d2-c9301c537169` | PR 1 merged; PR 2 merged (876); PR 3 merged (884). Done |
| tuner | `Tuner/`, the audio session in `Platform/DeviceServices.swift` | 1.10, 1.15 (tuner), 2.24–2.27; R2 1.2, 1.3, 3.2 (tuner), 3.3, 3.5 | `local_357a79f0-97e9-4321-b6a1-a4ee2cdb8a2f` | PR 1 merged; PR 2 merged; PR 3 merged (875); PR 4 merged (879). Done |
| lists | `Home/` (not `FeedbackSheet`), `Playlist/`, `Common/Components.swift`, `SongFilter`, `Tags`, `FolderTransferSheets`, `SharingViews`; `App/` after the editor's first PR | 1.6 (save a copy), 1.7, 1.12, 1.15 (lists, messages), 2.28, 2.30–2.33, 2.39, 3.1, 3.2, 3.3, 3.5 (lists), 3.7, 3.8, 3.9 (tags), 3.10 (sharing), 3.15; R2 2.1, 2.4, 2.5, 3.4 | `local_5af07d37-db9f-4c92-a787-4b91002cf9fc` | PR 1 and 2 merged; PR 3 merged (877); PR 4 merged (880). Done |
| account | `Settings/`, `Search/`, `Cast/`, `Common/SignInPrompt`, `ProNeededAlert`, `TabSearch`, `FilterRow`, `FeedbackSheet` in `Home/HomeScreens.swift`, `App/KeyboardCommands.swift` | 1.1, 1.6 (account, Apple), 1.11 (feedback), 1.13, 1.15 (artist title, ⌘,), 2.29, 2.34–2.38, 2.40, 3.6, 3.9 (passkeys), 3.13, 3.16–3.19, 3.22; R2 1.5 (Update), 2.6, 3.1 | `local_5ce8c830-62e0-4639-9864-160207f10bbb` | PR 1 and 2 merged; PR 3 merged (882); PR 4 merged (883). Done |
| review | nothing; writes only `ios-ux-review-2.md` | looks for more | `local_95419985-af7b-4db8-8fa5-acc3ff523076` | done |

Shared by all, so expect small merge conflicts: `Bindings/`, `ios/SharedStubs/`, `strings.xml` and the generated `Localizable.xcstrings`
(regenerate it rather than merging by hand), and `MainFlowsUITests.swift`.

## Decisions

- Match Android's behavior, built from iOS's own controls. Section 4 of the review stays as it is.
- The tab toolbar gets Share; Playlists moves to the menu, as on Android.
- Push notifications about reviews (part of 2.38) are left out: they need an APNs key, which only the user can make. The review emails switch is in.
- Left alone: the needle tuner stays, with cents and flat or sharp added.

- Approving a TV's sign-in (R2 2.6) gets its own account PR, after account's third. `/tv` (exactly, not `/tv/cast`) goes in the association file with it: the iOS app has never been released, so no version lacks the screen. A link only fills in the code and never approves by itself.
- Dragging a chord in the editor (1.8) is dropped after two tries (876, 884): the held menu never gives way to the drag in the simulator. Chords move with the menu and the bar. The code is on `task/ios-editor-drag-chords`.
- On the TV approval screen the keyboard's Done only closes the keyboard, unlike Android's, so nothing but the button lets a TV into the account (883).
- Returning to the last screen (3.1) leaves out routes with codes or secrets, signing in and file imports, and the editor unless its draft is restored too.

## Before merging a PR

1. Read the whole diff against the review's items and CLAUDE.md (doc comments, no attribution lines, `PORTING.md` updated).
2. CI is green on the latest commit, including the iOS job, and it has no conflicts with `master`.
3. Look at its screenshots.
4. The full iOS workflow (iPad, free edition, all UI tests) runs once on `master` after each batch, started by the coordinating session, not on each branch: GitHub runs five Mac jobs at once, and six full runs held up every PR. 868 instead needs an iPad screenshot of the editor before merging, as no iPad test opens the editor (its session adds one in its second PR).
5. Merge, then update this table and tell the session to go on.

## PRs

| PR | Stream | Items | State |
| --- | --- | --- | --- |
| [866](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/866) | tuner | 1.10, 1.15 (tuner), 2.24, 2.26 | **merged** (03be22f3e). Its UI test `testTuningA12StringGuitarThenMakingATuning` has never run: check it in the run on `master` |
| [867](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/867) | account | 1.1, 1.6 (account, Apple), 1.11 (feedback), 1.13, 1.15 (artist title, ⌘,) | **merged** (933e15f1c). Not yet run: the feedback steps in `testTabBarAndSearchLeadToATabAndItsArtist`, the free edition and iPad: check them in the run on `master` |
| [868](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/868) | editor | 1.16, 1.14, 3.11 | **merged** (bb2b94fa5). In the run on `master`, look at the iPad, the free edition and `testTypingFretsThenASimplifiedChordThenAnOldDraft` (if the tab under the editor still autoscrolls, that goes to the editor session) |
| [869](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/869) | tab | 1.4, 1.9, 1.11 (note), 2.1, 2.2, 2.5, 2.8, 2.9, 2.14, R2 1.1, 2.2 | **merged** (6bc60def9). Look at `autoscroll-controls` and `added-to-playlist` in the run on `master` |
| [870](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/870) | lists | 1.6 (save a copy), 1.7, 1.12, 1.15, 2.28, 2.30–2.33, 2.39 | **merged** (03e067743). Not yet run: the long-press menus, the Share button and the join sheet in the other UI tests: check them in the run on `master` |
| [871](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/871) | tuner | 2.25, 2.27, R2 1.2, 1.3, 3.2 (tuner), 3.3, `plurals.xml` in the catalog | **merged** (68414b6ac). Look at `testTuningA12StringGuitarThenMakingATuning` (starred tunings, sideways) in the run on `master` |
| [872](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/872) | account | 2.34, 2.35, 2.37, 3.6, 3.9 (passkeys), part of 3.22 | **merged** (26e3c4651). In the run on `master`, look at the free edition, the iPad and `testNoteSignedOutThenChangingHowATabIsShown` (join sheet, then a Pro setting applied after signing in) |
| [873](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/873) | lists | 3.2, 3.3, 3.5, 3.7, 3.8, 3.9 (tags), 3.10, 3.15, R2 2.1, 2.4, 2.5, 3.4 | **merged** (e3af5e868). In the run on `master`, look at Undo after a swipe, the title sheet, the search fields and picking songs in a playlist |
| [874](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/874) | tab | 2.4, 2.6, 2.7, 2.10, 2.12, 2.13, 2.15 (progress only), 3.4, 3.10 (key and version lists), 3.14, R2 1.5 (Simplify button) | **merged** (83e024097). Pull to refresh left out: Reload also resets zoom, speed and transposition |
| [875](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/875) | tuner | R2 3.5 | **merged** (8195ae4c0) |
| [876](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/876) | editor | 1.2, 1.3, 1.5, 1.8, 3.9 (drafts), iPad test for 868 | **merged** (325a6590b), without dragging chords (1.8). Fixes the tab under the editor going on autoscrolling and listening, on `master` since 868 |
| [877](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/877) | lists | 3.1, and the title sheet compares with what it opened with | **merged** (ece4ff6c7). In the run on `master`, look at `testTheAppOpensOnTheScreenItWasLeftOn` |
| [878](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/878) | tab | the rest of the tab items (key calculator, chord panel beside the tab, exports to the share sheet, PDF layout, cast remote, VoiceOver lines, piano note names, iPad text size, links to other tabs), the gray key list, `goOnAsPlaylistEntry` in the editor | **merged** (3826d4eae). Two Apple TV files changed, which no CI builds. Nobody has seen an exported PDF yet: its picture comes with tab's PR 4 |
| [879](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/879) | tuner | `onUnlocked` in the tuning picker | **merged** (6e859ce40) |
| [880](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/880) | lists | questions before deleting point at what was tapped, `onUnlocked` for sharing a playlist | **merged** (aeb73857c) |
| [881](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/881) | tab | `onUnlocked` in the chord settings, readable page dots, a test that keeps a picture of an exported PDF | **merged** (34788a0fc) |
| [882](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/882) | account | 2.29, 2.36, 2.38, 2.40, 3.13, 3.16–3.19 (own files), Appearance (3.22), R2 1.5, 3.1, the delete account question at its button | **merged** (0b5a8cba0). Recent searches get a screenshot in PR 4. Still small: tag chips, and the artist, Details, versions and copy link on the tab and playlist screens (3.19), which nobody has |
| [883](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/883) | account | signing a TV in from a link (R2 2.6), a screenshot of recent searches | **merged** (9c068a73a) |
| [884](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/884) | editor | dragging chords (1.8), 2.18–2.23, 3.12, R2 3.2 (editor), the discard question at its button | **merged** (33b0ba057) |
| [885](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/885) | tab | the controls and the … menu stay open while in use during autoscroll | **merged** (f0013d67a) |
| [886](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/886) | tuner | the strings and modes stay in view with 12 strings and favorites, upright and sideways | **merged** (65b7ca907), pictures right on iPhone both ways up and iPad; iPhone mini and SE are estimates, not seen |
| [887](https://github.com/More-Than-Solitaire/Tabs-Lite/pull/887) | editor | the UI tests that had fallen behind, and a check that the tuner stays clear of the tab bar | reviewed at 1c99edd52, nothing to change. **Merge when full run 5 and its own checks are green**: [53222709700](https://github.com/More-Than-Solitaire/Tabs-Lite/actions/runs/53222709700) |

None of 876, 879, 880, 881 and 882 conflicts with another, so they can merge in any order.

**Applying what was tapped after signing in with Pro** (`onUnlocked`, added by 872): told tab (PR 4), lists (PR 4) and tuner (PR 4) to open theirs now that 872 is in. Account was told to open its PR 3. Someone who signs in without Pro and then buys it still has to tap again.

**No CI builds the Apple TV app.** PRs that change files it shares (`project.yml`, the `TabsLiteTV` sources) are checked by reading; build it on a Mac before its next release.

**Confirmation dialogs point at the wrong place** (seen in 872's delete-account screenshot): on iOS 26 they're popovers that point at the view they're attached to, and some are attached to a whole screen. They belong on the button that opens them. Account has fixed its one for PR 3. Lists has the five in `HomeScreens.swift` and `PlaylistScreens.swift` (PR 4, with its `onUnlocked` change, after 872), and editor the one in `ReviewResponseViews.swift` (PR 3).

**Full run 1 on `master`** at 34788a0fc (everything but 884): [53208918690](https://github.com/More-Than-Solitaire/Tabs-Lite/actions/runs/53208918690), with iPad screenshots in dark mode too. Failures go to the sessions that own the files. Shared tests passed. iPad: `testTheListBesideTheTab` failed on its last check (from 876), a mistake in the test: `openNextRoute` closes the song before the editor opens, so it can't be there afterwards. The editor session fixes the test on a new branch; no PR until run 2 is in, so its findings go in the same one.

Run 1's iPhone tests: 146 unit tests passed; four UI tests failed in all three tries, all because the test is out of date, not the app (`testNoteSignedOut…`: the discard question is a popover without Keep editing; `testPinnedChords…`: tags are their own buttons; `testTheAppOpensOnTheScreenItWasLeftOn`: the button is "Next song in playlist"; `testTuningA12String…`: the star is a switch). The editor session fixes them with the iPad test on `task/ios-editor-ipad-test`. **Reopening where the user left off (877) has still never been seen working**, as its test stopped before that.

**A bug in the app, found by run 1:** while a song autoscrolls, its … menu closes by itself when the controls hide after 4 seconds (`revealControls` in `TabScreen.swift`). The tab session fixes it in a PR of its own.

iPad dark mode pictures: the screens and the key calculator are dark as they should be. None of them shows the key or version popover open, so 3.21 is still unchecked: look at it on a real iPad.

**Full run 3**, on `task/ios-editor-ipad-test` at 55d030a83 (`master` plus the test fixes): [53214604432](https://github.com/More-Than-Solitaire/Tabs-Lite/actions/runs/53214604432). If the tuner's landscape check fails, it may be a real layout problem: the reference tone button may sit between the tab bar and the search button. **Result:** the iPad tests all pass, so the song stays beside the list after leaving the editor, and **reopening where the user left off works** (in the simulator). Two test mistakes left (the note's field looked up by a placeholder that's gone; a tap that opened a chord), which the editor session fixes with 885 merged into its branch, for full run 4. Then it opens one PR.

Found in run 3's pictures: with a favorite tuning shown, a 12-string guitar's second row of strings is under the tab bar in portrait. The tuner session fixes it in a PR of its own.

**Full run 4**, on the same branch at 912ea132e (the last two test fixes and 885): [53219093738](https://github.com/More-Than-Solitaire/Tabs-Lite/actions/runs/53219093738). First run of the editor test's last steps. **Result: everything passed on the first try**, iPhone and iPad, with the menu fix in it, and the app built, the free edition included.

**Full run 2** at 33b0ba057 (everything): [53211814932](https://github.com/More-Than-Solitaire/Tabs-Lite/actions/runs/53211814932), queued behind run 1. The iPad test fails there too until it's fixed. First run of the editor test's last steps. **Result:** the editor test passed on its first try, right through to submitting. The landscape fret pad, details sheet, review and prefill message look right in its pictures. The rest failed only on the outdated tests that `task/ios-editor-ipad-test` fixes.

**In the full run on `master`**, these have not run since they changed, so look at them first: `testTuningA12StringGuitarThenMakingATuning`, `testTypingFretsThenASimplifiedChordThenAnOldDraft` (nothing after the chord menu has run: the prefill alert, the landscape fret pad, the details, the review and submitting), `testFavoritesAreFoundPickedAndPlayed`, filtering, Undo and picking in a playlist, swiping to delete on the Playlists page (880), `testNoteSignedOutThenChangingHowATabIsShown`, `testTheAppOpensOnTheScreenItWasLeftOn`, the feedback steps of `testTabBarAndSearchLeadToATabAndItsArtist`, the TV code at the end of `testNoteSignedOutThenChangingHowATabIsShown` (883), `testTheListBesideTheTab` and the editor covering the window on an iPad, and the free edition.

**After the batch, besides the full run on `master`:** a screenshot run that starts in dark mode on an iPad (`-f device=ipad -f dark=true`), to see whether the key and version popovers are really light there (3.21); tell tab if so. On an upright iPad with the song list showing, a chord stays in a sheet (3.20): decided, since a chord in a `Text` has no frame for a popover to point at.

## Needs the user or a real device

- A real iPhone: the tuner's vibration (1.10), drafts after iOS ends the app (1.3), and everything marked 📱 in the review.
- From the second review: other apps' music going on while tuning or following (R2 1.2), changing the audio input (R2 1.3), VoiceOver on lyrics (R2 1.4), the cast picker without local network access (R2 3.1).
- The ideas in R2 section 4 (Shortcuts, Spotlight, Handoff and so on) are not handed out: the user decides.
- Not checked by either review: iPhone in dark mode, the largest text sizes, small iPhones, iPad split view.
- Signing in inside the join sheet with Apple, Google or an emailed link (870).
- Sharing exported files with AirDrop, Messages and Print, and messages that stay while VoiceOver or Switch Control is on (873).
- The tab: VoiceOver reading a line at a time with its chords as actions, AirDrop and printing of an exported tab, and Smart Scroll while casting (878).
- Opening again after iOS ends the app by itself, and several windows on an iPad (877).
- On an iPad in dark mode, whether the key and version popovers are dark; they came out light in CI's screenshots (878).
- Signing in a real TV from its QR code, which also needs the team ID (883).
- The editor: VoiceOver's actions on a chord (884).
- The cast picker after refusing access to the local network (882).
- The tuner: other apps' music keeps playing, plugging in another microphone doesn't stop it, and how VoiceOver's readings sound (871).
- Following chords after scrolling by hand, and the microphone alert and coming back from Settings (869).
- A failing Sign in with Apple, and the delete account dialog with a real App Store subscription (867).
- The Apple team ID: until it replaces `TEAMID` in `web/public/.well-known/apple-app-site-association` (`ios/RELEASING.md`), no tabslite.com link opens the iOS app.
- An APNs key, if review notifications are wanted on iOS.
