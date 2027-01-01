# iOS UI/UX review 2, 2027-01-01

What [the first review](ios-ux-review.md) missed, at `52b0b9c1d`. Every finding was checked in both sides' code; nothing was
tried on a real device.

- 📷 also visible in CI's iPad screenshots (run 53179310476).
- 📱 needs a real iPhone or iPad to confirm.
- **[stream]** is the handoff stream that owns the file.

Android paths are under `app/src/main/java/com/gbros/tabslite/`, iOS ones under `ios/TabsLite/`.

## 1. Broken or harmful

1. 📷 **The dots under simplified chords are in the wrong place.** High, [tab]. On a line with two or more simplified chords in tablature or a chord chart, only the one furthest right has its dots under it. The others' are drawn further right, under nothing or under another chord, which then looks simplified. In `18g-simplified-tab`, the last line has dots over "hour" and none under the E. The dots are several views in one `.overlay`, which centers them on each other, so the alignment only places the group. Put them in a `ZStack(alignment: .bottomLeading)`. `Tab/TabContentView.swift:211`, `:226`
2. 📱 **The tuner and chord following stop music from other apps.** High, [tuner]. The recording session has no `.mixWithOthers`, so playing along to a recording from Music or Spotify isn't possible, and merely opening the Tuner tab stops it once the microphone is allowed. Android records without asking for audio focus, so music goes on. The tuner's own reference tones already use `.mixWithOthers`. Check that the music playing doesn't make following worse than it is on Android. `Platform/DeviceServices.swift:18`
3. 📱 **Headphones or an interface with another sample rate end the tuning or following.** Medium, [tuner]. After a change of input, `restart` gives up if the new rate differs from the first one, and reports that the microphone failed. With no Try again (first review, 2.27), the way out is to leave the screen and come back. Starting again from the shared code, with the new rate, would go on by itself. `Platform/DeviceServices.swift:207`
4. 📱 **VoiceOver reads lyrics a word at a time.** High, [tab]. Each word and each chord is its own element, so a verse takes dozens of swipes, and Switch Control steps through them too. Android's lyrics are one text for each block, with the chords as buttons. Make each line one element that reads the lyrics, with its chords as custom actions. `Tab/TabContentView.swift:294`
5. 📷 **White text on bright yellow in dark mode.** Medium. Two buttons use `.borderedProminent` instead of the app's `.tintProminent`, which exists to avoid this. Contrast is 1.7:1; black would be 12:1.
   - The Simplify button while chords are simplified. [tab] `Tab/TabSheets.swift:282`
   - Update, on a saved search. [account] `Search/SearchScreens.swift:159`

## 2. Just different: match Android

1. **Swiping a song out of a playlist removes it at once**, with no question and no Undo. Medium, [lists]. Its place in the order is lost too. Android asks first, and so does iOS itself when several are picked (`PlaylistScreens.swift:220`). A full swipe is easy to do by accident on a phone propped up at a gig. Undo in the message would be more native than asking; deleting tablature in the editor already has one. Favorites has the same swipe (`Home/HomeScreens.swift:71`). `Playlist/PlaylistScreens.swift:79`
2. **The previous and next song buttons are only as big as their arrows**, well under 44 pt, in the one bar used in the middle of a gig. Medium, [tab]. Android's are full-size icon buttons. Give each a 44 pt frame and a content shape. `Tab/PlaylistNavigationBar.swift:11`
3. **PDFs are smaller and plainer than Android's.** Medium, [tab]. `Tab/TabPdfRenderer.swift:10`
   - Everything is 10 pt monospaced and single spaced. Android uses 12 pt, a proportional font for lyrics, and double spacing, which is easier to read from a music stand.
   - Chords above lyrics are dark gray; Android's are black.
   - Chords in plain lines, such as an intro's "G C G D", aren't bold, so they look like lyrics.
4. 📷 **Rating stars are barely visible in light mode.** Low, [lists]. Yellow on white is 1.5:1, and the outlines of empty stars are the hardest to see, including in the picker for your own rating. Android uses the accent color (6.5:1). `Common/Components.swift:217`, `:252`
5. **Messages with a button go away after 10 seconds, even with VoiceOver on.** Low, [lists]. Android's stay longer when an accessibility setting asks for it. With VoiceOver or Switch Control on, keep them until they're dismissed. `Common/Components.swift:377`
6. **A TV's sign-in can't be approved in the app.** Low until the Apple TV app is out, [account]. The QR code on the TV opens the website, where the user has to sign in again. Android opens `tabslite.com/tv` in the app, where they're signed in already. It needs a screen on the shared `TvApprovalViewModel`, the route, and `/tv` in `web/public/.well-known/apple-app-site-association`. `PORTING.md` doesn't list this as left out. `App/Router.swift:348`

## 3. Should be more native

1. 📱 **Refusing local network access leaves the cast picker searching forever.** Medium, [account]. Nothing says why, and iOS only asks once. Android's picker does the same, but iOS users expect a reason and a button to Settings. iOS has no simple way to read this permission, so after about 10 seconds without a TV, show "No TVs found", what to check, and Open Settings. `Cast/CastPicker.swift:102`
2. **Status text in system orange and green is hard to read in light mode**, at about 2.2:1. Low. Keep the color for the icon and write the text in the primary color.
   - "Tune up", "Tune down" and "In tune". [tuner] `Tuner/TunerScreens.swift:153`
   - Problems and "ready" in the review sheet. [editor] `Create/ReviewSheet.swift:59`, `:143`
3. **VoiceOver hears "cents" in English in every language**, and "-12 cents" rather than flat or sharp. Low, [tuner]. Fix it together with 2.27 of the first review. `Tuner/TunerScreens.swift:206`
4. **The New playlist sheet opens without the keyboard.** Low, [lists]. Its title is the only thing needed, and the note and tag sheets do focus their field. `Common/Components.swift:564`
5. **The microphone and local network requests can't be translated.** Low now, as Italian is the only other language and is mostly untranslated. They're in `ios/project.yml:123` and `:283`, with no `InfoPlist` strings, and the texts in `ios/scripts/ios-strings.json` don't go through Crowdin. No stream owns these.

## 4. Ideas, not problems

Cheap first:

- **Shortcuts and Siri**: "Open the tuner", "Open my playlist" (App Intents on the existing `tabslite://` links). The same links give Home Screen quick actions: Tuner, Search, New tab.
- **Spotlight**: index favorites and playlist songs, opening `tabslite://tab/…`.
- **Handoff**: continue the tab from the iPhone on the iPad, with an `NSUserActivity` of its web link.
- **Open a file in Tabs Lite** from Files, Mail or Messages. The importer exists; only the document types and the route are missing.
- **Smart App Banner** on tab and playlist pages, for someone who's sent a link without having the app. Once it's in the App Store.
- **US Letter** for PDFs where that's the paper, and AirPrint once exports use the share sheet (first review, 3.5).
- **A widget** with a playlist or recent songs. More work than the rest.

## 5. Is section 4 of the first review right?

Yes, with these changes:

- **Swipe to delete**: keep it, but with Undo for playlist songs and favorites (2.1 here).
- **Messages read by VoiceOver**: the text is, but its button goes away after 10 seconds (2.5 here).
- **Dynamic Type layouts**: these hold up on the tab screen at the first accessibility size. Larger sizes weren't checked.
- **Previous and next song in a bar at the bottom**: its buttons need to be bigger as well as renamed (2.2 here).

## 6. Looked at, and nothing to report

- Reduce Motion: no setting is read, but the animations are short fades and slides. Scrolling to the next chord is the feature itself.
- Autoscroll's controls stay on screen with VoiceOver or Switch Control on, as they should.
- The free edition hides Pro with its own texts.
- Right-to-left: iOS doesn't keep tabs and chords left to right, which would matter only if such a translation is added.

Not checked: the iPhone in dark mode (the same views were seen in dark mode on the iPad), the largest text sizes, small iPhones, iPad split view with another app, and anything marked 📱.

## The five most important

1. Dots under the wrong simplified chords (1.1): wrong information in the music, and a one-line fix.
2. The tuner and chord following stop other apps' music (1.2): it rules out playing along to a recording.
3. VoiceOver reads lyrics a word at a time (1.4): a tab can hardly be read that way.
4. A swipe removes a playlist song with no Undo (2.1).
5. Previous and next song are tiny targets (2.2): the controls used most at a gig.
