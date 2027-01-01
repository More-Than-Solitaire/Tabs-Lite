# How the iOS app differs from Android on purpose

The iOS app has the same features as the Android app, on the same Kotlin ViewModels (`INTEGRATION.md`), so a screen shows
the same state and sends the same events unless it's listed here. Swift types and protocols have the names of their Kotlin
counterparts, and `RouteDestination` (`ios/TabsLite/App/RootView.swift`) shows which view each route opens. When you change a
screen on one platform, change the other too, or add the difference here.

## Laid out the iOS way

| Android | iOS |
| --- | --- |
| Home screen pager (Favorites, Popular, Playlists) and its menu (`AboutDialog`) | A tab bar: Favorites, Popular, Playlists, Tuner, Search; the menu is the settings, in a sheet from the gear on each, but creating and importing tabs and the drafts are in the + menu |
| `TabsSearchBar` at the top of several screens, with the filter row above the keyboard | `.searchable` with `.searchSuggestions` on the Search tab, search results and song versions, with the filter row above the suggestions |
| The Filter button above Favorites, Playlists and a playlist, and its field | `.searchable`, pulled down from under the title or opened with Filter in the … menu; its filter row is above the keyboard |
| Long press to pick songs, then a top bar to add them to a playlist | Select in the … menu (edit mode with multiple selection) until Done, and a bottom toolbar (in place of the tab bar, except beside a tab on an iPad) |
| Swipe to dismiss and drag handles in playlists | A swipe, with Undo in a message rather than a question first, and dragging while picking songs; the menu of Android's handle is in the song's long-press menu |
| Dialogs and bottom sheets | Sheets with detents, alerts, and confirmation dialogs, each on the button or row that opens it, which it points at on iOS 26 and iPads |
| Snackbar (`UserMessageSnackbarHost`) | A banner at the bottom (`.userMessage`), also announced to VoiceOver |
| The tab editor as a screen, left with Back | A full-screen cover (`EditorCover`), left with Cancel. Whatever opens meanwhile (signing in, drafts, links) opens over it |
| A vertical slider for autoscroll's speed and two stacked buttons for its mode, over the pause button | A horizontal slider beside the pause button, and a segmented control above them |
| A tab's export asks where to save it | It's written to a temporary file (`TabExportFile`) for the share sheet, which has Save to Files, AirDrop and Print |
| Cast bar above the navigation | The tab bar's accessory (under each tab's stack before iOS 26.1) |
| Navigation lambdas wired in `RootNavHost.kt` | `Router` with a typed `Route` per Kotlin route, one `NavigationStack` per tab, wired in `RootView.swift` |
| The back stack Navigation restores after Android ends the app | `SavedScreens` in each window's `@SceneStorage`. Only the routes `SavedRoute` lists are kept, so not ones with an invite's secret, signing in or the tab editor |

## Done another way

- **A playlist's title and description** are text, changed in a sheet from its … menu. The
  navigation bar only shows the title once the one above the songs has scrolled away.
- **Exporting a playlist** offers the share sheet as well as a place in Files. Shared files are written to a temporary folder,
  which the next export deletes.
- **Viewing a tab.** How much of it is shown (`ViewModeSheet`) is a submenu of the tab's menu. Each column of a song shown in
  columns is the whole tab, further up. What's above the song is only in the first, so if that's taller than the screen, the next
  column starts empty.
- **PDFs** are laid out as Android's, but on US Letter where that's the usual paper (`UIKitTabPdfRenderer.paper`), and A4 elsewhere.
- **VoiceOver** reads a line of the tab as one element, with its chords as actions (`readsAsOneLine`), where each chord is an element of
  its own without it.
- **A tapped chord** opens in a panel beside the tab, as on Android, but in a sheet on an iPad held upright with the list beside the tab,
  which leaves no room for the panel (`docksChords`). Hiding the list makes room. It isn't a popover, since a chord in a `Text` has no
  frame to point at.
- **Chord following.** A long press on a line lists its chords to open, where Android's opens the chord pressed: a chord in a
  `Text` can't have a gesture of its own. Plain text outside `[tab]` moves a block at a time, since it wraps as one `Text`.
- **The user's own tab.** Editing and deleting it are in the menu's Edit tab submenu, rather than in `EditTabChoiceDialog` and the
  dialog about private tabs.
- **Tab editor.** A segmented control picks the editor or the preview (a button on Android). Chords are added at the cursor from
  the bar, and holding one opens its menu. Shaking the phone, the three-finger swipe and ⌘Z use the editor's undo
  (`EditorUndoManager`). The details' chips open menus rather than sheets, and Fix in the review opens them all in one
  sheet. When the app goes to the background, what's written is saved as a draft (`keepDraftInBackground`), where Android
  keeps it in the screen's saved state; leaving still asks about it.
- **Tuner.** A needle on a gauge, with the recent readings under it, rather than a bubble at the top of the pitch trail.
- **Tuning picker.** The instrument is a menu, so there's no list of instruments (`showInstrumentList`).
- **Immersive mode** is called Full screen, and hides the status bar and home indicator while a tab is open, and the toolbars (which have Back and
  the menu) only while it autoscrolls. A tap on the tab shows them, and autoscroll's controls (otherwise only a faded pause
  button), until they've been left alone for a few seconds with nothing open from them.
- **Signing in.** Sign in with Apple is added, as App Store rules require alongside Google sign-in. An email link is a Universal Link
  to the Firebase auth domain, which `SignInLinks` finishes signing in with before opening the account screen.
- **Searching.** The Search tab lists the searches made last (`RecentSearches`), unless the play history is off. Clearing that clears them too.
- **Settings.** Appearance is in the settings themselves, not the advanced ones, and Review emails has no switch for notifications beside
  it, as there are none on iOS.
- **Casting.** After 10 seconds without a TV, the picker says what to check, since iOS doesn't tell the app that it isn't allowed to use
  the local network.
- **Signing a TV in** (`TvApprovalScreen`): signed out, the sign-in screen opens over the code and closes again, so nothing has to be typed twice. The keyboard's Done only
  closes it: just the button approves, since that lets the TV into the account.
- **Managing the subscription** is the App Store's own sheet over the account screen, and passkeys are removed with a swipe.

## Not on iOS

- **Feedback screenshots**: iOS can't take a screenshot of the app for feedback.
- **Storage full**: iOS doesn't watch for full storage (`IosViewModels.home()` passes `StorageStatus.Available`), so
  `StorageFullBanner` never shows.
- **Volume keys** don't change the autoscroll speed: App Review doesn't allow giving the volume buttons another use
  (guideline 2.5.9).
- **Importing a file into an open tab editor** (`CreateTabViewModel.importFile`). Importing from the + menu makes
  a new tab.
- **Leaving a review and donating** aren't in the settings.
- **Cast to TV** finds no Fire TVs or Rokus (`INTEGRATION.md`, section 4).

The Apple TV app has no tab editor and no picker for how much of a tab is shown, and of Text and layout only the compact spacing, as on
Android TV. What else it does its own way is in `INTEGRATION.md`, "The Apple TV app". The free edition, without Pro, is described there too.
