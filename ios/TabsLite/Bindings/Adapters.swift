// One adapter per Kotlin ViewModel (INTEGRATION.md, section 3): each owns the Kotlin ViewModel, collects its
// `StateFlow` on the main actor into the Swift UI state the screens use, and forwards the screens' events.
// The Kotlin ViewModel is cleared (its `viewModelScope` ends) when the adapter goes away, as Android does when
// a screen closes.
import Foundation
import Observation
import Shared
import SharedStubs

/// Collects a Kotlin `StateFlow` on the main actor for as long as it's kept
final class StateCollector {
    private var task: Task<Void, Never>?

    init<T>(_ flow: SkieSwiftStateFlow<T>, _ onValue: @escaping @MainActor (T) -> Void) {
        task = Task { @MainActor in
            for await value in flow {
                onValue(value)
            }
        }
    }

    /// Collects a flow whose value can be null, which SKIE gives a type of its own
    init<T>(_ flow: SkieSwiftOptionalStateFlow<T>, _ onValue: @escaping @MainActor (T?) -> Void) {
        task = Task { @MainActor in
            for await value in flow {
                onValue(value)
            }
        }
    }

    deinit { task?.cancel() }
}

/// Whoever asked for something a Kotlin ViewModel answers once in its state, like a link to send
/// (`linkToSend`) or a saved copy to open.
///
/// `keepsUnclaimed` leaves a value nobody is waiting for in the ViewModel's state, for whoever asks next.
/// Otherwise it is cleared, so a later request can't be answered with an old value.
final class OneShotCallback<Value> {
    private let keepsUnclaimed: Bool
    private var callback: ((Value) -> Void)?

    init(keepsUnclaimed: Bool = false) { self.keepsUnclaimed = keepsUnclaimed }

    func wait(_ callback: @escaping (Value) -> Void) { self.callback = callback }

    /// Passes `value` to whoever is waiting for it, after `taken` tells the ViewModel so (which clears it from
    /// the state). With nobody waiting, the value is cleared all the same, unless `keepsUnclaimed`.
    func deliver(_ value: Value?, taken: () -> Void) {
        guard let value else { return }
        let waiting = callback
        if waiting == nil && keepsUnclaimed { return }
        callback = nil
        taken()
        waiting?(value)
    }
}

/// What the adapters share: owns the Kotlin ViewModel, keeps its `state` converted to the Swift one the screens use, and
/// clears the ViewModel when the adapter goes away. `Value` is the Kotlin state, `State` the Swift one.
@Observable
class ViewModelAdapter<Kotlin: AnyObject, Value, State> {
    @ObservationIgnored let kotlin: Kotlin
    private(set) var state: State
    @ObservationIgnored private let lifetime: ViewModelLifetime
    @ObservationIgnored private var collector: StateCollector?

    /// `lifetime` is the ViewModel's, made by the subclass, which knows it is one
    init(_ kotlin: Kotlin, _ lifetime: ViewModelLifetime, _ flow: SkieSwiftStateFlow<Value>, convert: @escaping (Value) -> State) {
        self.kotlin = kotlin
        self.lifetime = lifetime
        state = convert(flow.value)
        collector = StateCollector(flow) { [weak self] value in
            guard let self else { return }
            state = convert(value)
            received(value)
        }
    }

    deinit { lifetime.clear() }

    /// Called with each Kotlin state once `state` shows it, for what the ViewModel answers once in it
    func received(_ value: Value) {}
}

// MARK: - Search bar

@Observable
final class TabSearchBarAdapter: TabSearchBarViewModeling {
    private let kotlin: Shared.TabSearchBarViewModel
    private(set) var query: String
    private(set) var suggestions: SharedStubs.SearchSuggestionsUiState
    private(set) var kinds: Set<SharedStubs.TabType>
    private(set) var tags: SharedStubs.SearchTagsUiState
    private(set) var recent: SharedStubs.Recent?
    private(set) var hasPlayHistory: Bool
    @ObservationIgnored private var collector: StateCollector?
    @ObservationIgnored private var tagsCollector: StateCollector?
    @ObservationIgnored private var recentCollector: StateCollector?
    @ObservationIgnored private var historyCollector: StateCollector?
    @ObservationIgnored private var revisionCollector: StateCollector?
    @ObservationIgnored private var kindsCollector: StateCollector?

    init(_ kotlin: Shared.TabSearchBarViewModel) {
        self.kotlin = kotlin
        query = kotlin.query
        suggestions = SharedStubs.SearchSuggestionsUiState(kotlin.suggestions.value)
        kinds = Self.mirrored(kotlin.kinds.value)
        tags = SharedStubs.SearchTagsUiState(kotlin.searchTags.value)
        recent = kotlin.recent.value?.sameCase(in: SharedStubs.Recent.self)
        hasPlayHistory = kotlin.hasPlayHistory.value.boolValue
        collector = StateCollector(kotlin.suggestions) { [weak self] value in
            self?.suggestions = SharedStubs.SearchSuggestionsUiState(value)
        }
        kindsCollector = StateCollector(kotlin.kinds) { [weak self] value in self?.kinds = Self.mirrored(value) }
        tagsCollector = StateCollector(kotlin.searchTags) { [weak self] value in self?.tags = SharedStubs.SearchTagsUiState(value) }
        recentCollector = StateCollector(kotlin.recent) { [weak self] value in self?.recent = value?.sameCase(in: SharedStubs.Recent.self) }
        historyCollector = StateCollector(kotlin.hasPlayHistory) { [weak self] value in self?.hasPlayHistory = value.boolValue }
        // opening a saved search sets the query, which the field otherwise only sets itself
        revisionCollector = StateCollector(kotlin.revision) { [weak self] _ in
            guard let self, query != self.kotlin.query else { return }
            query = self.kotlin.query
        }
    }

    private static func mirrored(_ kinds: Set<Shared.TabType>) -> Set<SharedStubs.TabType> {
        Set(kinds.map { $0.sameCase(in: SharedStubs.TabType.self) })
    }

    func onQueryChange(newQuery: String) {
        query = newQuery
        kotlin.onQueryChange(newQuery: newQuery)
    }

    func onOpened() { kotlin.onOpened() }
    func onKindToggled(kind: SharedStubs.TabType) { kotlin.onKindToggled(kind: kind.sameCase(in: Shared.TabType.self)) }
    func onTagToggled(tagId: Int) { kotlin.onTagToggled(tagId: Int32(tagId)) }
    func onRecentToggled(recent: SharedStubs.Recent) { kotlin.onRecentToggled(recent: recent.sameCase(in: Shared.Recent.self)) }
    func onTextButtonUsed(button: SharedStubs.SearchTextButton) {
        UsageMetrics.shared.searchTextButtonUsed(place: "search", button: button.sameCase(in: Shared.SearchTextButton.self).metricName)
    }
}

// MARK: - Who sponsors Pro

final class SponsorNoticeAdapter: ViewModelAdapter<Shared.SponsorNoticeViewModel, Shared.SponsorNoticeUiState, SharedStubs.SponsorNoticeUiState>, SponsorNoticeViewModeling {
    init(_ kotlin: Shared.SponsorNoticeViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.SponsorNoticeUiState($0) }
    }

    func onThank() { kotlin.onThank() }
    func onDismiss() { kotlin.onDismiss() }
}

// MARK: - Cast bar

final class CastBarAdapter: ViewModelAdapter<Shared.CastBarViewModel, Shared.CastBarUiState, SharedStubs.CastBarUiState>, CastBarViewModeling {
    init(_ kotlin: Shared.CastBarViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.CastBarUiState($0) }
    }
}

// MARK: - Cast picker

final class CastPickerAdapter: ViewModelAdapter<Shared.CastPickerViewModel, Shared.CastPickerUiState, SharedStubs.CastPickerUiState>, CastPickerViewModeling {
    init(_ kotlin: Shared.CastPickerViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.CastPickerUiState($0) }
    }

    func opened() { kotlin.opened() }
    func closed() { kotlin.closed() }
    func onCodeChanged(code: String) { kotlin.onCodeChanged(code: code) }
    func connectWithCode() { kotlin.connectWithCode() }
    func connect(deviceId: String) {
        // a TV that left the list a moment ago can't be connected to
        guard let device = kotlin.state.value.devices.first(where: { $0.id == deviceId }) else { return }
        kotlin.connect(device: device)
    }
    func stop() { kotlin.stop() }
}

// MARK: - Home

final class HomeAdapter: ViewModelAdapter<Shared.HomeViewModel, Shared.HomeUiState, SharedStubs.HomeUiState>, HomeViewModeling {
    let tabSearchBarViewModel: any TabSearchBarViewModeling

    init(_ kotlin: Shared.HomeViewModel) {
        tabSearchBarViewModel = TabSearchBarAdapter(kotlin.tabSearchBarViewModel)
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.HomeUiState($0) }
    }

    func onStorageFullTryAgain() { kotlin.onStorageFullTryAgain() }
    func setAppTheme(theme: SharedStubs.ThemeSelection) { kotlin.setAppTheme(theme: theme.sameCase(in: Shared.ThemeSelection.self)) }
    func setTextStyle(style: SharedStubs.FontStyle) { kotlin.setTextStyle(style: style.sameCase(in: Shared.FontStyle.self)) }
    func onShown() { kotlin.onShown() }
    func sortFavorites(sortBy: SharedStubs.SortBy) { kotlin.sortFavorites(sortBy: sortBy.sameCase(in: Shared.SortBy.self)) }
    func openFavoritesFilter() { kotlin.favoritesFilter.openFilter() }
    func closeFavoritesFilter() { kotlin.favoritesFilter.closeFilter() }
    func setFavoritesFilterText(text: String) { kotlin.favoritesFilter.setFilterText(text: text) }
    func toggleFavoritesFilter(value: SharedStubs.FilterValue) { kotlin.favoritesFilter.toggleFilter(value: value.kotlin) }
    func clearFavoritesFilter() { kotlin.favoritesFilter.clearFilter() }
    func onFavoritesTextButtonUsed(button: SharedStubs.SearchTextButton) {
        UsageMetrics.shared.searchTextButtonUsed(place: "favorites", button: button.sameCase(in: Shared.SearchTextButton.self).metricName)
    }
    func sortPopular(sortBy: SharedStubs.SortBy) { kotlin.sortPopular(sortBy: sortBy.sameCase(in: Shared.SortBy.self)) }
    func sortPlaylists(sortBy: SharedStubs.PlaylistsSortBy) { kotlin.sortPlaylists(sortBy: sortBy.sameCase(in: Shared.PlaylistsSortBy.self)) }
    func searchPlaylists(query: String) { kotlin.searchPlaylists(query: query) }
    func createPlaylist(title: String, description: String) { kotlin.createPlaylist(title: title, description: description) }
    func deleteSavedSearch(id: Int) { kotlin.deleteSavedSearch(id: Int32(id)) }
    func onUserMessageAction(action: SharedStubs.UserMessage.Action) {
        kotlin.onUserMessageAction(action: action.sameCase(in: Shared.UserMessage.Action.self))
    }
    func deletePlaylist(playlistId: Int) { kotlin.deletePlaylist(playlistId: Int32(playlistId)) }
    func removeFavorite(entry: SharedStubs.PlaylistEntry) { kotlin.removeFavorite(entry: entry.kotlin) }
    // it only throws when the refresh indicator is cancelled; the fetch itself carries on
    func refreshPopular() async { try? await kotlin.refreshPopular() }
    func loadMorePopular() { kotlin.loadMorePopular() }
    func toggleSongSelected(entryId: Int) { kotlin.toggleSongSelected(entryId: Int32(entryId)) }
    func clearSongSelection() { kotlin.clearSongSelection() }
    func createPlaylistForSelectedSongs(title: String, description: String) { kotlin.createPlaylistForSelectedSongs(title: title, description: description) }
    func changeSelectedSongsPlaylists(add: [SharedStubs.Playlist], remove: [SharedStubs.Playlist]) {
        kotlin.changeSelectedSongsPlaylists(add: add.map(\.kotlin), remove: remove.map(\.kotlin))
    }
    func changeSelectedSongsTags(change: TagChange) { kotlin.changeSelectedSongsTags(change: change.kotlin) }
    func addSelectedSongsToFavorites() { kotlin.addSelectedSongsToFavorites() }
    func removeSelectedSongs() { kotlin.removeSelectedSongs() }
    func exportPlaylists(destinationFile: URL, includeSettings: Bool) {
        kotlin.exportPlaylists(destinationFile: PickedFiles.document(destinationFile), includeSettings: includeSettings)
    }
    func importPlaylists(sourceFile: URL) { kotlin.importPlaylists(sourceFile: PickedFiles.document(sourceFile)) }
    func scanFolder(folder: URL) { kotlin.scanFolder(folder: PickedFiles.document(folder)) }
    func importFolder() { kotlin.importFolder() }
    func cancelFolderImport() { kotlin.cancelFolderImport() }
    func onFolderImportClosed() { kotlin.onFolderImportClosed() }
    func confirmImport(restoreSettings: Bool) { kotlin.confirmImport(restoreSettings: restoreSettings) }
    func cancelImport() { kotlin.cancelImport() }
    func sendFeedback(message: String, email: String?) { kotlin.sendFeedback(message: message, email: email, screenshot: nil) }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
}

// MARK: - Tags

final class ManageTagsAdapter: ViewModelAdapter<Shared.ManageTagsViewModel, Shared.ManageTagsUiState, SharedStubs.ManageTagsUiState>, ManageTagsViewModeling {
    init(_ kotlin: Shared.ManageTagsViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.ManageTagsUiState($0) }
    }

    func update(tagId: Int, name: String, color: String) { kotlin.update(tagId: Int32(tagId), name: name, color: color) }
    func delete(tagId: Int) { kotlin.delete(tagId: Int32(tagId)) }
}

// MARK: - Search

final class SearchAdapter: ViewModelAdapter<Shared.SearchViewModel, Shared.SearchUiState, SharedStubs.SearchUiState>, SearchViewModeling {
    let tabSearchBarViewModel: any TabSearchBarViewModeling

    init(_ kotlin: Shared.SearchViewModel) {
        tabSearchBarViewModel = TabSearchBarAdapter(kotlin.tabSearchBarViewModel)
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.SearchUiState($0) }
    }

    func onMoreSearchResultsNeeded() { kotlin.onMoreSearchResultsNeeded() }
    func onRetry() { kotlin.onRetry() }
    func onTypeToggled(type: SharedStubs.TabType) { kotlin.onTypeToggled(type: type.sameCase(in: Shared.TabType.self)) }
    func onSearchAllTypes() { kotlin.onSearchAllTypes() }
    func onTagRemoved(tagId: Int) { kotlin.onTagRemoved(tagId: Int32(tagId)) }
    func onRecentRemoved() { kotlin.onRecentRemoved() }
    func changeTo(definition: SharedStubs.SearchDefinition) { kotlin.changeTo(definition: definition.kotlin) }
    func isThisArtist(definition: SharedStubs.SearchDefinition) -> Bool { kotlin.isThisArtist(definition: definition.kotlin) }
    func searchArtistAgain() { kotlin.searchArtistAgain() }
    func save(name: String) { kotlin.save(name: name) }
    func updateSaved() { kotlin.updateSaved() }
    func renameSaved(name: String) { kotlin.renameSaved(name: name) }
    func deleteSaved() { kotlin.deleteSaved() }
    func onSavedSearchesExplained() { kotlin.onSavedSearchesExplained() }
    func removeFromHistory(tab: SharedStubs.Tab) {
        guard let found = kotlin.state.value.localResults.first(where: { $0.tab.tabId == tab.tabId }) else { return }
        kotlin.removeFromHistory(tab: found.tab)
    }
    func setKeepPlayHistory(keep: Bool) { kotlin.setKeepPlayHistory(keep: keep) }
    func sendFeedback(message: String, email: String?) { kotlin.sendFeedback(message: message, email: email, screenshot: nil) }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
}

final class SongVersionAdapter: ViewModelAdapter<Shared.SongVersionViewModel, Shared.SongVersionUiState, SharedStubs.SongVersionUiState>, SongVersionViewModeling {
    let tabSearchBarViewModel: any TabSearchBarViewModeling

    init(_ kotlin: Shared.SongVersionViewModel) {
        tabSearchBarViewModel = TabSearchBarAdapter(kotlin.tabSearchBarViewModel)
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.SongVersionUiState($0) }
    }

    func onRetry() { kotlin.onRetry() }
    func onTypeSelected(type: SharedStubs.TabType) { kotlin.onTypeSelected(type: type.sameCase(in: Shared.TabType.self)) }
}

// MARK: - Tab

final class TabAdapter: ViewModelAdapter<Shared.TabViewModel, Shared.TabUiState, SharedStubs.TabUiState>, TabViewModeling {
    init(_ kotlin: Shared.TabViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.TabUiState($0) }
    }

    func onExport(format: SharedStubs.TabFileFormat, exportFile: URL) {
        kotlin.onExport(format: format.sameCase(in: Shared.TabFileFormat.self), exportFile: PickedFiles.document(exportFile))
    }
    func sendFeedback(message: String, email: String?) { kotlin.sendFeedback(message: message, email: email, screenshot: nil) }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
    func onPageTurnerNeedsPro() { kotlin.onPageTurnerNeedsPro() }
    func onTransposeResetClick() { kotlin.onTransposeResetClick() }
    func onTransposeUpClick() { kotlin.onTransposeUpClick() }
    func onTransposeDownClick() { kotlin.onTransposeDownClick() }
    func onKeyChosen(steps: Int) { kotlin.onKeyChosen(steps: Int32(steps)) }
    func onReload() { kotlin.onReload() }
    func onVersionsOpened() { kotlin.onVersionsOpened() }
    func onChordClick(chord: String, original: String?) { kotlin.onChordClick(chord: chord, original: original) }
    func onChordDetailsOriginalChange(showOriginal: Bool) { kotlin.onChordDetailsOriginalChange(showOriginal: showOriginal) }
    func onChordDetailsDismiss() { kotlin.onChordDetailsDismiss() }
    func onAutoscrollSliderValueChange(newValue: Double) { kotlin.onAutoscrollSliderValueChange(newValue: Float(newValue)) }
    func onAutoscrollSliderValueChangeFinished() { kotlin.onAutoscrollSliderValueChangeFinished() }
    func onAutoscrollButtonClick() { kotlin.onAutoscrollButtonClick() }
    func onScreenShown() { kotlin.onScreenShown() }
    func onScreenHidden() { kotlin.onScreenHidden() }
    func onCastStop() { kotlin.onCastStop() }
    func onCastRetry() { kotlin.onCastRetry() }
    func onCastAutoscroll(running: Bool) { kotlin.onCastAutoscroll(running: running) }
    func onCastAutoscrollSpeed(speed: Double) { kotlin.onCastAutoscrollSpeed(speed: Float(speed)) }
    func onCastScrollPage(forward: Bool) { kotlin.onCastScrollPage(forward: forward) }
    func onCastScrolledTo(position: Double, percent: Double) { kotlin.onCastScrolledTo(position: Float(position), percent: Float(percent)) }
    func onCastTranspose(halfSteps: Int) { kotlin.onCastTranspose(halfSteps: Int32(halfSteps)) }
    func onCastSimplify(enabled: Bool) { kotlin.onCastSimplify(enabled: enabled) }
    func onCastSimplifyLevel(level: Int) { kotlin.onCastSimplifyLevel(level: Int32(level)) }
    func onCastAutoscrollModeChange(mode: SharedStubs.AutoscrollMode) { kotlin.onCastAutoscrollModeChange(mode: mode.sameCase(in: Shared.AutoscrollMode.self)) }
    func onCastZoom(bigger: Bool) { kotlin.onCastZoom(bigger: bigger) }
    func onAutoscrollModeChange(mode: SharedStubs.AutoscrollMode) { kotlin.onAutoscrollModeChange(mode: mode.sameCase(in: Shared.AutoscrollMode.self)) }
    func onMicrophonePermissionResult(granted: Bool) { kotlin.onMicrophonePermissionResult(granted: granted) }
    func startListening() { kotlin.startListening() }
    func stopListening() { kotlin.stopListening() }
    func onFollowPositionSet(eventIndex: Int) { kotlin.onFollowPositionSet(eventIndex: Int32(eventIndex)) }
    func onFollowPositionTapped(eventIndex: Int, precision: SharedStubs.SeekPrecision) {
        kotlin.onFollowPositionTapped(eventIndex: Int32(eventIndex), precision: precision.sameCase(in: Shared.SeekPrecision.self))
    }
    func onFollowVisibleRangeChanged(lastVisibleEventIndex: Int?) {
        kotlin.onFollowVisibleRangeChanged(lastVisibleEventIndex: lastVisibleEventIndex.map { KotlinInt(int: Int32($0)) })
    }
    func onUserMessageAction(action: SharedStubs.UserMessage.Action) {
        kotlin.onUserMessageAction(action: action.sameCase(in: Shared.UserMessage.Action.self))
    }
    func onCalibrationNext() { kotlin.onCalibrationNext() }
    func onCalibrationDone() { kotlin.onCalibrationDone() }
    func onCalibrationCancel() { kotlin.onCalibrationCancel() }
    func onFavoriteButtonClick() { kotlin.onFavoriteButtonClick() }
    func onRate(stars: Int) { kotlin.onRate(stars: Int32(stars)) }
    func onSignInPromptClosed() { kotlin.onSignInPromptClosed() }
    func onSaveNote(text: String) { kotlin.onSaveNote(text: text) }
    func onSaveNotesOnDevice() { kotlin.onSaveNotesOnDevice() }
    func onDeleteLeftoverNote() { kotlin.onDeleteLeftoverNote() }
    func onRetryNote() { kotlin.onRetryNote() }
    func onSubmitForReview() { kotlin.onSubmitForReview() }
    func onPublish() { kotlin.onPublish() }
    func onDeleteTab() { kotlin.onDeleteTab() }
    func onCancelReview() { kotlin.onCancelReview() }
    func onReviewCardShown() { kotlin.onReviewCardShown() }
    func onDismissReviewCard() { kotlin.onDismissReviewCard() }
    func onDiscardDeclinedFix() { kotlin.onDiscardDeclinedFix() }
    func onPlaylistsChanged(add: [SharedStubs.Playlist], remove: [SharedStubs.Playlist]) {
        kotlin.onPlaylistsChanged(add: add.map(\.kotlin), remove: remove.map(\.kotlin))
    }
    func onPlaylistEntryOpened() { kotlin.onPlaylistEntryOpened() }
    func onTagsChanged(change: TagChange) { kotlin.onTagsChanged(change: change.kotlin) }
    func onCreatePlaylist(title: String, description: String) { kotlin.onCreatePlaylist(title: title, description: description) }
    func onZoom(zoomFactor: Double) { kotlin.onZoom(zoomFactor: Float(zoomFactor)) }
    func onZoomFinished() { kotlin.onZoomFinished() }
    func onZoomReset() { kotlin.onZoomReset() }
    func onKeyboardSpeedStep(faster: Bool) { kotlin.onKeyboardSpeedStep(faster: faster) }
    func onFontStyleChange(style: SharedStubs.FontStyle) { kotlin.onFontStyleChange(style: style.sameCase(in: Shared.FontStyle.self)) }
    func onSongColumnsChange(columns: SharedStubs.SongColumns) { kotlin.onSongColumnsChange(columns: columns.sameCase(in: Shared.SongColumns.self)) }
    func onFitSongOnPageChange(fit: Bool) { kotlin.onFitSongOnPageChange(fit: fit) }
    func onFitTextSize(fontSizeSp: Double?) { kotlin.onFitTextSize(fontSizeSp: fontSizeSp.map { KotlinFloat(float: Float($0)) }) }
    func onCompactSpacingChange(compact: Bool) { kotlin.onCompactSpacingChange(compact: compact) }
    func onViewModeChange(mode: SharedStubs.TabViewMode) { kotlin.onViewModeChange(mode: mode.sameCase(in: Shared.TabViewMode.self)) }
    func onInstrumentSelected(instrument: SharedStubs.Instrument) { kotlin.onInstrumentSelected(instrument: instrument.sameCase(in: Shared.Instrument.self)) }
    func onTuningSelected(tuning: SharedStubs.ChordTuning) { kotlin.onTuningSelected(tuning: tuning.kotlin) }
    func onUseFlatsToggled(useFlats: Bool, from: SharedStubs.UseFlatsToggleLocation) { kotlin.onUseFlatsToggled(useFlats: useFlats, from: from.kotlin) }
    func onChordNotationChange(notation: SharedStubs.ChordNotation) { kotlin.onChordNotationChange(notation: notation.sameCase(in: Shared.ChordNotation.self)) }
    func onChordsPinnedToggled(pinChords: Bool, landscape: Bool) {
        kotlin.onChordsPinnedToggled(pinChords: pinChords, landscape: landscape)
    }
    func onPinnedChordColumnsChange(columns: Int) { kotlin.onPinnedChordColumnsChange(columns: Int32(columns)) }
    func onPinnedChordRowsChange(rows: Int) { kotlin.onPinnedChordRowsChange(rows: Int32(rows)) }
    func onSimplifyOpened() { kotlin.onSimplifyOpened() }
    func onSimplifyLevelChange(level: Int) { kotlin.onSimplifyLevelChange(level: Int32(level)) }
    func onSimplifyCustomizeToggled(customize: Bool) { kotlin.onSimplifyCustomizeToggled(customize: customize) }
    func onSimplifyQualityToggled(quality: SharedStubs.ChordQuality, keep: Bool) { kotlin.onSimplifyQualityToggled(quality: quality.sameCase(in: Shared.ChordQuality.self), keep: keep) }
    func onSimplifyKeepBassToggled(keep: Bool) { kotlin.onSimplifyKeepBassToggled(keep: keep) }
    func onSimplifyKeepRepeatsToggled(keep: Bool) { kotlin.onSimplifyKeepRepeatsToggled(keep: keep) }
}

// MARK: - Playlists

final class PlaylistAdapter: ViewModelAdapter<Shared.PlaylistViewModel, Shared.PlaylistUiState, SharedStubs.PlaylistUiState>, PlaylistViewModeling {
    /// Called once with the link the ViewModel made (its `linkToSend`), to send it
    private let onLink = OneShotCallback<String>()

    init(_ kotlin: Shared.PlaylistViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.PlaylistUiState($0) }
    }

    override func received(_ value: Shared.PlaylistUiState) {
        onLink.deliver(value.linkToSend) { self.kotlin.onLinkSent() }
    }

    func share(onShared: @escaping (String) -> Void) {
        onLink.wait(onShared)
        kotlin.share()
    }
    func stopSharing() { kotlin.stopSharing() }
    func dismissShareError() { kotlin.dismissShareError() }
    func export(format: SharedStubs.PlaylistExportFormat, destination: URL) {
        kotlin.export(format: format.sameCase(in: Shared.PlaylistExportFormat.self), destination: PickedFiles.document(destination))
    }
    func cancelExport() { kotlin.cancelExport() }
    func onExportClosed() { kotlin.onExportClosed() }
    func sort(sortBy: SharedStubs.SortBy) { kotlin.sort(sortBy: sortBy.sameCase(in: Shared.SortBy.self)) }
    func onShown() { kotlin.onShown() }
    func openFilter() { kotlin.openFilter() }
    func closeFilter() { kotlin.closeFilter() }
    func setFilterText(text: String) { kotlin.setFilterText(text: text) }
    func toggleFilter(value: SharedStubs.FilterValue) { kotlin.toggleFilter(value: value.kotlin) }
    func clearFilter() { kotlin.clearFilter() }
    func onFilterTextButtonUsed(button: SharedStubs.SearchTextButton) {
        UsageMetrics.shared.searchTextButtonUsed(place: "playlist", button: button.sameCase(in: Shared.SearchTextButton.self).metricName)
    }
    func moveEntry(entryId: Int, targetEntryId: Int, after: Bool) { kotlin.moveEntry(entryId: Int32(entryId), targetEntryId: Int32(targetEntryId), after: after) }
    func entryRemoved(entry: SharedStubs.PlaylistEntry) { kotlin.entryRemoved(entry: entry.kotlin) }
    func removeSong(entry: SharedStubs.PlaylistEntry) { kotlin.removeSong(entry: entry.kotlin) }
    func onUserMessageAction(action: SharedStubs.UserMessage.Action) {
        kotlin.onUserMessageAction(action: action.sameCase(in: Shared.UserMessage.Action.self))
    }
    func playlistDeleted() { kotlin.playlistDeleted() }
    func descriptionChanged(newDescription: String) { kotlin.descriptionChanged(newDescription: newDescription) }
    func titleChanged(newTitle: String) { kotlin.titleChanged(newTitle: newTitle) }
    func toggleSongSelected(entryId: Int) { kotlin.toggleSongSelected(entryId: Int32(entryId)) }
    func clearSongSelection() { kotlin.clearSongSelection() }
    func createPlaylistForSelectedSongs(title: String, description: String) { kotlin.createPlaylistForSelectedSongs(title: title, description: description) }
    func changeSelectedSongsPlaylists(add: [SharedStubs.Playlist], remove: [SharedStubs.Playlist]) {
        kotlin.changeSelectedSongsPlaylists(add: add.map(\.kotlin), remove: remove.map(\.kotlin))
    }
    func changeSelectedSongsTags(change: TagChange) { kotlin.changeSelectedSongsTags(change: change.kotlin) }
    func addSelectedSongsToFavorites() { kotlin.addSelectedSongsToFavorites() }
    func removeSelectedSongs() { kotlin.removeSelectedSongs() }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
    func invite(onInvited: @escaping (String) -> Void) {
        onLink.wait(onInvited)
        kotlin.invite()
    }
    func loadPeople() { kotlin.loadPeople() }
    func askToRemoveMember(uid: String) { kotlin.askToRemoveMember(uid: uid) }
    func onRemoveMemberDismissed() { kotlin.onRemoveMemberDismissed() }
    func onRemoveMemberConfirmed(links: SharedStubs.InviteLinksChoice, onNewLink: @escaping (String) -> Void) {
        if links == .replace { onLink.wait(onNewLink) }
        kotlin.onRemoveMemberConfirmed(links: links.sameCase(in: Shared.InviteLinksChoice.self))
    }
}
