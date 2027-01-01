# iOS UI/UX review, 2027-01-01

Every way the iOS app differs from Android (at `52b0b9c1d`), judged on whether it makes the app more native. Based on both
sides' code and CI's simulator screenshots. Nothing was tried on a real device.

- ✔ checked twice: found in a comparison of the code, then confirmed in the code or a screenshot.
- 📱 needs a real iPhone or iPad to confirm.
- The rest was found by reading both sides' code once.

Android paths are under `app/src/main/java/com/gbros/tabslite/ui/`, iOS ones under `ios/TabsLite/`.

## 1. Broken or harmful

1. ✔ **Deleting an account tells App Store subscribers to cancel in Google Play.** They could keep paying, and App Review may reject it. `account_link_other_account` names Google Play too. Needs iOS wording. `Settings/AccountAndSettingsScreens.swift:225`
2. ✔ **No way to save a draft by touch.** Leaving the editor offers only Discard or Keep editing; only ⌘S saves. Android offers Save draft. `Create/CreateScreens.swift:128`
3. ✔📱 **Writing is lost if iOS ends the app in the background.** Android restores it from saved state; iOS passes none and doesn't save on going to the background.
4. ✔ **Adding a tab to one playlist says nothing.** Shared code sets `openPlaylistEntry` instead of a message, and iOS never reads it.
5. ✔ **A file that can't be imported opens an empty editor without an error.** Errors show only in the review sheet. `Create/ReviewSheet.swift:103`
6. ✔ **Messages iOS drops.** A failed "Save a copy" of a shared playlist, whether a support message was sent from Account, and a failed Sign in with Apple. `Common/SignInPrompt.swift:105`
7. ✔ **The empty Playlists tab shows the text for an empty playlist**, and none if only saved searches exist. `Home/HomeScreens.swift:375`
8. ✔ **The editor says to hold a chord to drag it, which iOS can't do.** Holding opens a menu. `Create/DocumentEditor.swift:51`
9. ✔ **VoiceOver has wrong names.** The autoscroll speed is "Smart Scroll" (another feature), and a playlist's previous and next songs are "Back" and "Next". `Tab/Autoscroll.swift:37`, `Tab/PlaylistNavigationBar.swift:15`
10. ✔📱 **The tuner's "in tune" vibration probably never happens.** iOS mutes haptics while recording unless the audio session allows them, and it doesn't. It would also repeat on a wavering string, where Android vibrates once per string.
11. ✔ **Text typed is thrown away by a swipe down**, in the feedback and note sheets. Android's feedback asks first.
12. Playlist title and description edits aren't saved on losing focus or going to the background. `Playlist/PlaylistScreens.swift:283`
13. ✔ Suggestions show a heart on songs that aren't favorites, and open Popular and Favorites songs as if in a playlist. `Common/TabSearch.swift:40`
14. ✔ ⌘F in a new tab's editor leaves the editor. `Router.requestSearch` exempts `.createTabContent` but not `.createTab`.
15. Smaller: German and solfège note names are ignored in the tuning row, picker and custom editor; custom tunings have no pitch limits; a new one is titled "Edit tuning"; the artist screen has no title until it loads; ⌘, is called "Menu"; lists may flash "Nothing here" while loading 📱; message buttons do nothing outside Playlists.

16. ✔ **On an iPad the tab editor is squeezed into the 340 pt list column**, beside an empty "Pick a song to see its tab here". Android gives it the whole window. `Router.push` adds it to the list's stack. `App/RootView.swift:150`

## 2. Just different: match Android

### Tab screen
1. ✔ **Long tablature is cut off** and scrolls sideways with no indicator. Android shrinks it to fit first, down to 60%. iOS can too, but only in columns or with Fit song on page. `Tab/TabScreen.swift:280`
2. ✔ **The chord being played isn't highlighted** while following chords, though calibration says "Play from the highlighted chord".
3. ✔ **No key calculator.**
4. ✔ **The key can't be tapped unless there's an easier one**, and the list never offers all twelve. Singers pick a key for their voice.
5. ✔ **Changing the speed while scrolling takes three steps** (tap the tab, tap the gauge, drag); Android's slider comes with the controls.
6. ✔ **Pinning chords takes three taps** (More, Chord settings, Pin). It's a toolbar button on Android.
7. ✔ **Share is in the menu**, with Playlists in the toolbar. Android is the other way round, and so are most iOS apps.
8. ✔ **Following after a scroll by hand** waits 1.5 s (Android 0.7 s) and can jump to the start of a verse. `Tab/FollowChordsScroll.swift:14`
9. ✔ **Refusing the microphone for chord following is a dead end**; Android and iOS's own tuner offer Settings.
10. ✔ **Rating and Add note are inside Details.** Android asks for a rating at the end of the song, and shows tag and note chips in the header.
11. 📱 In landscape, a chord opens as a sheet over the music; Android docks it at the side.
12. Resetting the transposition is a long press; Android shows an X.
13. ✔ The chord sheet doesn't say the instrument or tuning.
14. ✔ Timed or Smart Scroll is only in the menu, which is hidden while scrolling.
15. Reload shows no progress. Pull to refresh would be native.
16. Cast remote: simplify is only on or off, Smart Scroll isn't shown, and the play button can scroll away.
17. Smaller: no piano note names; iPad text starts at the phone's size; "ver. 1" for "Version 1"; no vote counts in the version list; removed tabs still offer Reload; links to other tabs may open Safari 📱.

### Editor and drafts
18. ✔ **Details are a form in a third of the screen, scrolling inside a scrolling screen.** Android has one row of chips that mark what's missing.
19. After submitting, Close returns to the editor of the tab just submitted.
20. The review sheet leaves out type, difficulty, tuning, capo and description.
21. The chord picker doesn't focus its field or filter as you type.
22. The sign-in card is always above the editor; Android shows it only in the review.
23. 📱 In landscape the fret pad is under the staff rather than beside it, and the staff can end up behind it.

### Tuner
24. ✔ **12-string guitar's strings are wider than any iPhone.** Android uses two rows. `Tuner/TunerScreens.swift:241`
25. ✔ **No favorite tunings.**
26. ✔ The microphone request is at the very bottom, under a readout that says "Play a string".
27. Reference tones only in Manual; no Try again when the microphone fails; no cents or flat/sharp; VoiceOver isn't told of changes.

### Lists, playlists, search
28. ✔ **Song rows leave out what tells versions apart**: version number, instrument, who it's shared with.
29. ✔ **A song's versions all repeat its name and artist.** Android leads with "Version 2", then capo, key and difficulty.
30. ✔ **Holding a song in a playlist only offers Share.** Favorites offers playlists, tags and remove. Popular lacks Add to Favorites.
31. ✔ **Deleting a playlist asks "Delete"** with just its name. Android: "Delete playlist? … cannot be undone."
32. Sharing a playlist is spread over a toolbar button, the menu and a separate Stop sharing.
33. Smaller: Export playlist has the import icon; a shared playlist's bar never shows its name; no count of songs picked in a playlist; long descriptions aren't shortened.

### Account and settings
34. ✔ **Needing Pro is a dead end**: an alert, the account screen, then start over. Someone with Pro who's only signed out is told to get it. Android signs in there and then applies the choice.
35. ✔ **Sponsored Pro isn't mentioned in Account**, so someone who'd get it free by signing in sees a price.
36. ✔ **Smart Scroll is called "Follow chords (beta)" in an Autoscroll picker**, and then asks to sign in "to use Smart Scroll". It should be a switch with its name.
37. ✔ Account ends with who's signed in; Android starts with it.
38. No setting for review emails, and no notifications about reviews.
39. Joining an invite signed out closes the sheet, goes to Account and comes back. Android signs in inside the sheet.
40. Smaller: the feedback sheet's email isn't filled in; two different "Terms of use" on one screen; Copyright policy is listed twice; ratings read "4.3 (120)" to VoiceOver; the Cast icon isn't the usual one.

## 3. Copied from Android, and should be more native

1. ✔ **The app doesn't return to the song after iOS ends it in the background.** Android restores it; iOS users expect it too. Nothing is stored (no `SceneStorage`).
2. ✔ **Settings is Android's main menu**: Create, Import and Drafts are in it. They belong in the + menu, with Drafts.
3. ✔ **Filtering a list is a hand-made search field** behind a toolbar button. `.searchable` gives the pull-down field people expect.
4. ✔ **The tab screen has no title once the header scrolls away.**
5. **Exports only save to Files.** People expect the share sheet (AirDrop, Messages, Print).
6. ✔ **Sign in with Apple fills its row edge to edge**, while the other buttons are inset capsules; separators run between them.
7. ✔ **Favorites has five toolbar buttons.** Sort and Edit could go in a … menu, and Edit should be Select, as it only selects.
8. ✔ **Playlist titles are always text fields**, and the title shows twice.
9. ✔ **Delete buttons on every row** in Drafts, tags and passkeys, where iOS swipes.
10. ✔ **Sheet buttons vary**: Close is on the left in some and the right in others, and the version and key sheets have none.
11. **The editor's Back is hand-made**, VoiceOver calls it "Close", and the swipe back stops working. A full-screen cover with Cancel would be native.
12. **Submit is a plain row at the end of a half-height sheet.**
13. ✔ **Android's words**: "Immersive mode", "system bars", and "fingerprint, face or screen lock" for passkeys (Face ID, Touch ID or passcode).
14. ✔ Text size is only by pinching; Text and layout has no size buttons.
15. ✔ Picking playlist songs shows a red minus and a circle on every row, and both ✕ and ✓ to finish.
16. 📱 Five types with counts may not fit the segmented picker of a song's versions.
17. ✔ A failed connection is titled "Error", and no search results is a whole sentence in large bold.
18. ✔ The empty Search tab could show recent searches.
19. Tap targets under 44 pt: filter chips, tag chips, artist, Details, versions, copy link.
20. ✔ On an iPad, a tapped chord opens in a sheet over the middle of the song. A popover from the chord, or a panel at the side, would leave the music readable.
21. 📱 On an iPad in dark mode, the key and version popovers came out light. CI switches to dark while they're open, so it may only happen then.
22. Smaller: Manage subscription opens the web rather than the system's sheet; What's included is an alert; Appearance is under Advanced settings; no Rate Tabs Lite; no ⌘1 to ⌘5.

## 4. More native: keep

- Tab bar with Tuner and Search, and the cast bar as its accessory
- Settings in a sheet with Done, as a form with pickers and footers
- Swipe to delete, holding a row for its menu, pull to refresh, Edit to reorder
- Title and artist aligned left, with the facts on one line, the usual tuning left out
- Stepper for transposing; slider with tortoise and hare
- View modes as a submenu, and the grouped More menu
- Key and version lists as a sheet on iPhone and a popover on iPad
- Previous and next song in a bar at the bottom (once its labels are fixed)
- Edit/Preview as a segmented control, + menu, and undo by shaking, three fingers or ⌘Z
- Menu on a held chord in the editor (add dragging to it)
- Sign in with Apple first, Restore purchases and the renewal terms
- "Appearance: Automatic / Light / Dark", which Android could take over from "Theming"
- Keyboard shortcuts in the system's own ⌘ list, and a window per song on iPad
- Dynamic Type layouts, system empty screens, messages read by VoiceOver
- The needle tuner is neither: fine to keep, but show cents and flat or sharp
