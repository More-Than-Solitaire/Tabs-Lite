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

// MARK: - Search bar

@Observable
final class TabSearchBarAdapter: TabSearchBarViewModeling {
    private let kotlin: Shared.TabSearchBarViewModel
    private(set) var query: String
    private(set) var suggestions: SharedStubs.SearchSuggestionsUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.TabSearchBarViewModel) {
        self.kotlin = kotlin
        query = kotlin.query
        suggestions = SharedStubs.SearchSuggestionsUiState(kotlin.suggestions.value)
        collector = StateCollector(kotlin.suggestions) { [weak self] value in
            self?.suggestions = SharedStubs.SearchSuggestionsUiState(value)
        }
    }

    func onQueryChange(newQuery: String) {
        query = newQuery
        kotlin.onQueryChange(newQuery: newQuery)
    }

    func onOpened() { kotlin.onOpened() }
}

// MARK: - Who sponsors Pro

@Observable
final class SponsorNoticeAdapter: SponsorNoticeViewModeling {
    private let kotlin: Shared.SponsorNoticeViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.SponsorNoticeUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.SponsorNoticeViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.SponsorNoticeUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.SponsorNoticeUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func onThank() { kotlin.onThank() }
    func onDismiss() { kotlin.onDismiss() }
}

// MARK: - Cast bar

@Observable
final class CastBarAdapter: CastBarViewModeling {
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.CastBarUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.CastBarViewModel) {
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.CastBarUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.CastBarUiState(value)
        }
    }

    deinit { lifetime.clear() }
}

// MARK: - Cast picker

@Observable
final class CastPickerAdapter: CastPickerViewModeling {
    private let kotlin: Shared.CastPickerViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.CastPickerUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.CastPickerViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.CastPickerUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.CastPickerUiState(value)
        }
    }

    deinit { lifetime.clear() }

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

@Observable
final class HomeAdapter: HomeViewModeling {
    private let kotlin: Shared.HomeViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.HomeUiState
    let tabSearchBarViewModel: any TabSearchBarViewModeling
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.HomeViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.HomeUiState(kotlin.state.value)
        tabSearchBarViewModel = TabSearchBarAdapter(kotlin.tabSearchBarViewModel)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.HomeUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func onStorageFullTryAgain() { kotlin.onStorageFullTryAgain() }
    func setTextStyle(style: SharedStubs.FontStyle) { kotlin.setTextStyle(style: style.sameCase(in: Shared.FontStyle.self)) }
    func sortFavorites(sortBy: SharedStubs.SortBy) { kotlin.sortFavorites(sortBy: sortBy.sameCase(in: Shared.SortBy.self)) }
    func sortPopular(sortBy: SharedStubs.SortBy) { kotlin.sortPopular(sortBy: sortBy.sameCase(in: Shared.SortBy.self)) }
    func sortPlaylists(sortBy: SharedStubs.PlaylistsSortBy) { kotlin.sortPlaylists(sortBy: sortBy.sameCase(in: Shared.PlaylistsSortBy.self)) }
    func createPlaylist(title: String, description: String) { kotlin.createPlaylist(title: title, description: description) }
    func deletePlaylist(playlistId: Int) { kotlin.deletePlaylist(playlistId: Int32(playlistId)) }
    func removeFavorite(entry: SharedStubs.PlaylistEntry) { kotlin.removeFavorite(entry: entry.kotlin) }
    // it only throws when the refresh indicator is cancelled; the fetch itself carries on
    func refreshPopular() async { try? await kotlin.refreshPopular() }
    func toggleSongSelected(entryId: Int) { kotlin.toggleSongSelected(entryId: Int32(entryId)) }
    func clearSongSelection() { kotlin.clearSongSelection() }
    func chooseSelectionTargetPlaylist(playlist: SharedStubs.Playlist) { kotlin.chooseSelectionTargetPlaylist(playlist: playlist.kotlin) }
    func createSelectionTargetPlaylist(title: String, description: String) { kotlin.createSelectionTargetPlaylist(title: title, description: description) }
    func addSelectedSongsToPlaylist() { kotlin.addSelectedSongsToPlaylist() }
    func addSelectedSongsToFavorites() { kotlin.addSelectedSongsToFavorites() }
    func removeSelectedSongs() { kotlin.removeSelectedSongs() }
    func exportPlaylists(destinationFile: URL) { kotlin.exportPlaylists(destinationFile: PickedFiles.document(destinationFile)) }
    func importPlaylists(sourceFile: URL) { kotlin.importPlaylists(sourceFile: PickedFiles.document(sourceFile)) }
    func sendFeedback(message: String, email: String?) { kotlin.sendFeedback(message: message, email: email, screenshot: nil) }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
}

// MARK: - Search

@Observable
final class SearchAdapter: SearchViewModeling {
    private let kotlin: Shared.SearchViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.SearchUiState
    let tabSearchBarViewModel: any TabSearchBarViewModeling
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.SearchViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.SearchUiState(kotlin.state.value)
        tabSearchBarViewModel = TabSearchBarAdapter(kotlin.tabSearchBarViewModel)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.SearchUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func onMoreSearchResultsNeeded() { kotlin.onMoreSearchResultsNeeded() }
    func onRetry() { kotlin.onRetry() }
    func onTypeToggled(type: SharedStubs.TabType) { kotlin.onTypeToggled(type: type.sameCase(in: Shared.TabType.self)) }
    func onSearchAllTypes() { kotlin.onSearchAllTypes() }
}

@Observable
final class SongVersionAdapter: SongVersionViewModeling {
    private let kotlin: Shared.SongVersionViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.SongVersionUiState
    let tabSearchBarViewModel: any TabSearchBarViewModeling
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.SongVersionViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.SongVersionUiState(kotlin.state.value)
        tabSearchBarViewModel = TabSearchBarAdapter(kotlin.tabSearchBarViewModel)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.SongVersionUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func onRetry() { kotlin.onRetry() }
    func onTypeSelected(type: SharedStubs.TabType) { kotlin.onTypeSelected(type: type.sameCase(in: Shared.TabType.self)) }
}

// MARK: - Tab

@Observable
final class TabAdapter: TabViewModeling {
    private let kotlin: Shared.TabViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.TabUiState
    @ObservationIgnored private var collector: StateCollector?

    init(_ kotlin: Shared.TabViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.TabUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            self?.state = SharedStubs.TabUiState(value)
        }
    }

    deinit { lifetime.clear() }

    func onExport(format: SharedStubs.TabFileFormat, exportFile: URL) {
        kotlin.onExport(format: format.sameCase(in: Shared.TabFileFormat.self), exportFile: PickedFiles.document(exportFile))
    }
    func sendFeedback(message: String, email: String?) { kotlin.sendFeedback(message: message, email: email, screenshot: nil) }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
    func onTransposeResetClick() { kotlin.onTransposeResetClick() }
    func onTransposeUpClick() { kotlin.onTransposeUpClick() }
    func onTransposeDownClick() { kotlin.onTransposeDownClick() }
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
    func onCastZoom(bigger: Bool) { kotlin.onCastZoom(bigger: bigger) }
    func onAutoscrollModeChange(mode: SharedStubs.AutoscrollMode) { kotlin.onAutoscrollModeChange(mode: mode.sameCase(in: Shared.AutoscrollMode.self)) }
    func onMicrophonePermissionResult(granted: Bool) { kotlin.onMicrophonePermissionResult(granted: granted) }
    func startListening() { kotlin.startListening() }
    func stopListening() { kotlin.stopListening() }
    func onFollowPositionSet(eventIndex: Int) { kotlin.onFollowPositionSet(eventIndex: Int32(eventIndex)) }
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
    func onSaveNote(text: String) { kotlin.onSaveNote(text: text) }
    func onRetryNote() { kotlin.onRetryNote() }
    func onSubmitForReview() { kotlin.onSubmitForReview() }
    func onCancelReview() { kotlin.onCancelReview() }
    func onReviewCardShown() { kotlin.onReviewCardShown() }
    func onDismissReviewCard() { kotlin.onDismissReviewCard() }
    func onDiscardDeclinedFix() { kotlin.onDiscardDeclinedFix() }
    func onAddPlaylistDialogPlaylistSelected(selection: SharedStubs.Playlist) { kotlin.onAddPlaylistDialogPlaylistSelected(selection: selection.kotlin) }
    func onAddToPlaylist() { kotlin.onAddToPlaylist() }
    func onCreatePlaylist(title: String, description: String) { kotlin.onCreatePlaylist(title: title, description: description) }
    func onZoom(zoomFactor: Double) { kotlin.onZoom(zoomFactor: Float(zoomFactor)) }
    func onZoomFinished() { kotlin.onZoomFinished() }
    func onFontStyleChange(style: SharedStubs.FontStyle) { kotlin.onFontStyleChange(style: style.sameCase(in: Shared.FontStyle.self)) }
    func onInstrumentSelected(instrument: SharedStubs.Instrument) { kotlin.onInstrumentSelected(instrument: instrument.sameCase(in: Shared.Instrument.self)) }
    func onTuningSelected(tuning: SharedStubs.ChordTuning) { kotlin.onTuningSelected(tuning: tuning.kotlin) }
    func onUseFlatsToggled(useFlats: Bool, from: SharedStubs.UseFlatsToggleLocation) { kotlin.onUseFlatsToggled(useFlats: useFlats, from: from.kotlin) }
    func onChordNotationChange(notation: SharedStubs.ChordNotation) { kotlin.onChordNotationChange(notation: notation.sameCase(in: Shared.ChordNotation.self)) }
    func onChordsPinnedToggled(pinChords: Bool, landscape: Bool) {
        kotlin.onChordsPinnedToggled(pinChords: pinChords, landscape: landscape)
    }
    func onPinnedChordColumnsChange(columns: Int) { kotlin.onPinnedChordColumnsChange(columns: Int32(columns)) }
    func onSimplifyOpened() { kotlin.onSimplifyOpened() }
    func onSimplifyLevelChange(level: Int) { kotlin.onSimplifyLevelChange(level: Int32(level)) }
    func onSimplifyCustomizeToggled(customize: Bool) { kotlin.onSimplifyCustomizeToggled(customize: customize) }
    func onSimplifyQualityToggled(quality: SharedStubs.ChordQuality, keep: Bool) { kotlin.onSimplifyQualityToggled(quality: quality.sameCase(in: Shared.ChordQuality.self), keep: keep) }
    func onSimplifyKeepBassToggled(keep: Bool) { kotlin.onSimplifyKeepBassToggled(keep: keep) }
    func onSimplifyKeepRepeatsToggled(keep: Bool) { kotlin.onSimplifyKeepRepeatsToggled(keep: keep) }
}

// MARK: - Playlists

@Observable
final class PlaylistAdapter: PlaylistViewModeling {
    private let kotlin: Shared.PlaylistViewModel
    private let lifetime: ViewModelLifetime
    private(set) var state: SharedStubs.PlaylistUiState
    @ObservationIgnored private var collector: StateCollector?
    /// Called once with the link the ViewModel made (its `linkToSend`), to send it
    private let onLink = OneShotCallback<String>()

    init(_ kotlin: Shared.PlaylistViewModel) {
        self.kotlin = kotlin
        lifetime = ViewModelLifetime(viewModel: kotlin)
        state = SharedStubs.PlaylistUiState(kotlin.state.value)
        collector = StateCollector(kotlin.state) { [weak self] value in
            guard let self else { return }
            state = SharedStubs.PlaylistUiState(value)
            onLink.deliver(value.linkToSend) { self.kotlin.onLinkSent() }
        }
    }

    deinit { lifetime.clear() }

    func share(onShared: @escaping (String) -> Void) {
        onLink.wait(onShared)
        kotlin.share()
    }
    func stopSharing() { kotlin.stopSharing() }
    func dismissShareError() { kotlin.dismissShareError() }
    func moveEntry(entryId: Int, targetEntryId: Int, after: Bool) { kotlin.moveEntry(entryId: Int32(entryId), targetEntryId: Int32(targetEntryId), after: after) }
    func entryRemoved(entry: SharedStubs.PlaylistEntry) { kotlin.entryRemoved(entry: entry.kotlin) }
    func playlistDeleted() { kotlin.playlistDeleted() }
    func descriptionChanged(newDescription: String) { kotlin.descriptionChanged(newDescription: newDescription) }
    func titleChanged(newTitle: String) { kotlin.titleChanged(newTitle: newTitle) }
    func toggleSongSelected(entryId: Int) { kotlin.toggleSongSelected(entryId: Int32(entryId)) }
    func clearSongSelection() { kotlin.clearSongSelection() }
    func chooseSelectionTargetPlaylist(playlist: SharedStubs.Playlist) { kotlin.chooseSelectionTargetPlaylist(playlist: playlist.kotlin) }
    func createSelectionTargetPlaylist(title: String, description: String) { kotlin.createSelectionTargetPlaylist(title: title, description: description) }
    func addSelectedSongsToPlaylist() { kotlin.addSelectedSongsToPlaylist() }
    func addSelectedSongsToFavorites() { kotlin.addSelectedSongsToFavorites() }
    func removeSelectedSongs() { kotlin.removeSelectedSongs() }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
    func invite(onInvited: @escaping (String) -> Void) {
        onLink.wait(onInvited)
        kotlin.invite()
    }
    func loadPeople() { kotlin.loadPeople() }
    func removeMember(uid: String) { kotlin.removeMember(uid: uid) }
}
