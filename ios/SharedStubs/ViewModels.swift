// What each screen needs from its ViewModel: one UI state plus the Kotlin ViewModel's events. Event names and
// argument labels are the Kotlin function and parameter names, so an adapter over the Kotlin ViewModel only
// forwards calls (see INTEGRATION.md). Screens depend only on these protocols.
import Foundation
import Observation

/// `ui.search.TabSearchBarViewModel`: the search field with its suggestions
public protocol TabSearchBarViewModeling: AnyObject, Observable {
    /// The text in the search field (Compose state on Android, so typing never lags)
    var query: String { get }
    var suggestions: SearchSuggestionsUiState { get }
    func onQueryChange(newQuery: String)
    /// The user opened the search field, with whatever it already has
    func onOpened()
    /// The kinds of tab searches look for
    var kinds: Set<TabType> { get }
    /// Adds a kind to the ones searches look for, or leaves it out
    func onKindToggled(kind: TabType)
    /// The user's tags to search by
    var tags: SearchTagsUiState { get }
    /// Searches only the songs with the tag too, or no longer
    func onTagToggled(tagId: Int)
    /// Whether only tabs that were opened or played on this device are searched, or nil for any tab
    var recent: Recent? { get }
    /// Whether any tab was opened, so there's something to look for in the play history
    var hasPlayHistory: Bool { get }
    /// Searches only the recent tabs, or any again if that's what was picked
    func onRecentToggled(recent: Recent)
    /// The user typed search syntax with a button, for the usage metrics
    func onTextButtonUsed(button: SearchTextButton)
}

/// `ui.home.HomeViewModel`: Favorites, Popular, playlists, and the settings the home menu changes
public protocol HomeViewModeling: AnyObject, Observable {
    var state: HomeUiState { get }
    var tabSearchBarViewModel: any TabSearchBarViewModeling { get }

    func onStorageFullTryAgain()
    func setAppTheme(theme: ThemeSelection)
    func setTextStyle(style: FontStyle)
    /// The lists came on screen, so Favorites can be sorted by the latest plays if they weren't for hours
    func onShown()
    func sortFavorites(sortBy: SortBy)
    /// Start filtering Favorites, with nothing picked (`SongListUiState.filter`)
    func openFavoritesFilter()
    func closeFavoritesFilter()
    func setFavoritesFilterText(text: String)
    /// Pick a value to filter Favorites by, or unpick it
    func toggleFavoritesFilter(value: FilterValue)
    /// Unpick every value and empty the text, leaving the filter open
    func clearFavoritesFilter()
    /// The user typed search syntax in the filter with a button, for the usage metrics
    func onFavoritesTextButtonUsed(button: SearchTextButton)
    func sortPopular(sortBy: SortBy)
    func sortPlaylists(sortBy: PlaylistsSortBy)
    /// Show only the playlists and saved searches with every word of `query`; all of them if it's blank
    func searchPlaylists(query: String)
    func createPlaylist(title: String, description: String)
    func deletePlaylist(playlistId: Int)
    /// Delete a saved search, which `HomeUiState.userMessage` then offers to undo
    func deleteSavedSearch(id: Int)
    func removeFavorite(entry: PlaylistEntry)
    /// Fetch the Popular list again, until it's done; a failure is shown in `HomeUiState.userMessage`
    func refreshPopular() async
    /// Fetch more songs for the end of Popular (`SongListUiState.more`), also after that failed
    func loadMorePopular()
    func toggleSongSelected(entryId: Int)
    func clearSongSelection()
    func createPlaylistForSelectedSongs(title: String, description: String)
    func changeSelectedSongsPlaylists(add: [Playlist], remove: [Playlist])
    func changeSelectedSongsTags(change: TagChange)
    func addSelectedSongsToFavorites()
    /// Remove the picked songs from the list they're in; ask first
    func removeSelectedSongs()
    /// Write the backup, with the settings if `includeSettings`, to a file the user picked
    func exportPlaylists(destinationFile: URL, includeSettings: Bool)
    /// Import a backup, or first ask whether to restore its settings if it has any (`HomeUiState.askToRestoreSettings`)
    func importPlaylists(sourceFile: URL)
    /// Look for tab files in a folder the user picked; `HomeUiState.folderImport` then asks them to confirm
    func scanFolder(folder: URL)
    /// Import the files `scanFolder` found, as private tabs in a new playlist
    func importFolder()
    /// End the import of a folder after the file it's on, keeping what's imported
    func cancelFolderImport()
    /// The user closed what `HomeUiState.folderImport` said, before or after an import
    func onFolderImportClosed()
    /// Import the backup waiting for the answer to `askToRestoreSettings`
    func confirmImport(restoreSettings: Bool)
    /// Import nothing from it
    func cancelImport()
    /// iOS can't attach a screenshot, so there's no screenshot argument
    func sendFeedback(message: String, email: String?)
    func onUserMessageShown()
    /// Does what the message's button says
    func onUserMessageAction(action: UserMessage.Action)
}

/// `ui.search.SearchViewModel`, for search results, an artist's songs, and picking a song for a new tab
public protocol SearchViewModeling: AnyObject, Observable {
    var state: SearchUiState { get }
    var tabSearchBarViewModel: any TabSearchBarViewModeling { get }
    func onMoreSearchResultsNeeded()
    /// Tries again to fetch the page that failed. `onMoreSearchResultsNeeded` does nothing after an error.
    func onRetry()
    func onTypeToggled(type: TabType)
    /// Searches again for every kind of tab, for this search only: the saved kinds stay what the user picked
    func onSearchAllTypes()
    /// Searches for songs without the tag too
    func onTagRemoved(tagId: Int)
    /// Searches for songs that weren't opened or played here too
    func onRecentRemoved()
    /// Looks for something else here, which a saved search does with what its search field is asked for
    func changeTo(definition: SearchDefinition)
    /// Whether `definition` is only the artist whose songs are listed, which the ID finds more accurately than the name
    func isThisArtist(definition: SearchDefinition) -> Bool
    /// Lists the artist's songs again, of the kinds the user has picked since
    func searchArtistAgain()
    /// Saves this search under a name, which it then is
    func save(name: String)
    /// Has the saved search look for what's shown from now on
    func updateSaved()
    func renameSaved(name: String)
    /// Deletes the saved search, after which `SearchUiState.isDeleted` is set and the Playlists page offers to undo it
    func deleteSaved()
    /// What saved searches are has been explained
    func onSavedSearchesExplained()
    /// Forgets that the song in the results was opened or played
    func removeFromHistory(tab: Tab)
    func setKeepPlayHistory(keep: Bool)
    /// Sends the user's feedback; does nothing if `message` is blank
    func sendFeedback(message: String, email: String?)
    func onUserMessageShown()
}

public extension HomeViewModeling {
    /// Fetches more of Popular when one of its last songs is one of `visibleIds`, the playlist entries on screen. Not after an
    /// error, which waits for Try again.
    func loadMorePopular(ifNearEndOf visibleIds: Set<Int>) {
        guard let more = state.popular.more, more.loadsAtEnd, more.loadingState == .notStarted else { return }
        if state.popular.songs.suffix(10).contains(where: { visibleIds.contains($0.entry.entryId) }) { loadMorePopular() }
    }
}

public extension SearchViewModeling {
    /// Fetches the next page when the last result is one of `visibleIds`, the results on screen. Not after an error, which
    /// waits for Try again.
    func loadMore(ifAtEndOf visibleIds: Set<String>) {
        guard !state.allResultsLoaded else { return }
        switch state.loadingState {
        case .loading, .error: return
        case .notStarted, .success: break
        }
        let last = state.isLocal ? state.localResults.last?.id : state.results.last?.id
        let atEnd = last.map(visibleIds.contains) ?? true
        if atEnd { onMoreSearchResultsNeeded() }
    }
}

/// `ui.search.SongVersionViewModel`
public protocol SongVersionViewModeling: AnyObject, Observable {
    var state: SongVersionUiState { get }
    var tabSearchBarViewModel: any TabSearchBarViewModeling { get }
    func onTypeSelected(type: TabType)
    /// Fetch the versions again, after an error
    func onRetry()
}

/// `ui.common.SponsorNoticeViewModel`
public protocol SponsorNoticeViewModeling: AnyObject, Observable {
    var state: SponsorNoticeUiState { get }
    /// Closes the dialog and thanks everyone it names
    func onThank()
    /// Closes the dialog without thanking anyone
    func onDismiss()
}

/// `ui.cast.CastBarViewModel`
public protocol CastBarViewModeling: AnyObject, Observable {
    var state: CastBarUiState { get }
}

/// `ui.cast.CastPickerViewModel`
public protocol CastPickerViewModeling: AnyObject, Observable {
    var state: CastPickerUiState { get }
    /// The picker opened: search for TVs, and start with an empty code
    func opened()
    /// The picker closed: stop searching
    func closed()
    func onCodeChanged(code: String)
    func connectWithCode()
    func connect(deviceId: String)
    func stop()
}

/// `ui.tab.TabViewModel`, shared by `TabRoute` and `PlaylistEntryRoute`
public protocol TabViewModeling: AnyObject, Observable {
    var state: TabUiState { get }

    func onExport(format: TabFileFormat, exportFile: URL)
    func sendFeedback(message: String, email: String?)
    func onUserMessageShown()
    func onTransposeResetClick()
    func onTransposeUpClick()
    func onTransposeDownClick()
    /// Transposes the tab to `steps` half steps from how it's written, as a `KeyChoice` says
    func onKeyChosen(steps: Int)
    func onReload()
    /// The version menu opened, so the song's versions of every kind are needed
    func onVersionsOpened()
    /// Opens the chord sheet, which can switch to `original` if `chord` is simplified (`TabSpan.Kind.chord`)
    func onChordClick(chord: String, original: String?)
    func onChordDetailsOriginalChange(showOriginal: Bool)
    func onChordDetailsDismiss()
    func onAutoscrollSliderValueChange(newValue: Double)
    func onAutoscrollSliderValueChangeFinished()
    func onAutoscrollButtonClick()
    /// The screen is the one the user looks at, until `onScreenHidden`: only that one shows its tab on a TV
    func onScreenShown()
    func onScreenHidden()
    // the remote, while connected to a TV
    func onCastStop()
    func onCastRetry()
    func onCastAutoscroll(running: Bool)
    func onCastAutoscrollSpeed(speed: Double)
    func onCastScrollPage(forward: Bool)
    /// The user scrolled the phone's tab to the content `position`, `percent` (0...1) of the way through; the TV follows
    func onCastScrolledTo(position: Double, percent: Double)
    func onCastTranspose(halfSteps: Int)
    func onCastSimplify(enabled: Bool)
    /// Simplifies the TV's chords to `level`; `SimplifyChordsUiState.originalLevel` shows them as written
    func onCastSimplifyLevel(level: Int)
    /// Picks timed autoscroll on the TV or Smart Scroll on this phone, carrying on in the new one if it was running
    func onCastAutoscrollModeChange(mode: AutoscrollMode)
    func onCastZoom(bigger: Bool)
    func onAutoscrollModeChange(mode: AutoscrollMode)
    func onMicrophonePermissionResult(granted: Bool)
    /// Follow the chords through the microphone (only once its permission is granted); restarts if it's listening
    func startListening()
    func stopListening()
    func onFollowPositionSet(eventIndex: Int)
    /// The player tapped a chord of `TabUiState.chordSequence`, or near it, to say they're there
    func onFollowPositionTapped(eventIndex: Int, precision: SeekPrecision)
    /// Tells chord following the last chord on screen (nil if unknown), which it won't move past
    func onFollowVisibleRangeChanged(lastVisibleEventIndex: Int?)
    /// The user tapped the button of a message that had `UserMessage.action`
    func onUserMessageAction(action: UserMessage.Action)
    /// A page turner was pressed while `TabUiState.pageTurnerNeedsPro`: says it's a Pro feature
    func onPageTurnerNeedsPro()
    /// While calibrating chord following: the player moved on to the next chord
    func onCalibrationNext()
    /// The player has played enough: works out the calibration, then reports how it went in a message
    func onCalibrationDone()
    /// Stops calibrating without changing anything
    func onCalibrationCancel()
    func onFavoriteButtonClick()
    /// Rates the tab; signed out, `TabUiState.signInPrompt` asks to sign in first
    func onRate(stars: Int)
    /// The popup asking to sign in closed
    func onSignInPromptClosed()
    /// Saves the user's note; signed out, on this device, and `TabUiState.signInPrompt` offers to sign in to sync it
    func onSaveNote(text: String)
    /// Keeps notes written signed out on this device without asking again
    func onSaveNotesOnDevice()
    /// Deletes the note that's only on this device (`TabUiState.leftoverNote`)
    func onDeleteLeftoverNote()
    /// Submits the user's own private or declined tab for review
    func onSubmitForReview()
    /// Publishes the admin's own private or pending tab without review; if that fails, it waits for one
    func onPublish()
    /// Deletes the user's own private tab for good; `TabUiState.isTabDeleted` is set once it's gone
    func onDeleteTab()
    /// Makes the user's own pending or declined tab private
    func onCancelReview()
    /// The card with the moderators' answer (`TabUiState.reviewCard`) is on the screen
    func onReviewCardShown()
    /// The user closed the card about an approval
    func onDismissReviewCard()
    /// The user threw away their declined fix to this tab
    func onDiscardDeclinedFix()
    /// Loads the user's note again, after it failed to load
    func onRetryNote()
    func onPlaylistsChanged(add: [Playlist], remove: [Playlist])
    /// The screen goes on as the playlist entry `TabUiState.openPlaylistEntry`
    func onPlaylistEntryOpened()
    func onTagsChanged(change: TagChange)
    func onCreatePlaylist(title: String, description: String)
    func onZoom(zoomFactor: Double)
    func onZoomFinished()
    /// Puts the text back to its default size, and saves that
    func onZoomReset()
    /// A keyboard shortcut changed the autoscroll speed a step, here or on the TV that shows this tab; it's saved too
    func onKeyboardSpeedStep(faster: Bool)
    func onFontStyleChange(style: FontStyle)
    /// Shows every tab in `columns`, where there's room
    func onSongColumnsChange(columns: SongColumns)
    /// Sizes every song to fit on the page, or shows each at the size saved for it. Zooming turns it off.
    func onFitSongOnPageChange(fit: Bool)
    /// The size, in sp, at which the whole song fits on the page, or nil if it doesn't at any
    func onFitTextSize(fontSizeSp: Double?)
    /// Shows every tab with less space between its lines and sections, or the usual space
    func onCompactSpacingChange(compact: Bool)
    /// Shows every tab in `mode`, as far as it has something to show in it
    func onViewModeChange(mode: TabViewMode)
    func onInstrumentSelected(instrument: Instrument)
    func onTuningSelected(tuning: ChordTuning)
    func onUseFlatsToggled(useFlats: Bool, from: UseFlatsToggleLocation)
    func onChordNotationChange(notation: ChordNotation)
    /// Pin or unpin the chords in `landscape` or portrait, which each remember their own choice
    func onChordsPinnedToggled(pinChords: Bool, landscape: Bool)
    func onPinnedChordColumnsChange(columns: Int)
    /// Makes the pinned chords `rows` rows tall in portrait, in every tab
    func onPinnedChordRowsChange(rows: Int)
    func onSimplifyOpened()
    func onSimplifyLevelChange(level: Int)
    func onSimplifyCustomizeToggled(customize: Bool)
    func onSimplifyQualityToggled(quality: ChordQuality, keep: Bool)
    func onSimplifyKeepBassToggled(keep: Bool)
    func onSimplifyKeepRepeatsToggled(keep: Bool)
}

extension TabViewModeling {
    /// Opens the chord sheet for a chord with nothing to switch to, such as a pinned one
    public func onChordClick(chord: String) { onChordClick(chord: chord, original: nil) }
}

/// Sorting and filtering the songs of the playlist that's open, the user's own or a shared one, on both ViewModels
public protocol PlaylistSongsViewModeling: AnyObject, Observable {
    /// The playlist's songs as they're shown
    var songList: SongListUiState { get }
    /// Show the songs in another order while this screen is open, leaving the playlist's own order as it is
    func sort(sortBy: SortBy)
    /// The screen came to the front, which may sort the songs by later plays
    func onShown()
    /// Start filtering the songs, with nothing picked (`PlaylistUiState.list.filter`)
    func openFilter()
    func closeFilter()
    func setFilterText(text: String)
    /// Pick a value to filter the songs by, or unpick it
    func toggleFilter(value: FilterValue)
    /// Unpick every value and empty the text, leaving the filter open
    func clearFilter()
    /// The user typed search syntax in the filter with a button, for the usage metrics
    func onFilterTextButtonUsed(button: SearchTextButton)
}

/// `ui.playlist.PlaylistViewModel`
public protocol PlaylistViewModeling: PlaylistSongsViewModeling {
    var state: PlaylistUiState { get }
    func share(onShared: @escaping (_ link: String) -> Void)
    func stopSharing()
    func dismissShareError()
    /// Export the playlist to a file the user picked for the song list, or for the others a folder, where a new one is made
    func export(format: PlaylistExportFormat, destination: URL)
    /// End the export after the song it's on, keeping the files written
    func cancelExport()
    /// The user closed the export's result
    func onExportClosed()
    /// Move the song in entry `entryId` to just after the one in `targetEntryId` if `after`, otherwise just before it.
    /// By entry IDs, so it's right even before the state shows an earlier move or a sync.
    func moveEntry(entryId: Int, targetEntryId: Int, after: Bool)
    func entryRemoved(entry: PlaylistEntry)
    /// Remove a song without having asked, which a message then offers to undo
    func removeSong(entry: PlaylistEntry)
    /// Do what the message's button says
    func onUserMessageAction(action: UserMessage.Action)
    func playlistDeleted()
    func descriptionChanged(newDescription: String)
    func titleChanged(newTitle: String)
    func toggleSongSelected(entryId: Int)
    func clearSongSelection()
    func createPlaylistForSelectedSongs(title: String, description: String)
    func changeSelectedSongsPlaylists(add: [Playlist], remove: [Playlist])
    func changeSelectedSongsTags(change: TagChange)
    func addSelectedSongsToFavorites()
    /// Remove the picked songs from the list they're in; ask first
    func removeSelectedSongs()
    func onUserMessageShown()
    /// Make a new invite link to the playlist (Pro); each call makes another
    func invite(onInvited: @escaping (_ link: String) -> Void)
    /// Load who the playlist is shared with
    func loadPeople()
    /// Ask before removing the person with `uid`, checking for invite links that still work: `state.confirmingRemoval`
    func askToRemoveMember(uid: String)
    /// Don't remove the person asked about
    func onRemoveMemberDismissed()
    /// Remove the person asked about, doing `links` with the invite links that still work; `onNewLink` gets the new one, if
    /// they're replaced
    func onRemoveMemberConfirmed(links: InviteLinksChoice, onNewLink: @escaping (_ link: String) -> Void)
}

/// `ui.common.JoinViewModel`: joining a private tab or playlist with the invite from its link
public protocol JoinViewModeling: AnyObject, Observable {
    var state: JoinUiState { get }
    func onNameChange(name: String)
    func join()
}

/// `ui.common.TabSharingViewModel`: a private tab's invite links, and who has access to it
public protocol TabSharingViewModeling: AnyObject, Observable {
    var state: TabSharingUiState { get }
    /// Make a new invite link (Pro); each call makes another
    func createInvite(onCreated: @escaping (_ link: String) -> Void)
    /// Load who has access, for the tab's author
    func loadPeople()
    /// Ask before removing the person with `uid`, checking for invite links that still work: `state.confirmingRemoval`
    func askToRemovePerson(uid: String)
    /// Don't remove the person asked about
    func onRemovePersonDismissed()
    /// Remove the person asked about, doing `links` with the invite links that still work; `onNewLink` gets the new one, if
    /// they're replaced
    func onRemovePersonConfirmed(links: InviteLinksChoice, onNewLink: @escaping (_ link: String) -> Void)
    /// Stop having access to a tab someone else shared with the user
    func leave()
    func onMessageShown()
}

/// `ui.playlist.SharedPlaylistViewModel`
public protocol SharedPlaylistViewModeling: PlaylistSongsViewModeling {
    var state: SharedPlaylistUiState { get }
    func retry()
    /// Download the songs' tabs, for the filters that need them or after it failed
    func downloadDetails()
    func saveCopy(onSaved: @escaping (_ playlistId: Int) -> Void)
    func onUserMessageShown()
}

/// `ui.create.FretPadKey`: a key on the fret pad
public enum FretPadKey: Hashable, Sendable {
    case digit(Int)
    case symbol(Character)
    case clear, left, right, up, down, insertColumn, deleteColumn, bar
}

/// `ui.create.IDocumentEditorActions`: what the visual tab editor can do to the content. Offsets are UTF-16.
public protocol DocumentEditorActions: AnyObject {
    /// The text field showing the section at `sectionIndex` changed: its text, or just where the cursor is, and the
    /// text the keyboard is composing
    func sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?)
    /// The text last selected was copied or cut (called just before or after); pasting it brings its chords back
    func textCopied()
    /// Put the cursor at the end of the content, as when the empty space below it is tapped
    func placeCursorAtEnd()
    /// Put a chord above the character after the cursor, or in a row after the chord before it if no words are between
    func addChordAtCursor(name: String)
    /// Select a chord for the bar to change, once the cursor is at it
    func selectChord(line: Int, chordIndex: Int)
    /// Leave the cursor where it is, but with no chord selected
    func deselectChord()
    func renameChord(line: Int, chordIndex: Int, name: String)
    func moveChord(line: Int, chordIndex: Int, delta: Int)
    /// Move a chord above the character at `position`, which can be on another line; nothing moves if that isn't a line of text
    func moveChordTo(line: Int, chordIndex: Int, to position: DocPosition)
    func removeChord(line: Int, chordIndex: Int)
    /// Start a new section such as `[Chorus]` at the cursor
    func insertSectionHeader(name: String)
    /// Add an empty staff of tablature below the line with the cursor, once a tuning is chosen
    func insertTablature()
    /// A cell of the staff at `sectionIndex` was tapped: `line` of the staff, `column` characters in
    func staffCellTapped(sectionIndex: Int, line: Int, column: Int)
    func fretPadKey(key: FretPadKey)
    func closeFretPad()
    /// Type in the staff at `sectionIndex` as plain text instead of with the fret pad
    func editStaffAsText(sectionIndex: Int)
    func deleteStaff(sectionIndex: Int)
    /// Rename the strings of the staff at `sectionIndex` for an instrument and `tuning` (nil for drums). With `wholeTab`,
    /// every staff's, and the tab's type and tuning change too
    func changeStaffTuning(sectionIndex: Int, kind: NewTabKind, tuning: TabTuning?, wholeTab: Bool)
    /// Put the content and cursor back to before the last edit
    func undo()
    /// Make the edit undone last again
    func redo()
}

/// `ui.create.CreateTabViewModel`: its `CreateTabActions` (the details and submitting) and
/// `IDocumentEditorActions` (the visual editor)
public protocol CreateTabViewModeling: DocumentEditorActions, Observable {
    var state: CreateTabUiState { get }
    /// Close the card that offers the guide to writing tabs, for good
    func dismissTabGuideCard()
    /// Turn a fix into a public new version with the same changes; `newVersionOf` then says where. Without `openReview`
    /// it goes on in the editor, as an ordinary new version if nothing was changed yet.
    func makeNewVersion(openReview: Bool)
    /// Try again to load the tab being changed, after `TabLoad.failed`
    func retryTabLoad()
    /// Try again to load the song's name and artist, after `songLoadFailed`
    func retrySongDetails()
    /// Replace the draft with the tab as it is now; ignored unless `tabChangedSinceDraft`
    func loadLatestVersion()
    func difficultyUpdated(difficulty: TabDifficulty)
    /// What a new tab or version is; ignored for a fix or a change to the user's own tab
    func kindUpdated(kind: NewTabKind)
    func capoUpdated(capo: Int)
    func versionDescriptionUpdated(versionDescription: String)
    func summaryUpdated(summary: String)
    /// Keep a new tab to the user (private), or submit it for review so everyone can find it
    func keepPrivateUpdated(keepPrivate: Bool)
    func tuningUpdated(tuning: TabTuning)
    func tuningSheetClosed()
    /// What's typed in the song picker's search field changed; songs are searched for once the typing pauses
    func songQueryUpdated(query: String)
    /// Write the tab for `song`, one the song picker found
    func songPicked(song: SongChoice)
    /// The song picker's new song fields changed; the artist is looked up once the typing pauses
    func newSongUpdated(songName: String, artistName: String, genre: SongGenre)
    /// Write the tab for the new song described in the song picker. Nothing is added until the tab is submitted.
    func newSongPicked()
    func submitTab()
    /// Save what's written as a draft; `draftSaved` then says the screen can close
    func saveDraft()
    /// Save changes as a draft in case iOS ends the app in the background; leaving still asks about them
    func keepDraftInBackground()
    /// Save what's written, if anything is, without closing the screen: called before leaving to sign in
    func keepDraftForSignIn()
    /// Save what's written as a draft, if anything is, and say so, leaving the screen open
    func saveDraftInPlace()
    /// Forget what's written as the screen closes, and the draft it was saved in, if any
    func discardDraft()
    func onUserMessageShown()
    func onUserMessageAction(action: UserMessage.Action)
}

/// `ui.tuner.TunerViewModel`
public protocol TunerViewModeling: AnyObject, Observable {
    var state: TunerUiState { get }
    func startListening()
    func stopListening()
    func setMode(newMode: TunerMode)
    func selectString(index: Int)
    func playReferenceTone(stringIndex: Int?)
    func selectFavorite(tuning: Tuning)
    func setA4(hz: Double)
    func setHapticsEnabled(enabled: Bool)
    func onPermissionResult(granted: Bool)
}

/// `ui.tuner.TuningPickerViewModel`
public protocol TuningPickerViewModeling: AnyObject, Observable {
    var state: TuningPickerUiState { get }
    func showInstrument(instrument: TunerInstrument)
    func selectTuning(tuning: Tuning)
    func toggleFavorite(tuning: Tuning)
    func saveCustomTuning(tuning: Tuning)
    func deleteCustomTuning(tuning: Tuning)
    func onUserMessageShown()
    func onUserMessageAction(action: UserMessage.Action)
}

/// `ui.settings.AdvancedSettingsViewModel`
public protocol AdvancedSettingsViewModeling: AnyObject, Observable {
    var state: AdvancedSettingsUiState { get }
    func setAppTheme(theme: ThemeSelection)
    /// Signed out, turning Smart Scroll on asks to sign in first (`AdvancedSettingsUiState.asksToSignIn`)
    func setAutoscrollMode(mode: AutoscrollMode)
    /// The popup asking to sign in closed
    func onSignInPromptClosed()
    func setAutoscrollButtonOpacity(opacity: Double)
    func setImmersiveMode(mode: ImmersiveMode)
    func setPageTurnerMode(mode: PageTurnerMode)
    func setChordNotation(notation: ChordNotation)
    func setAdminMode(on: Bool)
    /// Turns the emails about moderators' answers on or off
    func setReviewEmails(on: Bool)
    /// The user was told that the review emails couldn't be changed
    func onReviewEmailsFailureShown()
    func setKeepPlayHistory(on: Bool)
    /// Forgets every tab that was opened and played
    func clearPlayHistory()
}

/// `ui.review.ReviewResponsesViewModel`: the list of what moderators answered
public protocol ReviewResponsesViewModeling: AnyObject, Observable {
    var state: ReviewResponsesUiState { get }
}

/// `ui.drafts.DraftsViewModel`: the list of the user's unfinished tabs
public protocol DraftsViewModeling: AnyObject, Observable {
    var state: DraftsUiState { get }
    /// Deletes the draft saved under `editor`, and offers to undo it
    func delete(editor: String)
    func onUserMessageShown()
    func onUserMessageAction(action: UserMessage.Action)
}

/// The ways to sign in, which the account screen and the popup that asks to sign in share
public protocol SigningIn: AnyObject, Observable {
    func signInWithApple(idToken: String, rawNonce: String)
    /// Apple's sheet closed without signing in, with its error `code`, or nil if the user cancelled
    func onAppleSignInFailed(code: String?)
    func signInWithGoogle()
    func signInWithPasskey()
    /// Emails a sign-in link
    func sendEmailLink(email: String)
}

/// `ui.account.SignInPromptViewModel`: the popup that asks to sign in for what was just tapped
public protocol SignInPromptViewModeling: SigningIn {
    var state: SignInPromptUiState { get }
    /// The popup closed: what the user was doing is dropped, unless they signed in or can with the link emailed to them
    func onDismiss()
}

/// `ui.account.AccountViewModel`, with Sign in with Apple and StoreKit in place of Play Billing
public protocol AccountViewModeling: SigningIn {
    var state: AccountUiState { get }
    /// Buy Pro with StoreKit, paid monthly or yearly (`subscribe(activity, plan)` on Android)
    func subscribe(monthly: Bool)
    /// Look for a subscription bought before with this App Store account
    func restorePurchases()
    /// Add a passkey of this device to the account
    func addPasskey()
    func removePasskey(id: String)
    func finishEmailSignIn(email: String)
    func retryLink()
    func signOut()
    func deleteAccount()
    /// Sends what the user wrote to priority support
    func sendFeedback(message: String, email: String?)
    func onUserMessageShown()
    func dismissError()
}

/// `ui.account.TvApprovalViewModel`: signing a TV in to this account by the code it shows. A link only fills the code in.
public protocol TvApprovalViewModeling: AnyObject, Observable {
    var state: TvApprovalUiState { get }
    func onCodeChange(code: String)
    /// Signs the TV with the code in; does nothing if the code is incomplete
    func approve()
}

/// `ui.tags.ManageTagsViewModel`: changing and deleting the user's tags
public protocol ManageTagsViewModeling: AnyObject, Observable {
    var state: ManageTagsUiState { get }
    /// Gives the tag another name and color, or combines it with the one that already has the name (`ManageTagsUiState.mergeTarget`)
    func update(tagId: Int, name: String, color: String)
    /// Deletes the tag; its songs stay
    func delete(tagId: Int)
}

/// Builds each screen's ViewModel from its route's arguments, as each Android destination does with
/// `viewModel { XxxViewModel(...) }` and the repositories in `AppContainer`. `SharedViewModelFactory` wraps the
/// Kotlin ViewModels in adapters, and `SampleViewModelFactory` the ones over sample data.
public protocol ViewModelFactory: AnyObject {
    func home() -> any HomeViewModeling
    func search(definition: SearchDefinition) -> any SearchViewModeling
    func savedSearch(id: Int) -> any SearchViewModeling
    /// `artistName`: what the search field starts with a search for, or empty if it isn't known
    func artistSongs(artistId: String, artistName: String) -> any SearchViewModeling

    func songVersions(songId: String, type: TabType?) -> any SongVersionViewModeling
    /// `openedWithInvite`: opened from an invite link to a private tab, which the user can't read until they join.
    /// `openedFromLink`: opened from a link, which may be wrong, so not finding the tab isn't reported as an error
    func tab(tabId: String, openedWithInvite: Bool, openedFromLink: Bool) -> any TabViewModeling
    func playlistEntry(entryId: Int) -> any TabViewModeling
    func playlist(playlistId: Int) -> any PlaylistViewModeling
    func sharedPlaylist(shareId: String) -> any SharedPlaylistViewModeling
    /// `songId` nil: a new tab whose song is picked in the editor, starting with a search for `songQuery`.
    /// `editOwn`: change the tab `editTabId` in place (the user's own private or pending tab) rather than suggest a
    /// fix to it. `draft` is the editor of the draft to carry on from.
    func createTab(songId: String?, tabId: String?, editTabId: String?, editOwn: Bool, importFile: URL?, songQuery: String?, draft: String?) -> any CreateTabViewModeling
    func tuner() -> any TunerViewModeling
    func tuningPicker(instrument: TunerInstrument?) -> any TuningPickerViewModeling
    func advancedSettings() -> any AdvancedSettingsViewModeling
    func reviewResponses() -> any ReviewResponsesViewModeling
    func drafts() -> any DraftsViewModeling
    func manageTags() -> any ManageTagsViewModeling
    func account() -> any AccountViewModeling
    /// The popup that asks to sign in for what was just tapped
    func signInPrompt() -> any SignInPromptViewModeling
    /// Signing a TV in to this account; `linkCode` is the code in the link that opened it, if it had one
    func tvApproval(linkCode: String?) -> any TvApprovalViewModeling
    /// Joining `target` `id` with the invite `secret` from its link
    func join(target: SharingRules.Target, id: String, secret: String) -> any JoinViewModeling
    /// The share sheet of the private tab `tabId`
    func tabSharing(tabId: String) -> any TabSharingViewModeling
    /// The dialog that says who sponsors Pro
    func sponsorNotice() -> any SponsorNoticeViewModeling
    /// The bar shown while casting
    func castBar() -> any CastBarViewModeling
    /// The picker of TVs the Cast button opens
    func castPicker() -> any CastPickerViewModeling
}

extension ViewModelFactory {
    public func tab(tabId: String) -> any TabViewModeling { tab(tabId: tabId, openedWithInvite: false, openedFromLink: false) }
}

extension PlaylistViewModeling {
    public var songList: SongListUiState { state.list }
}

extension SharedPlaylistViewModeling {
    public var songList: SongListUiState { state.list }
}
