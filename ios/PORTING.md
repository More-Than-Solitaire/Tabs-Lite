# Porting the Android screens to SwiftUI

The iOS app is a native SwiftUI screen layer over the shared Kotlin code (the `:shared` KMP module). Each
Android screen has a SwiftUI counterpart that shows the same UI state and sends the same events, through a
Swift protocol named after its Kotlin ViewModel (`ios/SharedStubs/ViewModels.swift`). The app implements the
protocols with adapters over the Kotlin ViewModels; previews, UI tests and most screenshots run on
sample data (`-fakes`), with Kotlin's ViewModels or, for a few screens, Swift fakes (`ios/SharedStubs/Fakes`). `INTEGRATION.md` describes the binding.

It's the same app with the same features, laid out the iOS way rather than copying the Material layout:

| Android | iOS |
| --- | --- |
| Home screen pager (Favorites, Popular, Playlists) and its menu (`AboutDialog`) | A tab bar: Favorites, Popular, Playlists, Tuner, Search; the menu is the settings, in a sheet from the gear on each |
| `TabsSearchBar` at the top of several screens | `.searchable` with `.searchSuggestions` on the Search tab, search results and song versions |
| Long press to pick songs, then a top bar to add them to a playlist | Edit mode with multiple selection, and a bottom toolbar (in place of the tab bar, except beside a tab on an iPad) |
| Swipe to dismiss and drag handles in playlists | `onDelete` swipe actions and `EditButton` drag to reorder |
| Dialogs and bottom sheets | Sheets with detents, confirmation dialogs, alerts |
| Snackbar (`UserMessageSnackbarHost`) | A banner at the bottom (`.userMessage`), also announced to VoiceOver |
| Navigation lambdas wired in `RootNavHost.kt` | `Router` with a typed `Route` per Kotlin route, one `NavigationStack` per tab, wired in `RootView.swift` |

## Screens

Routes are in `ios/TabsLite/App/Router.swift`; each `Route` case names its Kotlin route. `RouteDestination`
(in `RootView.swift`) is the only place screens are built, as `RootNavHost.kt` is on Android, and screens
navigate only through `Router`.

| Android screen (route) | SwiftUI view | UI state fields used | Events | Status |
| --- | --- | --- | --- | --- |
| `HomeScreen` Favorites and Popular pages (`HomeRoute`) | `SongListScreen` (`Home/HomeScreens.swift`, `Common/SongFilter.swift`) | `HomeUiState.favorites` / `.popular` (`SongListUiState.songs`, `.sortBy`, `.sortOptions`, `.lastPlayed`, `.timesPlayed`, `.filter`), `selection` (`SongSelectionUiState.selectedEntryIds`, `checklist`, `isSelecting`), `importProgress`, `storageFull`, `userMessage` | `openFavoritesFilter`, `closeFavoritesFilter`, `setFavoritesFilterText`, `toggleFavoritesFilter`, `clearFavoritesFilter`, `onShown`, `sortFavorites`, `sortPopular`, `toggleSongSelected`, `clearSongSelection`, `createPlaylistForSelectedSongs`, `changeSelectedSongsPlaylists`, `addSelectedSongsToFavorites`, `removeSelectedSongs`, `removeFavorite` (swipe), `refreshPopular` (pull down), `onStorageFullTryAgain`, `onUserMessageShown` | Done |
| `HomeScreen` Playlists page (`PlaylistListView`, `SavedSearchListItem`) | `PlaylistsScreen`, `SavedSearchRow` (`Search/SavedSearch.swift`) | `playlistItems` (`PlaylistsItem`), `playlistQuery`, `playlistCount`, `savedSearchCount`, `playlistsSortBy`, `sharedPlaylistSyncIds`, `userMessage` with Undo | `searchPlaylists` (the filter, `FindField`), `sortPlaylists`, `createPlaylist`, `deletePlaylist` and `deleteSavedSearch` (swipe), `onUserMessageAction` | Done |
| `AboutDialog` (home menu) | `SettingsScreen` (a sheet, `Router.showingSettings`) | `fontStyle`, `isPlus`, `importProgress`, `isSignedIn`, `folderImport`, `askToRestoreSettings` | `setTextStyle`, `exportPlaylists`, `importPlaylists`, `confirmImport`, `cancelImport`, `scanFolder`, `importFolder`, `cancelFolderImport`, `onFolderImportClosed`, `sendFeedback` | Done. Leave a review and donate aren't included yet. |
| `FeedbackSheet` | `FeedbackSheet` | – | `sendFeedback(message, email)` | Done, without the screenshot Android attaches |
| `TabsSearchBar` (`TabSearchBarViewModel`) | `.tabSearch` modifier (`Common/TabSearch.swift`) | `query`, `kinds`, `tags`, `recent`, `hasPlayHistory`, `SearchSuggestionsUiState.tabs`, `.searches` | `onQueryChange`, `onKindToggled`, `onTagToggled`, `onRecentToggled` | Done. The filter row is above the suggestions, not the keyboard. |
| `SearchScreen` (`SearchRoute`, `SavedSearchRoute`), `SavedSearchHeader` | `SearchResultsScreen(purpose: .search)`, with the menu and dialogs of a saved search in `SavedSearchModifier` | `SearchUiState.query`, `results` (`SongSearchResult.song`, `typeCounts`, `firstType`), `selectedTypes`, `loadingState`, `allResultsLoaded`, `tags`, `recent`, `localResults`, `isLocal`, `saved`, `canSave`, `explainSavedSearches`, `isDeleted`, `keepPlayHistory`, `createTabOnWebUrl` | `onMoreSearchResultsNeeded`, `onRetry` (Try again after an error), `onTypeToggled`, `onSearchAllTypes`, `onTagRemoved`, `onRecentRemoved`, `changeTo`, `save`, `updateSaved`, `renameSaved`, `deleteSaved`, `onSavedSearchesExplained`, `removeFromHistory` (swipe or the menu), `clearPlayHistory`, `setKeepPlayHistory`; Write a tab for the query opens `Route.createTab(songQuery:)` | Done |
| `SearchScreen` (`ArtistSongsRoute`) | `SearchResultsScreen(purpose: .artist)` | as above | as above | Done |

| `SongVersionScreen` (`SongVersionRoute`) | `SongVersionScreen` | `SongVersionUiState.songName`, `typeCounts`, `selectedType`, `versions`, `loadingState` | `onTypeSelected`, `onRetry` | Done |
| `TabScreen` (`TabRoute`, `PlaylistEntryRoute`) | `TabScreen` (`Tab/TabScreen.swift`, with its parts in `TabDetails.swift`, `TabMoreMenu.swift`, `TabScreenSheets.swift` and `TabKeyboard.swift`), shared by `Route.tab` and `Route.playlistEntry` | `TabUiState.loadingState`, `tab`, `content`, `hasChords`, `transpose`, `isFavorite`, `songVersions`, `playlist` (`TabPlaylistUiState`), `myRating`, `canRate`, `myNote`, `leftoverNote`, `fontSizeSp`, `fontStyle`, `immersiveMode`, `pageTurnerMode`, `autoscroll` (`AutoscrollUiState.paused`, `sliderPosition`, `mode`, `followStatus`, `buttonOpacity`, `delayMs`), `chords` (`TabChordsUiState`), `chordDetails`, `playlistChecklist`, `chordSequence`, `userMessage`, `wantsMicrophone` | every `TabViewModel` event: transpose up/down/reset, `onReload`, `onChordClick`, `onChordDetailsDismiss`, autoscroll slider/button/mode, `onScreenHidden`, `onMicrophonePermissionResult`, `onFavoriteButtonClick`, `onRate`, `onSaveNote`, `onPlaylistsChanged`, `onZoom`/`onZoomFinished`, instrument/tuning/flats/notation/pin, simplify level and customization, `onExport`, `sendFeedback` | Done. Chord following moves the line of the chord being played to the reading line (`Tab/FollowChordsScroll.swift`); plain text outside `[tab]` moves a block at a time, since it wraps as one `Text`. While following, a tap on a chord or a line moves the position there (`onFollowPositionTapped`), and a long press on a line lists its chords to open, where Android's opens the chord pressed: a chord in a `Text` can't have a gesture of its own. |
| `CastBar` (`RootNavHost.kt`) | `CastBar` (`App/CastBar.swift`), the tab bar's accessory (under each tab's stack before iOS 26.1) | `CastBarUiState` | none |
| `CastPickerButton`, `CastPickerDialog` | `CastButton`, `CastPickerSheet` (`Cast/CastPicker.swift`), shown by `RootView` | `CastPickerUiState`, with `cast` as `session` | `opened`, `closed`, `onCodeChanged`, `connectWithCode`, `connect`, `stop` | Done, but not yet tried with a TV. Lists Google Cast TVs only (no Fire TV or Roku). Full edition only. |
| `TabRemote` (`TabScreen` while connected to a TV) | `TabRemoteView` (`Tab/TabRemoteView.swift`), with the Cast button (`CastButton`) in the tab's toolbar | `TabUiState.cast` as `castAvailable` and `castRemote` (`TabRemoteUiState`, with the TV's state flattened into it), `playlist`, `chords` | `onScreenShown`, `onCastStop`, `onCastRetry`, `onCastAutoscroll`, `onCastAutoscrollSpeed`, `onCastScrollPage`, `onCastSeek`, `onCastTranspose`, `onCastSimplify`, `onCastZoom`, `onUseFlatsToggled`, `onChordsPinnedToggled` | Done, but not yet tried with a TV. Full edition only. |
| `ChordModalBottomSheet`, `ChordPager`, `ChordDiagram`, `PianoKeyboard` | `ChordSheet`, `ChordDiagramView` (SwiftUI `Canvas`), `PianoKeyboardView` (`Tab/ChordViews.swift`) | `ChordDetailsUiState.chord`, `simplerChord`, `missingReported`, `variations` (`ChordVariation` with `ChordMarker.Note/Open/Muted/Bar`), `pianoVoicings`, `loadingState`; `TabChordsUiState.instrument`, `tuning`, `chordNotation` | `onInstrumentSelected`, `onTuningSelected`, `onUseFlatsToggled(from: .chordSheet)` | Done |
| `PinnedChords`, and `ChordRail` in landscape | `PinnedChordsStrip`, `ChordRail` (`Tab/ChordViews.swift`) | `TabChordsUiState.pinned`, `pinnedColumns`, `pinnedRows`, `pinnedVariations`, `pinnedPianoChords` | `onChordClick`, `onPinnedChordColumnsChange`, `onPinnedChordRowsChange`, `onChordsPinnedToggled` | Done |
| `SimplifyChordsSheet` | `SimplifyChordsSheet` (`Tab/TabSheets.swift`) | `SimplifyChordsUiState.level`, `customize`, `customization`, `isPlus`, `active` | `onSimplifyLevelChange`, `onSimplifyCustomizeToggled`, `onSimplifyQualityToggled`, `onSimplifyKeepBassToggled`, `onSimplifyKeepRepeatsToggled` | Done |
| `ChordSettingsMenu`, `InstrumentSelector` (`InstrumentTuningPicker`) | `ChordSettingsMenu` (`InstrumentTuningPickers`, `Common/InstrumentTuningPickers.swift`) | `TabChordsUiState` | as above, plus `onChordNotationChange`, `onChordsPinnedToggled` | Done |
| `TabSummary`, `TabDescription`, `TabRating`, `TabNote` | `TabHeader`, `VersionList` | `tab`, `versionGroups`, `versionMarks`, `myRating`, `canRate`, `myNote`, `leftoverNote` | `onRate`, `onSaveNote` | Done |
| `TabStatusRow` | `TabStatusRow` (`Tab/TabStatusRow.swift`); deleting the user's own private tab is in the menu's Edit tab submenu, rather than in the dialog about private tabs | `tab.status`, `isOwnTab`, `isAdmin`, `isSeenAsAdmin`, `isChangingStatus`, `isTabDeleted` | `onSubmitForReview`, `onPublish`, `onCancelReview`, `onDeleteTab` | Done |
| `TextAndLayoutSheet` | `TextAndLayoutSheet`, `TabColumns`, `SongFitter` | `songColumns`, `fitSongOnPage`, `songTooLongToFit`, `compactSpacing`, `fontStyle` | `onSongColumnsChange`, `onFitSongOnPageChange`, `onFitTextSize`, `onCompactSpacingChange`, `onFontStyleChange` | Done. Each column is the whole tab, further up. What's above the song is only in the first column, so if it's taller than the screen, the next column starts empty. The font is in the settings too. The Apple TV app only has compact spacing, as Android TV. |
| `KeyPicker` | `KeyPickerState`, `KeyChoiceLabel` (`Tab/KeyPicker.swift`), which the Apple TV app's settings panel uses too, and `KeyList` (`Tab/KeyList.swift`), a sheet or popover from the key in `TabHeader` | `keys`, `keyChoices` | `onKeyChosen` | Done |
| `ViewModeSheet` | A submenu of the tab's menu (`TabScreen.viewModeMenu`) | `viewMode`, `availableViewModes`, `autoscroll.shownDelayMs` | `onViewModeChange` | Done. As on Android TV, the Apple TV app has no picker. |
| `TabTransposeSection` | `TransposeBar` | `transpose`, `chords.simplify.active` | transpose events | Done |
| `AutoscrollFloatingActionButton` | `AutoscrollControls`, `AutoscrollDriver` (`Tab/Autoscroll.swift`) | `AutoscrollUiState` | autoscroll events | Done |
| `TabPlaylistNavigation` | `PlaylistNavigationBar` | `TabPlaylistUiState.title`, `nextEntryId`, `previousEntryId` | navigates to `Route.playlistEntry` | Done |
| `TabExportDialog`, `TabPdf` | Export menu with `fileExporter`; `UIKitTabPdfRenderer` | – | `onExport(format, exportFile)` | Export done. Importing a file into an open tab editor (`CreateTabViewModel.importFile`) isn't included (importing from Settings and the + menu is). |
| `EditTabChoiceDialog` | `NewVersionOrFixSheet` (`Create/FixLimitViews.swift`); an Edit tab submenu for the user's own tab | `fixLimit`, `canEditOwn` | navigates to `Route.createTabContent` | Done |
| `FixReminderCard` | `FixReminderCard` (`Create/FixLimitViews.swift`) | `CreateTabUiState.fixLimit` | `makeNewVersion(openReview)` | Done |
| `PageTurnerKeys`, `HardwareKeyEvents` | `.onKeyPress` on the tab screen | `pageTurnerMode` | `onAutoscrollButtonClick`, scrolling | Done (arrow, space and page keys, which Bluetooth page turners send) |
| `PlaylistScreen` (`PlaylistRoute`) | `PlaylistScreen` (`Playlist/PlaylistScreens.swift`) | `PlaylistUiState.title`, `description`, `list` (`SongListUiState`), `canReorder`, `isPlus`, `shareLink`, `isUpdatingShare`, `shareError`, `selection`, `userMessage` | `sort`, `openFilter`, `closeFilter`, `setFilterText`, `toggleFilter`, `clearFilter`, `onShown`, `titleChanged`, `descriptionChanged`, `moveEntry`, `entryRemoved`, `playlistDeleted`, `share`, `stopSharing`, `dismissShareError`, selection events, `onUserMessageShown` | Done |
| `SharePlaylistDialog` | `SharePlaylistSheet` | as above | `share`, `stopSharing` | Done |
| `SharedPlaylistScreen` (`SharedPlaylistRoute`, link `https://tabslite.com/playlist/{shareId}`) | `SharedPlaylistScreen` | `SharedPlaylistUiState.status` (`loading`, `notFound`, `error`, `loaded(SharedPlaylist.Snapshot)`), `list` (`SongListUiState`), `songDetails`, `hasMoreFilters`, `isSaving` | `retry`, `saveCopy`, `sort`, `openFilter`, `closeFilter`, `setFilterText`, `toggleFilter`, `clearFilter`, `onShown`, `downloadDetails` | Done |
| `SongPickerSheet` | `SongPickerSheet` (`Create/SongPickerSheet.swift`) | `CreateTabUiState.songPicker` (`SongPickerState.query`, `results`, `searchState`, `newSongName`, `newSongArtist`, `newSongGenre`, `artistMatch`, `revision`, `canPickNewSong`), `songName`, `artistName`, `songIsNew` | `songQueryUpdated`, `songPicked`, `newSongUpdated`, `newSongPicked` | Done. A new tab (`Route.createTab`, with an optional `songQuery`) opens the editor at once; the song row in its details opens the picker. |
| `CreateTabContentScreen` (`CreateTabContentRoute`), `CreateTabDetails`, `CreateTabReviewSheet`, `ChordPickerDialog`, `SignInToSubmitCard` | `CreateTabContentScreen`, `ReviewSheet`, `ChordPickerSheet`, `TuningChoiceSheet`, `SignInToSubmitCard` (`Create/CreateScreens.swift`, `ReviewSheet.swift`, `ChordPickerSheet.swift`) | `CreateTabUiState.mode`, `songName`, `artistName`, `songIsNew`, `canChangeSong`, `difficulty`, `tuning`, `capo`, `askForTuning`, `preview`, `fontStyle`, `submissionStatus`, `createdTabId`, `problems`, `canSubmit`, `isSignedIn`, `hasPendingFix`, `tabChangedSinceDraft`, `songLoadFailed`, `hasUnsavedChanges`, `content`, `versionDescription`, `summary` | `loadLatestVersion`, `retrySongDetails`, `difficultyUpdated`, `capoUpdated`, `versionDescriptionUpdated`, `summaryUpdated`, `tuningUpdated`, `tuningSheetClosed`, `submitTab` | Done. A segmented control picks the editor or the preview (Android's preview button). |
| `DocumentEditor` (`ChordTextField`, `StaffField`, `ChordMenuButton`, `EditorChordBar`, `SelectedChordBar`), `FretPad` (`TabStaffGrid`, `FretPad`), `StaffTuningSheet` | `DocumentEditorView`, `ChordTextEditor` (a TextKit 1 `UITextView` that lays the chord buttons out above the glyphs), `StaffTextEditor`, `TabStaffGrid`, `FretPadView`, `EditorChordBar`, `SelectedChordBar`, `StaffTuningSheet` (`Create/DocumentEditor.swift`, `ChordTextEditor.swift`, `StaffEditor.swift`, `EditorBars.swift`, `StaffTuningSheet.swift`) | `CreateTabUiState.editor: DocumentEditorState` (`content`, `selection`, `selectedChord`, `composition`, `focusRequest`, `fretPadOpen`, `staffAsText`, `revision`) | `IDocumentEditorActions` as `DocumentEditorActions`: `sectionTextChanged(sectionIndex, text, selection, composition)`, `textCopied`, `placeCursorAtEnd`, `addChordAtCursor`, `selectChord`, `deselectChord`, `renameChord`, `moveChord`, `removeChord`, `insertSectionHeader`, `insertTablature`, `staffCellTapped`, `fretPadKey`, `closeFretPad`, `editStaffAsText`, `deleteStaff`, `undo`, `redo` | Done. Shaking the phone, the three-finger swipe and ⌘Z use the editor's undo too (`EditorUndoManager`). A tap only moves the cursor, and chords are added at it from the bar; holding a chord opens its menu, which changes, nudges (the menu stays open, as on Android) or deletes it; headings are bold; staves are grids for the fret pad, which replaces the keyboard, or for the keys of a hardware keyboard, which hide it (`Create/FretKeys.swift`), or text via Edit as text. The composition is the text view's marked text; the view never overwrites its text while the keyboard is composing, and compares text rather than reading `revision`. |
| `TunerScreen` (`TunerRoute`), `NoteBubble`, `PitchTrail`, `StringChips`, `TunerSettingsSheet` | `TunerScreen` (Tuner tab, `Tuner/TunerScreens.swift`) | `TunerUiState.reading` (`TunerReading.hz`, `targetMidi`, `cents`, `stringIndex`, `inTune`), `trail`, `tuning`, `mode`, `selectedString`, `tunedStrings`, `a4Hz`, `hapticsEnabled`, `useFlats`, `notation`, `microphoneError` | `startListening`, `stopListening`, `setMode`, `selectString`, `playReferenceTone`, `setA4`, `setHapticsEnabled`, `onPermissionResult` | Done (haptics with `sensoryFeedback`) |
| `TuningPickerScreen` (`TuningPickerRoute`), `CustomTuningEditor` | `TuningPickerScreen`, `CustomTuningEditor` | `TuningPickerUiState.selected`, `customTunings`, `instrument`, `useFlats`, `isPlus` | `showInstrument`, `selectTuning`, `saveCustomTuning`, `deleteCustomTuning` (`showInstrumentList` isn't needed: the instrument is a menu) | Done |
| `AdvancedSettingsScreen` (`AdvancedSettingsRoute`) | `AdvancedSettingsScreen` (`Settings/AccountAndSettingsScreens.swift`) | `AdvancedSettingsUiState.appTheme`, `autoscrollMode`, `autoscrollButtonOpacity`, `immersiveMode`, `pageTurnerMode`, `isPlus`, `chordNotation` | `setAppTheme`, `setAutoscrollMode`, `setAutoscrollButtonOpacity`, `setImmersiveMode`, `setPageTurnerMode`, `setChordNotation` | Done |
| `AccountScreen` (`AccountRoute`) | `AccountScreen` | `AccountUiState.signedInEmail`, `isSignedIn`, `isPlus`, `plusExpiresAt`, `plusHasNoEndDate`, `hasStoreSubscription` (Android `hasPlaySubscription`), `plusPrice`, `purchaseFailed`, `nothingToRestore`, `linkState`, `emailLinkSentTo`, `needsEmailToFinishSignIn`, `isBusy`, `errorMessage` | `subscribe`, `restorePurchases` (new), `signInWithApple` (new), `signInWithGoogle`, `sendEmailLink`, `finishEmailSignIn`, `retryLink`, `signOut`, `deleteAccount`, `dismissError`, `sendFeedback` | Done. Sign in with Apple is added, as App Store rules require alongside Google sign-in. |
| `ui/common`: `SongListItem`, `TabTypeLabel`, `RatingIcon`/`ProportionallyFilledStar`, `RatingPicker`, `ProBadge`, `SortByDropdown`, `PlaylistChecklistDialog`, `TagsDialog`, `ManageTagsDialog`, `TagChips`, `CreatePlaylistDialog`, `PlaylistDropdown`, `UserMessageSnackbarHost`, `ErrorCard`, `InfoCard` | `SongRow`, `TabTypeLabel`, `RatingStars`, `RatingPicker`, `ProBadge`, `SortMenu`, `PlaylistChecklistSheet`, `TagsSheet` and `ManageTagsSheet` (`Common/Tags.swift`), `TagLabel` and `PickableTagChip` (`Common/TagChips.swift`), `CreatePlaylistSheet`, `.userMessage`, `ContentUnavailableView` (`Common/Components.swift`) | – | – | Done |
| `RemovePlaylistEntryConfirmationDialog`, `DeletePlaylistConfirmationDialog` | Swipe to delete (undo isn't needed on iOS lists), confirmation dialog for deleting a playlist | – | – | Done |
| `StorageFullBanner` | `StorageFullBanner` | `storageFull` | `onStorageFullTryAgain` | Done |

### Android only

- **Immersive mode** hides the status bar and home indicator while a tab is open, and the toolbars (which have Back and
  the menu) only while it autoscrolls. A tap on the tab shows them, and autoscroll's controls (otherwise only a faded pause button), for a moment.
- **Feedback screenshots**: Android attaches a screenshot of the screen to feedback. That isn't done on iOS.
- **Storage full**: iOS doesn't watch for full storage (`IosViewModels.home()` passes
  `StorageStatus.Available`), so `StorageFullBanner` never shows.

## Tabs Lite Pro

iOS gates the same features as Android, the same way, and nothing else. Every gated screen reads `isPlus` from its
UI state, and the fakes give each Pro setting its free value and ignore its changes without Pro, as the Kotlin
ViewModels do (`FakeStore.isPlus`, off by default; the `-pro` launch argument turns it on). `ProBadge` is
Android's: "Pro" with a star when the account has Pro, or a lock when it doesn't. Pro is **$8.99 a year or $0.99 a month**:
the account screen shows `plus_action_subscribe` ("Subscribe for %1$@ / year") and `plus_action_subscribe_monthly` with
StoreKit's prices, as Android does with Play's, and `FakeStoreBilling` returns those.

| Pro feature | Where | Without Pro (Android and iOS) |
| --- | --- | --- |
| Playlist sync between devices | `PlaylistSyncer` (data layer) | Playlists stay on the device; no UI gate |
| Sharing playlists with a link | Playlist screen, Share | Share opens the Pro screen; sharing (and the link, Stop sharing) needs Pro |
| Page turner / foot pedal | Advanced settings, tab screen | On by default; Page down and Line down are locked, with a Pro badge and Get Pro. Pressing the pedal on the tab screen says it's a Pro feature, with Get Pro and Turn off buttons, unless it's Off |
| Tuner reference pitch (A4) | Tuner settings | Locked at 440 Hz: lock icon, disabled, Get Pro instead of Reset |
| Pro tuner tunings and instruments (7-string, mandolin, violin, viola, cello, alternate tunings), custom tunings | Tuning picker | Lock icon; picking one or creating a custom tuning opens the Pro screen; Get Pro button; a saved one falls back to a free tuning |
| Chord diagrams for 7-string guitar and tenor banjo, and in alternate tunings | Chord settings menu (tab menu, chord sheet) | Marked Pro (star or lock); picking one opens the Pro screen; a saved one falls back to guitar / standard |
| Customizing what simplified chords keep | Simplify sheet | The switch works, the options are disabled and show the slider level's choices, with Get Pro |
| Priority support | Account screen | Contact support (the feedback form, or an email) shows for Pro accounts only |

## Deep links

`Router.route(for:)` handles the links Android registers: `https://tabslite.com/tab/{tabId}` (bare numeric
IDs get the `7567-` prefix, as `TabLink.normalizeTabId` does) and `https://tabslite.com/playlist/{shareId}`,
through `onOpenURL` and `NSUserActivityTypeBrowsingWeb`. Universal Links need the Associated Domains
entitlement (`applinks:tabslite.com`, set in `project.yml`) and an `apple-app-site-association` file on the
website; see `INTEGRATION.md`. A `tabslite://` scheme opens any screen, which CI uses for screenshots.

Android also navigates to the account screen when a sign-in email link is opened
(`AccountRepository.emailLinkNeedsAccountScreen`, then `accountScreenOpenedForEmailLink()` so it opens once per
link). On iOS the email link is a Universal Link to the Firebase auth domain; `SignInLinks` finishes the
sign-in and opens the account screen (`Router.openAccount`).

## Strings and translations

`ios/TabsLite/Resources/Localizable.xcstrings` is a String Catalog generated from the Android strings by
`node ios/scripts/generate-strings.mjs`. Its keys are the Android string names, so a string means the same on
both platforms and has one translation. The script converts format specifiers (`%1$s` to `%1$@`, `%d` to
`%lld`), unescapes Android quoting, drops `<annotation>` tags, keeps each string's `translation_description`
as the catalog comment, and copies in every `values-xx/strings.xml` translation (Italian so far). Strings only
iOS needs are in `ios/scripts/ios-strings.json`, with keys starting `ios_`. CI fails if the catalog is out of
date with `strings.xml`.

Swift code reads strings with `L.s("key")` / `L.s("key", args...)` (`App/Strings.swift`), not `Text("literal")`,
so Xcode doesn't extract English text as keys.

**Crowdin.** Crowdin keeps syncing `app/src/main/res/values/strings.xml` and the `values-xx` folders as today;
re-running the script after a Crowdin pull brings the translations into the catalog, so nothing changes in
`crowdin.yml` for the shared strings. For the `ios_` strings, either add `ios/scripts/ios-strings.json` to
`crowdin.yml` as a JSON source (`/ios/scripts/ios-strings.json` → `/ios/scripts/ios-strings.%two_letters_code%.json`,
which the script would then read), or move them into `strings.xml` under their `ios_` names, which is simpler and
the Android app would ignore. Crowdin can also sync `.xcstrings` files directly, but then the same strings
would be translated twice, so it shouldn't.

## Accessibility and appearance

Text uses Dynamic Type (`UIFontMetrics` scales the tab's own font size), the app follows the system light or
dark mode unless the theme setting forces one (`ThemeSelection.colorScheme`), the accent colour is the Android
theme's primary colour in light and dark variants, chords and links in tabs are VoiceOver links, chord diagrams
and the tuner describe themselves to VoiceOver, and transient messages are announced.

The app icon is the Android launcher icon (the guitar from `ic_launcher_foreground.xml` on
`@color/ic_launcher_background`), rendered at 1024 px by `ios/scripts/render-app-icon.ps1` with dark and tinted
variants for the iOS 18 home screen. Run the script again if the Android icon changes.
