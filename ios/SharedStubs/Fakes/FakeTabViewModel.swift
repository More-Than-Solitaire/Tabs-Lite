import Foundation
import Observation

/// A tab opened by ID or as a playlist entry, with transposing, chord sheets, simplifying, autoscroll,
/// ratings and notes all working on the sample data
@Observable
public final class FakeTabViewModel: TabViewModeling {
    private let store: FakeStore
    private let tabId: String
    private let entryId: Int?
    private let pdf: TabPdfRenderer?
    private var transpose: Int
    private var content: [TabContentBlock] = []
    private var autoscroll = AutoscrollUiState()
    private var chordDetails: ChordDetailsUiState?
    private var userMessage: UserMessage?
    private var signInPrompt: String?
    /// Whether autoscroll was paused by the popup asking to sign in, so it carries on when that closes
    private var autoscrollsAfterSignIn = false
    private var fontSize: Double
    /// The size at which the whole song fits on the page, once the screen has worked it out
    private var fittedFontSize: Double?
    /// Whether the song doesn't fit on the page at any size
    private var tooLongToFit = false
    private var currentChordIndex: Int?
    private var castProgress = 0.35
    private var castAutoscrolling = false
    private var castSimplified = false
    private var calibration: ChordCalibrationUiState?
    private var deleted = false
    /// The text size, autoscroll speed and transposition before the last reload reset them, for its Undo
    private var beforeReload: (fontSize: Double, sliderPosition: Double, transpose: Int)?

    /// Whether the tab was opened from an invite link, so a private tab the account can't read says to join it
    private var openedWithInvite = false

    /// Open a tab by ID
    public convenience init(store: FakeStore = .shared, tabId: String, openedWithInvite: Bool = false, pdf: TabPdfRenderer? = nil) {
        self.init(store: store, tabId: tabId, entryId: nil, transpose: 0, pdf: pdf)
        self.openedWithInvite = openedWithInvite
    }

    /// Open a playlist entry
    public convenience init(store: FakeStore = .shared, entryId: Int, pdf: TabPdfRenderer? = nil) {
        let entry = store.entry(entryId)
        self.init(store: store, tabId: entry?.tab.tabId ?? "", entryId: entryId, transpose: entry?.entry.transpose ?? 0, pdf: pdf)
    }

    private init(store: FakeStore, tabId: String, entryId: Int?, transpose: Int, pdf: TabPdfRenderer?) {
        self.store = store
        self.tabId = tabId
        self.entryId = entryId
        self.transpose = transpose
        self.pdf = pdf
        self.fontSize = store.settings.fontSizeSp
        autoscroll.canFollowChords = store.isSignedIn
        autoscroll.followChordsNeedsSignIn = !store.isSignedIn
        refreshContent()
        switch store.chordCalibration {
        case .offered:
            // paused, so the UI tests' simulator doesn't ask for the microphone before the message can be tapped
            store.settings.autoscrollMode = .followChords
            currentChordIndex = 0
            userMessage = UserMessage(.messageChordFollowStruggling, action: .calibrateChordFollowing)
        case .calibrating:
            store.settings.autoscrollMode = .followChords
            startCalibration()
            for _ in 0..<2 { onCalibrationNext() }
        case nil:
            break
        }
    }

    private var tab: Tab? { store.tabs[tabId] }

    public func onSubmitForReview() { store.tabs[tabId]?.status = "pending" }
    public func onPublish() { store.tabs[tabId]?.status = "approved" }
    public func onDeleteTab() {
        guard state.isOwnTab, tab?.isPrivate == true else { return }
        deleted = true
        store.deleteTab(tabId)
    }
    public func onCancelReview() {
        store.tabs[tabId]?.status = "private"
        store.reviewResponses.removeAll { $0.tabId == tabId }
    }
    public func onReviewCardShown() {
        guard let index = store.reviewResponses.firstIndex(where: { $0.tabId == tabId }) else { return }
        store.reviewResponses[index].isRead = true
    }
    public func onDismissReviewCard() { store.reviewResponses.removeAll { $0.tabId == tabId } }
    public func onDiscardDeclinedFix() { store.reviewResponses.removeAll { $0.tabId == tabId } }

    public var state: TabUiState {
        var state = TabUiState()
        state.isTabDeleted = deleted
        let settings = store.settings
        guard let tab else {
            state.loadingState = .error(message: entryId == nil ? .messageTabNotFound : .messageTabPlaylistEntryNotFound)
            state.fillDerivedValues(customization: store.settings.chordCustomization, isSharingOn: store.isSignedIn && store.isPlus)
            return state
        }
        guard store.canRead(tab) else {
            // a private tab the account hasn't joined
            state.loadingState = .error(message: openedWithInvite ? .messageTabJoinToOpen : .messageTabNotFound)
            state.fillDerivedValues(customization: store.settings.chordCustomization, isSharingOn: store.isSignedIn && store.isPlus)
            return state
        }
        state.loadingState = .success
        state.tab = tab
        state.availableViewModes = FakeViewModes.available(for: content)
        if state.availableViewModes.contains(settings.viewMode) { state.viewMode = settings.viewMode }
        state.content = FakeViewModes.blocks(content, in: state.viewMode)
        state.hasChords = content.contains { block in block.spans.contains { $0.kind.isChord } }
        state.transpose = transpose
        state.keys = FakeKeyChoices.of(content: tab.content, key: tab.tonalityName, capo: tab.capo, transpose: transpose, useFlats: settings.useFlats)
        state.castAvailable = store.hasPro
        if state.castAvailable, let tvName = store.castingTo {
            var remote = TabRemoteUiState(tvName: tvName)
            let shownTab = store.tvTabId.flatMap { store.tabs[$0] } ?? tab
            remote.shownTabId = shownTab.tabId
            remote.title = shownTab.songName
            remote.transpose = transpose
            remote.isSimplified = castSimplified
            remote.isAutoscrolling = castAutoscrolling
            remote.autoscrollSpeed = autoscroll.sliderPosition
            remote.progress = castProgress
            remote.useFlats = store.settings.useFlats
            remote.hasChords = state.hasChords
            state.castRemote = remote
        }
        state.isFavorite = store.isFavorite(tab.tabId)
        let versions = store.tabs.values.filter { $0.songId == tab.songId && $0.tabType != nil }.sorted { $0.votes > $1.votes }
        let kinds = Dictionary(grouping: versions) { NewTabKind.of($0.tabType, instrumentId: $0.instrument) }
        let shownKind = NewTabKind.of(tab.tabType, instrumentId: tab.instrument)
        state.versionGroups = ([shownKind] + NewTabKind.allCases.filter { $0 != shownKind })
            .compactMap { kind in kinds[kind].map { VersionGroup(kind: kind, versions: $0) } }
        let answered = Set(store.newResponses.map(\.tabId))
        let listed = Set(store.entries.filter { $0.playlistId != Playlist.favoritesPlaylistId }.map(\.tabId))
        state.versionMarks = Dictionary(uniqueKeysWithValues: versions.map { version in
            (version.tabId, VersionMarks(
                isOwn: store.isSignedIn && version.contributorUserName == "you",
                isFavorite: store.isFavorite(version.tabId),
                inPlaylist: listed.contains(version.tabId),
                hasNewResponse: answered.contains(version.tabId)
            ))
        })
        state.drafts = store.drafts.filter { $0.songId == tab.songId }
        if let entryId, let entry = store.entry(entryId) {
            state.playlist = TabPlaylistUiState(title: store.playlist(entry.entry.playlistId)?.title ?? "", nextEntryId: entry.entry.nextEntryId, previousEntryId: entry.entry.prevEntryId)
        }
        state.myRating = store.ratings[tab.tabId]
        state.canRate = store.isSignedIn
        state.signInPrompt = signInPrompt
        state.myNote = store.notes[tab.tabId]
        // the fake's user writes tabs as "you"
        state.isOwnTab = store.isSignedIn && tab.contributorUserName == "you"
        state.canEditOwn = state.isOwnTab && ["private", "pending", "rejected"].contains(tab.status)
        state.isAdmin = store.hasAdminRole && settings.adminMode
        // the limits are Kotlin's (`FixLimit.of`)
        state.fixLimit = .anyMistake
        if let response = store.reviewResponses.first(where: { $0.tabId == tab.tabId }) {
            state.reviewCard = ReviewCardUiState(outcome: response.outcome, reason: response.reason)
        }
        state.fontSizeSp = shownFontSize
        state.fitSongOnPage = settings.fitSongOnPage
        state.songTooLongToFit = settings.fitSongOnPage && tooLongToFit
        state.songColumns = settings.songColumns
        state.compactSpacing = settings.compactSpacing
        state.fontStyle = settings.fontStyle
        state.immersiveMode = settings.immersiveMode(isPlus: store.hasPro)
        state.pageTurnerMode = store.hasPro ? settings.pageTurnerMode : .off
        state.pageTurnerNeedsPro = !store.hasPro && store.proAvailable && settings.pageTurnerMode != .off

        var autoscroll = self.autoscroll
        autoscroll.mode = settings.autoscrollMode
        autoscroll.buttonOpacity = settings.autoscrollButtonOpacity
        if autoscroll.mode == .followChords && !autoscroll.paused { autoscroll.followStatus = .following }
        state.autoscroll = autoscroll

        var chords = TabChordsUiState()
        chords.instrument = instrument
        chords.tuning = chordTuning
        chords.useFlats = settings.useFlats
        chords.chordNotation = settings.chordNotation
        chords.isPlus = store.hasPro
        chords.proAvailable = store.proAvailable
        chords.pinnedInPortrait = settings.pinChords
        chords.pinnedInLandscape = settings.pinChordsInLandscape
        chords.pinnedColumns = settings.pinnedChordColumns
        chords.pinnedRows = settings.pinnedChordRows
        let names = chordNames
        if instrument == .piano {
            chords.pinnedPianoChords = names.compactMap { SampleChords.pianoVoicings(chord: $0).first }
        } else {
            chords.pinnedVariations = names.compactMap { SampleChords.variations(chord: $0, instrument: instrument).first }
        }
        var simplify = SimplifyChordsUiState()
        simplify.level = settings.chordSimplifyLevel
        simplify.customize = settings.chordSimplifyCustom
        simplify.isPlus = store.hasPro
        simplify.proAvailable = store.proAvailable
        simplify.notation = settings.chordNotation
        chords.simplify = simplify
        state.chords = chords

        state.chordDetails = chordDetails
        state.playlistChecklist = store.checklist(store.playlists, tabIds: [tab.tabId])
        state.tagChecklist = store.tagChecklist(tabIds: [tab.tabId])
        state.chordSequence = sequence
        state.calibration = calibration
        state.currentChord = (calibration?.eventIndex ?? currentChordIndex).flatMap { i in sequence.events.indices.contains(i) ? sequence.events[i] : nil }
        state.userMessage = userMessage
        state.fillDerivedValues(customization: store.settings.chordCustomization, isSharingOn: store.isSignedIn && store.isPlus)
        return state
    }

    /// The tab's chords as shown, in the order they first appear
    private var chordNames: [String] {
        var seen = Set<String>()
        return sequence.events.map(\.name).filter { seen.insert($0).inserted }
    }

    private var sequence: ChordSequence {
        var events: [ChordEvent] = []
        for (blockIndex, block) in content.enumerated() {
            for span in block.spans {
                if case .chord(let name, _, _) = span.kind {
                    events.append(ChordEvent(index: events.count, blockIndex: blockIndex, charOffset: span.start, name: name))
                }
            }
        }
        return ChordSequence(events: events, sectionStarts: [])
    }

    private func refreshContent() {
        guard let tab else { content = []; return }
        let text = TabContentParser.transpose(tab.content, halfSteps: transpose, useFlats: store.settings.useFlats)
        let written = TabContentParser.parse(text)
        guard store.settings.chordSimplifyLevel < SimplifyChordsUiState.originalLevel else { content = written; return }
        var originals = FakeTabViewModel.chordNames(written)[...]
        content = TabContentParser.parse(FakeTabViewModel.simplify(text, level: store.settings.chordSimplifyLevel)).map { block in
            var block = block
            // simplifying here never removes a chord, so they're in the same order
            block.spans = block.spans.map { span in
                guard case .chord(let name, let inline, _) = span.kind, let original = originals.popFirst() else { return span }
                return TabSpan(start: span.start, end: span.end, kind: .chord(name: name, inline: inline, original: original == name ? nil : original))
            }
            return block
        }
    }

    /// The name of each chord in `blocks`, in order
    private static func chordNames(_ blocks: [TabContentBlock]) -> [String] {
        blocks.flatMap(\.spans).compactMap { span in
            if case .chord(let name, _, _) = span.kind { return name }
            return nil
        }
    }

    /// A rough stand-in for `ChordSimplifier`: levels 0 and 1 drop everything but the root (and "m" at level 1)
    static func simplify(_ content: String, level: Int) -> String {
        let regex = try! NSRegularExpression(pattern: "\\{ch:([A-G][#b]?)(m(?!aj))?([^}/]*)(/[^}]*)?\\}")
        let template: String
        switch level {
        case 0: template = "{ch:$1}"
        case 1: template = "{ch:$1$2}"
        case 2: template = "{ch:$1$2$3}"
        default: template = "{ch:$1$2$3$4}"
        }
        return regex.stringByReplacingMatches(in: content, range: NSRange(location: 0, length: (content as NSString).length), withTemplate: template)
    }

    // MARK: events

    public func onExport(format: TabFileFormat, exportFile: URL) {
        guard let tab else { return }
        let accessing = exportFile.startAccessingSecurityScopedResource()
        defer { if accessing { exportFile.stopAccessingSecurityScopedResource() } }
        do {
            let data: Data
            switch format {
            case .pdf: data = pdf?.pdf(title: tab.songName, artist: tab.artistName, content: content, notation: store.settings.chordNotation) ?? Data()
            case .chordPro: data = Data(("{title: \(tab.songName)}\n{artist: \(tab.artistName)}\n" + tab.content).utf8)
            case .ultimateGuitar: data = Data(tab.content.utf8)
            case .plainText: data = Data(content.map(\.text).joined(separator: "\n\n").utf8)
            }
            try data.write(to: exportFile)
            userMessage = UserMessage(format == .pdf ? .messagePdfExportSuccess : .messageExportSuccess)
        } catch {
            userMessage = UserMessage(format == .pdf ? .messagePdfExportFailed : .messageExportFailed, isError: true)
        }
    }

    public func sendFeedback(message: String, email: String?) { userMessage = UserMessage(.messageFeedbackSent) }
    public func onUserMessageShown() { userMessage = nil }
    public func onPageTurnerNeedsPro() {
        if userMessage == nil { userMessage = UserMessage(.messagePageTurnerProNeeded, action: .getPro, secondaryAction: .turnOffPageTurner) }
    }

    public func onTransposeResetClick() { transpose = 0; refreshContent() }
    public func onTransposeUpClick() { transpose = transpose >= 11 ? -11 : transpose + 1; refreshContent() }
    public func onTransposeDownClick() { transpose = transpose <= -11 ? 11 : transpose - 1; refreshContent() }
    public func onKeyChosen(steps: Int) { transpose = steps; refreshContent() }
    /// The fakes have every version from the start
    public func onVersionsOpened() {}

    public func onReload() {
        let before = (fontSize: fontSize, sliderPosition: autoscroll.sliderPosition, transpose: transpose)
        let defaults = (fontSize: FakeTabViewModel.defaultFontSize, sliderPosition: AutoscrollUiState().sliderPosition)
        let zoom = before.fontSize != defaults.fontSize, speed = before.sliderPosition != defaults.sliderPosition, key = before.transpose != 0
        fontSize = defaults.fontSize
        autoscroll.sliderPosition = defaults.sliderPosition
        transpose = 0
        refreshContent()
        let message: MessageKey? = switch (zoom, speed, key) {
        case (true, true, true): .messageTabReloadedResetAll
        case (true, true, false): .messageTabReloadedResetZoomSpeed
        case (true, false, true): .messageTabReloadedResetZoomTranspose
        case (false, true, true): .messageTabReloadedResetSpeedTranspose
        case (true, false, false): .messageTabReloadedResetZoom
        case (false, true, false): .messageTabReloadedResetSpeed
        case (false, false, true): .messageTabReloadedResetTranspose
        case (false, false, false): nil
        }
        beforeReload = message == nil ? nil : before
        userMessage = message.map { UserMessage($0, action: .undoReloadReset) } ?? UserMessage(.messageTabReloaded)
    }

    /// The text size a tab starts at before it's zoomed, in sp
    private static let defaultFontSize = 14.0

    public func onChordClick(chord: String, original: String?) {
        showChord(chord, simplified: original.map { SimplifiedChordUiState(simpler: chord, original: $0, showsOriginal: false) })
    }

    public func onChordDetailsOriginalChange(showOriginal: Bool) {
        guard var simplified = chordDetails?.simplified else { return }
        simplified.showsOriginal = showOriginal
        showChord(showOriginal ? simplified.original : simplified.simpler, simplified: simplified)
    }

    private func showChord(_ chord: String, simplified: SimplifiedChordUiState?) {
        let instrument = self.instrument
        if instrument == .piano {
            chordDetails = ChordDetailsUiState(chord: chord, pianoVoicings: SampleChords.pianoVoicings(chord: chord), loadingState: .success, simplified: simplified)
        } else {
            let variations = SampleChords.variations(chord: chord, instrument: instrument)
            chordDetails = ChordDetailsUiState(chord: chord, variations: variations, loadingState: variations.isEmpty ? .error(message: .messageChordLoadFailed, errorDetails: chord) : .success, simplified: simplified)
        }
    }

    public func onChordDetailsDismiss() { chordDetails = nil }

    public func onAutoscrollSliderValueChange(newValue: Double) { autoscroll.sliderPosition = min(max(newValue, 0), 1) }
    public func onAutoscrollSliderValueChangeFinished() {}
    public func onAutoscrollButtonClick() {
        // while casting it's the TV's autoscroll, which the phone follows
        if state.castRemote != nil {
            castAutoscrolling.toggle()
            return
        }
        autoscroll.paused.toggle()
        if store.settings.autoscrollMode == .followChords { currentChordIndex = autoscroll.paused ? nil : (currentChordIndex ?? 0) }
    }
    public func onScreenShown() { store.tabScreens.insert(ObjectIdentifier(self)) }
    public func onScreenHidden() {
        store.tabScreens.remove(ObjectIdentifier(self))
        autoscrollsAfterSignIn = false
        autoscroll.paused = true
    }

    public func onCastStop() { store.castingTo = nil }
    public func onCastRetry() {}
    public func onCastAutoscroll(running: Bool) { castAutoscrolling = running }
    public func onCastAutoscrollSpeed(speed: Double) { autoscroll.sliderPosition = speed }
    public func onCastScrollPage(forward: Bool) { castProgress = min(max(castProgress + (forward ? 0.1 : -0.1), 0), 1) }
    public func onCastScrolledTo(position: Double, percent: Double) { castProgress = percent }
    public func onCastTranspose(halfSteps: Int) { if halfSteps > 0 { onTransposeUpClick() } else { onTransposeDownClick() } }
    public func onCastSimplify(enabled: Bool) { castSimplified = enabled }
    public func onCastZoom(bigger: Bool) {}
    public func onAutoscrollModeChange(mode: AutoscrollMode) {
        if mode == .followChords && autoscroll.followChordsNeedsSignIn {
            store.onSignedIn = { [store] in store.settings.autoscrollMode = mode }
            askToSignIn("smart_scroll_sign_in_prompt")
            return
        }
        store.settings.autoscrollMode = mode
        autoscroll.paused = true
    }
    public func startListening() {}
    public func stopListening() {}

    public func onMicrophonePermissionResult(granted: Bool) {
        if !granted {
            autoscroll.paused = true
            userMessage = UserMessage(.messageChordFollowNeedsMicrophone, isError: true)
        }
    }
    public func onFollowPositionSet(eventIndex: Int) {
        if calibration != nil { moveCalibration(to: eventIndex) } else { currentChordIndex = eventIndex }
    }

    public func onFollowPositionTapped(eventIndex: Int, precision: SeekPrecision) {
        onFollowPositionSet(eventIndex: eventIndex)
        guard precision == .exact, !store.settings.chordFollowTapTipShown else { return }
        store.settings.chordFollowTapTipShown = true
        userMessage = UserMessage(.messageChordFollowTapTip)
    }

    public func onFollowVisibleRangeChanged(lastVisibleEventIndex: Int?) {}

    public func onUserMessageAction(action: UserMessage.Action) {
        switch action {
        case .calibrateChordFollowing: startCalibration()
        case .undoReloadReset:
            guard let before = beforeReload else { return }
            beforeReload = nil
            fontSize = before.fontSize
            autoscroll.sliderPosition = before.sliderPosition
            transpose = before.transpose
            refreshContent()
        case .turnOffPageTurner: store.settings.pageTurnerMode = .off
        // the screen opens the account and sign-in screens itself, and nothing on this screen posts the others
        case .getPro, .undoDelete, .turnOffVolumeKeys: break
        }
    }

    private func startCalibration() {
        guard calibration == nil, !sequence.events.isEmpty else { return }
        calibration = ChordCalibrationUiState()
        moveCalibration(to: min(currentChordIndex ?? 0, sequence.events.count - 1))
    }

    /// Puts the calibration on the chord at `index`, naming it and the next different one
    private func moveCalibration(to index: Int) {
        let events = sequence.events
        guard events.indices.contains(index) else { return }
        calibration?.eventIndex = index
        calibration?.chord = events[index].name
        calibration?.nextChord = nextDifferentChord(after: index).map { events[$0].name }
    }

    /// The index of the next chord with another name than the one at `index`, or nil if there's none
    private func nextDifferentChord(after index: Int) -> Int? {
        let events = sequence.events
        return events.indices.first { $0 > index && events[$0].name != events[index].name }
    }

    /// Unlike the Kotlin one, finishing needs only enough chord changes, not 20 seconds of sound
    public func onCalibrationNext() {
        guard let current = calibration, !current.fitting, let next = nextDifferentChord(after: current.eventIndex) else { return }
        moveCalibration(to: next)
        guard var c = calibration else { return }
        c.chordChanges += 1
        c.canFinish = c.chordChanges >= c.minChordChanges
        calibration = c
    }

    public func onCalibrationDone() {
        guard let c = calibration, c.canFinish else { return }
        currentChordIndex = c.eventIndex
        calibration = nil
        userMessage = UserMessage(.messageChordFollowCalibrated)
    }

    public func onCalibrationCancel() {
        guard calibration?.fitting == false else { return }
        calibration = nil
    }

    public func onFavoriteButtonClick() {
        guard let tab else { return }
        store.toggleFavorite(tab.tabId, transpose: transpose)
    }

    public func onRate(stars: Int) {
        guard let tab else { return }
        let rate = { [store] in store.ratings[tab.tabId] = min(max(stars, 1), 5) }
        if store.isSignedIn { return rate() }
        store.onSignedIn = rate
        askToSignIn("sign_in_prompt_rate")
    }

    /// Shows the popup asking to sign in with the string `prompt`; autoscroll waits meanwhile
    private func askToSignIn(_ prompt: String) {
        if !autoscroll.paused { autoscrollsAfterSignIn = true }
        autoscroll.paused = true
        signInPrompt = prompt
    }

    public func onSignInPromptClosed() {
        signInPrompt = nil
        // done already if they signed in
        store.onSignedIn = nil
        if autoscrollsAfterSignIn { autoscroll.paused = false }
        autoscrollsAfterSignIn = false
    }

    public func onSaveNote(text: String) {
        guard let tab else { return }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        store.notes[tab.tabId] = trimmed.isEmpty ? nil : trimmed
        if !store.isSignedIn && !trimmed.isEmpty && !store.savesNotesOnDevice { askToSignIn("sign_in_prompt_note") }
    }

    public func onSaveNotesOnDevice() {
        onSignInPromptClosed()
        store.savesNotesOnDevice = true
    }

    public func onDeleteLeftoverNote() {}

    public func onRetryNote() {}

    public func onPlaylistsChanged(add: [Playlist], remove: [Playlist]) {
        guard let tab, !(add.isEmpty && remove.isEmpty) else { return }
        userMessage = store.changePlaylists(songs: [(tabId: tab.tabId, transpose: transpose)], add: add, remove: remove)
    }

    public func onTagsChanged(change: TagChange) {
        if let tab { userMessage = store.changeTags(tabIds: [tab.tabId], change: change) }
    }

    public func onCreatePlaylist(title: String, description: String) { store.createPlaylist(title: title, description: description) }

    /// Multiplies the current size by [zoomFactor], as `TabViewModel.onZoom` does, so the screen sends each event's change
    public func onZoom(zoomFactor: Double) {
        zoom(to: shownFontSize * zoomFactor)
    }

    /// The size the tab is shown at: the one it fits on the page at, or the one zoomed to
    private var shownFontSize: Double { store.settings.fitSongOnPage ? fittedFontSize ?? fontSize : fontSize }

    /// Shows the text `size` big, and stops fitting songs on the page
    private func zoom(to size: Double) {
        fontSize = min(max(size, 8), 40)
        onFitSongOnPageChange(fit: false)
    }

    public func onSongColumnsChange(columns: SongColumns) { store.settings.songColumns = columns }

    public func onCompactSpacingChange(compact: Bool) { store.settings.compactSpacing = compact }

    public func onFitSongOnPageChange(fit: Bool) {
        store.settings.fitSongOnPage = fit
        if !fit {
            fittedFontSize = nil
            tooLongToFit = false
        }
    }

    public func onFitTextSize(fontSizeSp: Double?) {
        guard store.settings.fitSongOnPage else { return }
        fittedFontSize = fontSizeSp
        tooLongToFit = fontSizeSp == nil
    }

    public func onZoomFinished() {
        store.settings.fontSizeSp = fontSize
    }

    public func onZoomReset() {
        zoom(to: FakeTabViewModel.defaultFontSize)
        onZoomFinished()
    }

    public func onKeyboardSpeedStep(faster: Bool) {
        onAutoscrollSliderValueChange(newValue: ((autoscroll.sliderPosition * 50).rounded() + (faster ? 1 : -1)) / 50)
    }

    /// The chords' instrument: a Pro one falls back to guitar without Pro, as `TabViewModel.instrument` does
    private var instrument: Instrument {
        let preferred = store.settings.instrument
        return preferred.isPlus && !store.hasPro ? .guitar : preferred
    }

    /// The tuning chosen for `instrument`, or its standard one when that needs Pro the user doesn't have
    /// (`Settings.chordTuning`)
    private var chordTuning: ChordTuning? {
        let instrument = self.instrument
        if let saved = store.settings.chordTuning, saved.instrument == instrument, saved.isAvailable(isPlus: store.hasPro) { return saved }
        return ChordTuning.standard(instrument)
    }

    public func onFontStyleChange(style: FontStyle) { store.settings.fontStyle = style }
    public func onViewModeChange(mode: TabViewMode) { store.settings.viewMode = mode }

    public func onInstrumentSelected(instrument: Instrument) {
        guard !instrument.isPlus || store.hasPro else { return }
        store.settings.instrument = instrument
        store.settings.chordTuning = ChordTuning.standard(instrument)
        if let details = chordDetails { showChord(details.chord, simplified: details.simplified) }
    }

    public func onTuningSelected(tuning: ChordTuning) {
        guard tuning.isAvailable(isPlus: store.hasPro) else { return }
        store.settings.chordTuning = tuning
    }
    public func onUseFlatsToggled(useFlats: Bool, from: UseFlatsToggleLocation) { store.settings.useFlats = useFlats; refreshContent() }
    public func onChordNotationChange(notation: ChordNotation) { store.settings.chordNotation = notation }
    public func onChordsPinnedToggled(pinChords: Bool, landscape: Bool) {
        if landscape { store.settings.pinChordsInLandscape = pinChords } else { store.settings.pinChords = pinChords }
    }
    public func onPinnedChordColumnsChange(columns: Int) { store.settings.pinnedChordColumns = columns }
    public func onPinnedChordRowsChange(rows: Int) { store.settings.pinnedChordRows = rows }
    public func onSimplifyOpened() {}
    public func onSimplifyLevelChange(level: Int) {
        store.settings.chordSimplifyLevel = min(max(level, 0), 4)
        store.settings.chordCustomization = ChordCustomization()
        refreshContent()
    }
    public func onSimplifyCustomizeToggled(customize: Bool) { store.settings.chordSimplifyCustom = customize }
    public func onSimplifyQualityToggled(quality: ChordQuality, keep: Bool) {
        guard store.hasPro else { return }
        var c = store.settings.chordCustomization
        if keep { c.added.insert(quality); c.removed.remove(quality) } else { c.added.remove(quality); c.removed.insert(quality) }
        store.settings.chordCustomization = c
    }
    public func onSimplifyKeepBassToggled(keep: Bool) { if store.hasPro { store.settings.chordCustomization.keepBass = keep } }
    public func onSimplifyKeepRepeatsToggled(keep: Bool) { if store.hasPro { store.settings.chordCustomization.keepRepeats = keep } }
}
