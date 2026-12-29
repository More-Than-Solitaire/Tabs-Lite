import AVFAudio
import SharedStubs
import SwiftUI
import UniformTypeIdentifiers

/// A tab (`TabScreen.kt`), shared by `Route.tab` and `Route.playlistEntry`: its details, transposing and
/// simplifying, the content with tappable chords, pinch to zoom, autoscroll, and the playlist's previous and
/// next songs. The screen stays on while it's open.
struct TabScreen: View {
    let viewModel: any TabViewModeling
    /// Joining a private tab opened from an invite link, or nil if it wasn't opened from one
    var join: (any JoinViewModeling)? = nil
    /// Makes the share sheet's ViewModel for a private tab, by its ID
    var makeSharing: ((String) -> any TabSharingViewModeling)? = nil
    /// Closes the screen once the user has deleted their own tab
    var onDeleted: () -> Void = {}
    @Environment(Router.self) private var router
    /// The join sheet, open at first when the tab was opened from an invite link
    @State private var showingJoin = true
    @State private var showingShare = false
    @State private var autoscroll = AutoscrollDriver()
    @State private var followChords = FollowChordsScroller()
    /// Keeps the tab in step with the TV's while casting
    @State private var castSync = CastScrollSyncer()
    /// Whether the remote shows all its controls, rather than just its bar: pulled up when casting starts, and when
    /// the tab was opened from the cast bar
    @State private var remoteExpanded = false
    @State private var showingSimplify = false
    /// What was just picked that needs Pro (the key of a string), or nil
    @State private var proNeeded: String?
    @State private var showingPlaylists = false
    @State private var showingTags = false
    @State private var showingNote = false
    /// The choice between a new version and a fix
    @State private var showingEditChoice = false
    @State private var showingFeedback = false
    /// Asking before deleting the user's own tab
    @State private var confirmingDelete = false
    @State private var exporting = false
    /// What the exporter is saving the tab as. Kept apart from `exporting`, which SwiftUI clears before it reports the file.
    @State private var exportFormat = TabFileFormat.pdf
    /// The space for the tab, under the bars too, which says whether the pinned chords go down the side
    @State private var space = CGSize.zero
    /// The part of it the tab scrolls in, clear of the pinned chords and of the bars, even while those are hidden
    @State private var page = CGSize.zero
    /// How tall what's above the song is, which the columns after the first leave as much room for
    @State private var headerHeight: CGFloat = 0
    /// The ID of the tab that has its size, when songs are fitted on the page (`SongFitter`)
    @State private var sizedTabId: String?
    @State private var showingTextAndLayout = false
    @FocusState private var focused: Bool
    /// Whether Tab was pressed here, which page turners and foot pedals don't have
    @State private var usesKeyboard = false
    /// Whether autoscroll just started, or the user tapped or scrolled the tab while it autoscrolls, which shows its
    /// controls and the hidden bars for a moment
    @State private var controlsRevealed = false
    @State private var hidingControls: Task<Void, Never>?
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOverEnabled
    @Environment(\.accessibilitySwitchControlEnabled) private var switchControlEnabled
    /// Whether this screen is the one showing, so only it takes the Tab menu's keyboard shortcuts
    @State private var showing = false
    /// The pinch in progress, reset when it ends or is cancelled
    @GestureState private var pinch = PinchZoom()
    @Environment(\.scenePhase) private var scenePhase

    private var state: TabUiState { viewModel.state }

    // split into parts so the Swift compiler type-checks it in reasonable time
    var body: some View {
        keyboardHandling(sheets(lifecycle(screen)))
            .deletesOwnTab(isPresented: $confirmingDelete, isDeleted: state.isTabDeleted, onDelete: { viewModel.onDeleteTab() }, onDeleted: onDeleted)
    }

    private var screen: some View {
        Group {
            if let tab = state.tab {
                content(tab)
            } else if let error = L.error(state.loadingState), !state.isTabDeleted {
                ContentUnavailableView {
                    Label(L.s("error"), systemImage: "exclamationmark.triangle")
                } description: {
                    Text(error)
                } actions: {
                    // a private tab opened from an invite can't be read until the user joins it
                    if case .error(.messageTabJoinToOpen, _) = state.loadingState, join != nil {
                        Button(L.s("action_join_shared")) { showingJoin = true }
                            .buttonStyle(.tintProminent)
                    }
                    Button(L.s("generic_action_reload")) { viewModel.onReload() }
                }
            } else {
                ProgressView()
            }
        }
        // while casting it names the song on the TV, which somebody may have picked there
        .navigationTitle(state.castRemote == nil ? "" : state.castTitle)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { toolbarItems }
        .toolbar(barsHidden ? .hidden : .automatic, for: .navigationBar)
        // the tab bar would cover the music, as in the editor; beside a list it's how the user gets around
        .toolbar(barsHidden || !router.isSplit ? .hidden : .automatic, for: .tabBar)
        .statusBarHidden(statusBarHidden)
        .persistentSystemOverlays(statusBarHidden ? .hidden : .automatic)
        .focusedSceneValue(\.tabCommands, showing && state.tab != nil ? keyboardCommands : nil)
    }

    private func lifecycle(_ view: some View) -> some View {
        view
        .onAppear {
            showing = true
            autoscroll.onUserTouch = { revealControls() }
            viewModel.onScreenShown()
            if router.openRemote {
                router.openRemote = false
                remoteExpanded = true
            }
            syncWithTv()
            if let level = LaunchArguments.current.simplifyLevel { viewModel.onSimplifyLevelChange(level: level) }
            if let chord = LaunchArguments.current.openChord {
                viewModel.onChordClick(chord: chord, original: LaunchArguments.current.openChordOriginal)
            }
            if let mode = LaunchArguments.current.viewMode { viewModel.onViewModeChange(mode: mode) }
            if LaunchArguments.current.sheet == .simplify { showingSimplify = true }
            if LaunchArguments.current.sheet == .textAndLayout { showingTextAndLayout = true }
            if LaunchArguments.current.sheet == .editTab { showingEditChoice = true }
            if LaunchArguments.current.sheet == .tags { showingTags = true }
            if LaunchArguments.current.sheet == .remote { remoteExpanded = true }
            if LaunchArguments.current.sheet == .shareTab && state.sharesPrivateTab { showingShare = true }
        }
        .onDisappear {
            showing = false
            pause()
            castSync.stop()
        }
        .onChange(of: state.castRemote?.isConnecting == true) { _, connecting in if connecting { remoteExpanded = true } }
        .onChange(of: state.castRemote) { _, _ in syncWithTv() }
        .onChange(of: state.tab?.tabId) { _, _ in syncWithTv() }
        .keepsScreenOn()
        // in the background, pause as Android does on ON_STOP; timed autoscroll stays paused on coming back
        .onChange(of: scenePhase) { old, phase in
            guard showing else { return }
            if phase == .background {
                pause()
            } else if phase == .active {
                // from the background, or from behind the app switcher on the way there
                viewModel.onScreenShown()
            }
            if phase == .active, old == .background {
                // the microphone may have been allowed in Settings meanwhile
                listenIfAllowed()
            }
        }
        .onChange(of: state.autoscroll.paused, initial: true) { _, _ in
            updateAutoscroll()
            hidingControls?.cancel()
            controlsRevealed = false
            revealControls()
        }
        // switching to following chords stops timed scrolling, and refusing the microphone falls back to timed
        // scrolling while still playing
        .onChange(of: state.autoscroll.mode) { _, _ in updateAutoscroll() }
        .onChange(of: state.autoscroll.shownDelayMs) { _, delayMs in
            autoscroll.pointsPerSecond = Autoscroll.pointsPerSecond(delayMs: delayMs)
        }
        .onChange(of: state.wantsMicrophone) { _, wants in
            if wants { requestMicrophone() } else { viewModel.stopListening() }
        }
    }

    private func sheets(_ view: some View) -> some View {
        view
        .sheet(isPresented: Binding(get: { state.chordDetails != nil }, set: { if !$0 { viewModel.onChordDetailsDismiss() } })) {
            if let details = state.chordDetails {
                ChordSheet(details: details, chords: state.chords, landscape: landscape, viewModel: viewModel) {
                    viewModel.onChordDetailsDismiss()
                    router.push(.account)
                }
            }
        }
        .sheet(isPresented: $showingSimplify) {
            SimplifyChordsSheet(simplify: state.chords.simplify, viewModel: viewModel) {
                showingSimplify = false
                router.push(.account)
            }
        }
        .sheet(isPresented: $showingTextAndLayout) {
            TextAndLayoutSheet(viewModel: viewModel, mostColumns: TabColumnsLayout.mostColumns(width: widthBesideChords))
        }
        .proNeededAlert($proNeeded) { router.push(.account) }
        .sheet(isPresented: $showingPlaylists) {
            PlaylistChecklistSheet(
                checklist: state.playlistChecklist,
                onCreate: { viewModel.onCreatePlaylist(title: $0, description: $1) },
                onDone: { viewModel.onPlaylistsChanged(add: $0, remove: $1) }
            )
        }
        .sheet(isPresented: $showingTags) {
            TagsSheet(checklist: state.tagChecklist) { viewModel.onTagsChanged(change: $0) }
        }
        .sheet(isPresented: $showingNote) {
            NoteSheet(initial: state.myNote ?? "") { viewModel.onSaveNote(text: $0) }
        }
        .sheet(isPresented: $showingEditChoice) {
            if let tab = state.tab {
                NewVersionOrFixSheet(
                    limit: state.fixLimit ?? .anyMistake,
                    onNewVersion: {
                        showingEditChoice = false
                        router.push(.createTabContent(songId: tab.songId, tabId: tab.tabId, editTabId: nil, importUri: nil))
                    },
                    // a tab that isn't on the server any more can't be fixed
                    onFix: tab.status == SharedStubs.Tab.statusGone ? nil : {
                        showingEditChoice = false
                        router.push(.createTabContent(songId: tab.songId, tabId: nil, editTabId: tab.tabId, importUri: nil))
                    }
                )
            }
        }
        .sheet(isPresented: $showingFeedback) {
            FeedbackSheet(title: L.s(state.castRemote != nil ? "feedback_title_cast" : "feedback_title_tab")) { viewModel.sendFeedback(message: $0, email: $1) }
        }
        .sheet(isPresented: $showingShare) {
            if let tab = state.tab, let makeSharing {
                WithViewModel(make: { makeSharing(tab.tabId) }) { sharing in
                    TabShareSheet(
                        viewModel: sharing,
                        onGetPro: {
                            showingShare = false
                            router.push(.account)
                        },
                        onLeft: {
                            showingShare = false
                            viewModel.onReload()
                        }
                    )
                }
            }
        }
        .joinWithInvite(join, isPresented: $showingJoin) { viewModel.onReload() }
        .fileExporter(
            isPresented: $exporting,
            document: ExportPlaceholderDocument(),
            contentType: exportFormat == .pdf ? .pdf : .plainText,
            defaultFilename: exportFilename
        ) { result in
            if case .success(let url) = result { viewModel.onExport(format: exportFormat, exportFile: url) }
        }
    }

    private func keyboardHandling(_ view: some View) -> some View {
        view
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown) { action in
            if action == .getPro { router.push(.account) } else { viewModel.onUserMessageAction(action: action) }
        }
        .background {
            if !takesPageTurner {
                KeyHolder { key in
                    guard key == .escape else { return false }
                    router.escape()
                    return true
                }
                .accessibilityHidden(true)
            }
        }
        .focusable(takesPageTurner)
        .focused($focused)
        .focusEffectDisabled()
        .onKeyPress(keys: [.downArrow, .rightArrow, .pageDown, .space]) { pageTurner(forward: true, press: $0) }
        .onKeyPress(keys: [.upArrow, .leftArrow, .pageUp]) { pageTurner(forward: false, press: $0) }
        // only a keyboard has Tab, so its keys aren't a page turner's from then on
        .onKeyPress(.tab) {
            usesKeyboard = true
            return .ignored
        }
        .onKeyPress(keys: HeldKey.escapeKeys) { _ in
            router.escape()
            return .handled
        }
        // picking songs in the list beside the tab took the keyboard
        .onReceive(NotificationCenter.default.publisher(for: .keyHolderLeft)) { _ in
            if takesPageTurner { focused = true }
        }
        // the page turner mode is loaded after the screen appears, and can change in settings
        .onChange(of: takesPageTurner, initial: true) { _, takes in focused = takes }
    }

    /// Whether a page turner press does something, if only saying that it needs Pro
    private var takesPageTurner: Bool { state.pageTurnerMode != .off || state.pageTurnerNeedsPro }

    /// Scrolls the tab along with the TV's while it shows this tab, and the TV with it
    private func syncWithTv() {
        castSync.driver = autoscroll
        castSync.onScrolledTo = { [viewModel] in viewModel.onCastScrolledTo(position: $0, percent: $1) }
        castSync.update(remote: showing ? state.castRemote : nil, tabId: state.tab?.tabId)
    }

    /// Whether the autoscroll button and the bars are kept shown while the tab autoscrolls. Always for someone who
    /// can't tap the tab to bring them back.
    private var controlsShown: Bool { controlsRevealed || voiceOverEnabled || switchControlEnabled }
    /// Whether the status bar and the home indicator are hidden: as immersive mode says, except while the controls are
    /// shown over autoscroll
    private var statusBarHidden: Bool { barsHidden || (state.immersiveMode == .always && state.autoscroll.paused) }
    /// Whether the toolbars are hidden: only while autoscrolling, since Back and the menu are in them
    private var barsHidden: Bool { state.immersiveMode != .off && !state.autoscroll.paused && !controlsShown }

    /// Shows the autoscroll controls and the bars for a few seconds, if the tab is autoscrolling: with the bars hidden
    /// and the button faded out, it's the only way to stop
    private func revealControls() {
        guard !state.autoscroll.paused else { return }
        withAnimation { controlsRevealed = true }
        hidingControls?.cancel()
        hidingControls = Task { @MainActor in
            do { try await Task.sleep(nanoseconds: 4_000_000_000) } catch { return }
            withAnimation { controlsRevealed = false }
        }
    }

    /// Portrait and landscape each remember whether the chords are pinned
    private var landscape: Bool { TabPageLayout.isLandscape(width: space.width, height: space.height) }
    private var chordsPinned: Bool { state.chords.isPinned(landscape: landscape) && state.showsChords }
    /// Whether the pinned chords go down the side: in landscape, and beside columns, which leave no place for them on top
    private var chordsInRail: Bool {
        chordsPinned && (TabPageLayout.chordsInRail(width: space.width, height: space.height)
            || (state.songColumns != .one && TabColumnsLayout.mostColumns(width: widthBesideChords) > 1))
    }
    /// The margins at the sides of the tab
    private static let sideMargin: CGFloat = 16
    /// The width left for the tab beside the narrowest rail of pinned chords, or without one if none are pinned
    private var widthBesideChords: CGFloat {
        space.width - 2 * Self.sideMargin - (chordsPinned ? ChordRail.narrowestWidth(state.chords.instrument) : 0)
    }
    private var spacing: TabSpacing { state.compactSpacing ? .compact : .normal }
    /// The room for the song on the page
    private var songPage: CGSize { CGSize(width: max(page.width - 2 * Self.sideMargin, 0), height: page.height) }
    /// The columns the song is in. Counted for the text size before a pinch until that ends, so they don't jump under the fingers.
    private var columns: TabColumnsLayout {
        let textSize = TabContentView.pointSize(state.fontSizeSp)
        return TabColumnsLayout(
            chosen: state.songColumns,
            page: songPage,
            textSize: textSize,
            countedTextSize: pinch.startSize.map { TabContentView.pointSize($0) },
            longestFixedLine: state.songColumns == .auto ? TabLineLayout.longestFixedLine(state.content) : 0,
            overlap: spacing.chordLineHeight(textSize)
        )
    }
    /// Whether the song is still waiting for its size to fit on the page, so shouldn't be seen yet
    private var isSizing: Bool { state.fitSongOnPage && sizedTabId != state.tab?.tabId && !state.content.isEmpty }

    private func content(_ tab: Tab) -> some View {
        ScrollViewReader { proxy in
            scrollingContent(tab)
                // keep the chord being played in view while following chords
                .onChange(of: state.wantsMicrophone, initial: true) { _, following in
                    if following {
                        followChords.start(driver: autoscroll, sequence: state.chordSequence) { viewModel.onFollowPositionSet(eventIndex: $0) }
                        followChords.reportLastVisible(driver: autoscroll, sequence: state.chordSequence) {
                            viewModel.onFollowVisibleRangeChanged(lastVisibleEventIndex: $0)
                        }
                    }
                }
                .onChange(of: state.currentChord) { _, chord in
                    guard state.wantsMicrophone, let chord else { return }
                    followChords.follow(
                        chord,
                        blocks: state.content,
                        sequence: state.chordSequence,
                        driver: autoscroll,
                        proxy: proxy
                    ) { viewModel.onFollowPositionSet(eventIndex: $0) }
                    followChords.reportLastVisible(driver: autoscroll, sequence: state.chordSequence) {
                        viewModel.onFollowVisibleRangeChanged(lastVisibleEventIndex: $0)
                    }
                }
        }
        .background { SpaceReader(space: $space) }
        .barsStayOpaque(chordsInRail)
    }

    /// What's above the song: its details, its place in review, and transposing it
    private func aboveSong(_ tab: Tab) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            TabHeader(
                state: state,
                tab: tab,
                viewModel: viewModel,
                onArtist: { router.push(.artistSongs(artistId: tab.artistId)) },
                onVersion: { router.swapToTab(tabId: $0.tabId) },
                onDraft: { router.openDraft($0) },
                onSignIn: { router.push(.signIn) },
                onEditNote: { showingNote = true },
                onEditTags: { showingTags = true }
            )
            if let card = state.reviewCard {
                ReviewResponseCard(
                    card: card,
                    isBusy: state.isChangingStatus,
                    viewModel: viewModel,
                    onResubmit: {
                        router.push(.createTabContent(songId: tab.songId, tabId: nil, editTabId: tab.tabId, importUri: nil, editOwn: card.outcome == .tabDeclined))
                    },
                    showsOwnFix: state.ownFix == .declined
                )
            } else if state.isOwnTab, tab.status == SharedStubs.Tab.statusRejected, let status = tab.reviewStatus {
                status.font(.footnote.weight(.medium)).foregroundStyle(.secondary)
            }
            if state.ownFix == .pending {
                Label(L.s(state.isReviewSlow ? "message_own_fix_slow_review" : "message_own_fix_pending"), systemImage: "info.circle")
                    .font(.footnote).foregroundStyle(.secondary)
            } else if state.isReviewSlow {
                Label(L.s("message_own_tab_slow_review"), systemImage: "info.circle").font(.footnote).foregroundStyle(.secondary)
            }
            TabStatusRow(tab: tab, state: state, viewModel: viewModel)
            if state.sharesPrivateTab && tab.isSharedWithOthers {
                // how many people a private tab is shared with, besides its author (TabStatusRow.kt)
                Button { showingShare = true } label: {
                    Label(L.plural("label_shared_with_count", tab.readers.count - 1), systemImage: "person.2.fill")
                        .font(.footnote.weight(.medium))
                }
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
                .disabled(makeSharing == nil)
            }
            if state.showsChords {
                TransposeBar(state: state, viewModel: viewModel) { viewModel.onSimplifyOpened(); showingSimplify = true }
            }
            Divider()
        }
    }

    /// The whole tab, as it is in a column of `layout`. Only the first has what's above the song, and says where its lines are.
    private func strip(_ tab: Tab, column: Int, layout: TabColumnsLayout) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if column == 0 {
                aboveSong(tab).onGeometryChange(for: CGFloat.self) { $0.size.height } action: { headerHeight = $0 }
            } else {
                Color.clear.frame(height: headerHeight)
            }
            TabContentView(
                blocks: state.content,
                fontSize: state.fontSizeSp,
                fontStyle: state.fontStyle,
                notation: state.chords.chordNotation,
                onChordClick: { viewModel.onChordClick(chord: $0, original: $1) },
                spacing: spacing,
                smallestTablature: layout.count > 1 || state.fitSongOnPage ? TabContentMeasurer.smallestTablature : 1,
                knownWidth: layout.count > 1 || state.fitSongOnPage ? layout.width : nil,
                column: column,
                onBlockFrames: column == 0 ? takeBlockFrames : nil,
                onFollowTap: state.wantsMicrophone ? { followFrom($0, $1) } : nil
            )
            .opacity(isSizing ? 0 : 1)
            Spacer(minLength: 96)
        }
        .padding(.vertical, 8)
        // the scroll view's content coordinates, where the blocks report their frames
        .coordinateSpace(.named(TabContentView.coordinateSpace))
    }

    /// Keeps where each block is, for scrolling to them
    private func takeBlockFrames(_ frames: [Int: CGRect]) {
        followChords.blockFrames = frames
        castSync.blockFrames = frames
    }

    /// The tab in its scroll view, in columns
    private func scrollView(_ tab: Tab) -> some View {
        let layout = columns
        return ScrollView {
            InTabColumns(layout: layout) { strip(tab, column: $0, layout: layout) }
                .padding(.horizontal, Self.sideMargin)
                // the scroll view is as wide as this, and the columns as wide as it lets them be, so without this neither would
                // change when the list beside the tab is hidden or shown
                .frame(minWidth: 0, maxWidth: .infinity, alignment: .topLeading)
                .background(ScrollViewFinder { autoscroll.scrollView = $0 })
        }
        .onGeometryChange(for: CGSize.self) { proxy in
            CGSize(width: proxy.size.width.rounded(.down), height: proxy.size.height.rounded(.down))
        } action: { size in
            // the page grows when autoscroll hides the bars, which would resize a fitted song and move the columns after the first
            if !barsHidden || size.width != page.width { page = size }
        }
        .onChange(of: layout.heightAfterFirst, initial: true) { _, height in autoscroll.heightInOtherColumns = height }
        .modifier(SongFitter(viewModel: viewModel, page: songPage, autoscroll: autoscroll, blockFrames: { [followChords] in followChords.blockFrames }, sizedTabId: $sizedTabId))
        .overlay { TabColumnEdges(layout: layout).padding(.horizontal, Self.sideMargin) }
    }

    private func scrollingContent(_ tab: Tab) -> some View {
        scrollView(tab)
        .simultaneousGesture(
            MagnifyGesture()
                .updating($pinch) { value, pinch, _ in
                    if pinch.startSize == nil { pinch.startSize = state.fontSizeSp }
                    viewModel.onZoom(zoomFactor: pinch.factor(magnification: Double(value.magnification)))
                }
                .onEnded { _ in viewModel.onZoomFinished() }
        )
        .safeAreaInset(edge: .top, spacing: 0) {
            if chordsPinned && !chordsInRail {
                PinnedChordsStrip(chords: state.chords, availableHeight: space.height) {
                    viewModel.onChordClick(chord: $0)
                } onRowsChange: {
                    viewModel.onPinnedChordRowsChange(rows: $0)
                } onUnpin: {
                    viewModel.onChordsPinnedToggled(pinChords: false, landscape: landscape)
                }
            }
        }
        .overlay(alignment: .bottomTrailing) {
            // while casting, the remote's play button runs the TV's autoscroll, which this tab follows; while
            // calibrating, the calibration panel takes its place
            if state.castRemote == nil && state.calibration == nil { autoscrollControls }
        }
        .overlay(alignment: .bottom) {
            if let calibration = state.calibration {
                ChordCalibrationPanel(
                    state: calibration,
                    notation: state.chords.chordNotation,
                    onNext: { viewModel.onCalibrationNext() },
                    onDone: { viewModel.onCalibrationDone() },
                    onCancel: { viewModel.onCalibrationCancel() }
                )
                .padding()
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .animation(.easeInOut(duration: 0.2), value: state.calibration == nil)
        // in landscape they'd take height from the tab, so they go down the side. After the autoscroll button, which
        // then sits beside them rather than over the last chord.
        .safeAreaInset(edge: .trailing, spacing: 0) {
            if chordsInRail {
                ChordRail(chords: state.chords, space: space) {
                    viewModel.onChordClick(chord: $0)
                } onColumnsChange: {
                    viewModel.onPinnedChordColumnsChange(columns: $0)
                } onUnpin: {
                    viewModel.onChordsPinnedToggled(pinChords: false, landscape: landscape)
                }
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if state.castRemote != nil {
                // the remote's bar covers this much; its playlist buttons replace the bar here
                Color.clear.frame(height: TabRemotePanel.barHeight)
            } else if let playlist = state.playlist {
                PlaylistNavigationBar(playlist: playlist) { router.openPlaylistEntry(entryId: $0) }
            }
        }
        .overlay {
            if let remote = state.castRemote {
                TabRemotePanel(state: state, remote: remote, viewModel: viewModel, onPlaylistEntry: { router.openPlaylistEntry(entryId: $0) }, expanded: $remoteExpanded)
            }
        }
    }

    /// Moves chord following to the chord at or near a tap on the tab
    private func followFrom(_ position: TabTextPosition, _ precision: SeekPrecision) {
        // offsets in the lyrics alone aren't those of the chords, so a tap there goes to the block's first chord
        let offset = state.viewMode == .lyricsOnly ? 0 : position.offset
        guard let event = state.chordSequence.eventAt(blockIndex: position.block, charOffset: offset) else { return }
        viewModel.onFollowPositionTapped(eventIndex: event.index, precision: precision)
    }

    /// The autoscroll button and its speed slider
    private var autoscrollControls: some View {
        AutoscrollControls(
            autoscroll: state.autoscroll,
            revealed: controlsShown,
            onToggle: { viewModel.onAutoscrollButtonClick() },
            onSpeedChange: { viewModel.onAutoscrollSliderValueChange(newValue: $0) },
            onSpeedChangeFinished: { viewModel.onAutoscrollSliderValueChangeFinished() },
            onUse: { revealControls() }
        )
        .padding()
    }

    @ToolbarContentBuilder private var toolbarItems: some ToolbarContent {
        if let tab = state.tab {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if state.castAvailable { CastButton(isCasting: state.castRemote != nil) }
                if let remote = state.castRemoteOnOtherTab {
                    tvTabShareButton(remote)
                } else {
                    ownTabButtons(tab)
                }
            }
        }
    }

    /// Shares the tab the TV shows when it isn't this screen's, which the other buttons act on
    @ViewBuilder private func tvTabShareButton(_ remote: TabRemoteUiState) -> some View {
        if let tabId = remote.shownTabId, let url = URL(string: TabLink.link(tabId: tabId)) {
            ShareLink(item: url, subject: Text(remote.title ?? "")) {
                Label(L.s("generic_action_share"), systemImage: "square.and.arrow.up")
            }
        }
    }

    @ViewBuilder private func ownTabButtons(_ tab: Tab) -> some View {
        // while casting they're in the menu, to leave room for the title, which names the song on the TV
        let inMenu = state.castRemote != nil
        if !inMenu {
            Button { viewModel.onFavoriteButtonClick() } label: {
                Image(systemName: state.isFavorite ? "heart.fill" : "heart")
            }
            .accessibilityLabel(L.s("tab_favorite_button_accessibility_text"))
            .accessibilityAddTraits(state.isFavorite ? .isSelected : [])

            Button { showingPlaylists = true } label: {
                Image(systemName: "text.badge.plus")
            }
            .accessibilityLabel(L.s("title_add_to_playlist_dialog"))
        }

        Menu {
            if inMenu {
                Button { viewModel.onFavoriteButtonClick() } label: {
                    Label(
                        L.s(state.isFavorite ? "action_remove_from_favorites" : "action_add_to_favorites"),
                        systemImage: state.isFavorite ? "heart.fill" : "heart"
                    )
                }
                Button { showingPlaylists = true } label: {
                    Label(L.s("title_add_to_playlist_dialog"), systemImage: "text.badge.plus")
                }
            }
            Button { showingTags = true } label: { Label(L.s("title_tags"), systemImage: "tag") }
            if state.sharesPrivateTab && makeSharing != nil {
                // a private tab is shared with people rather than with its link
                // (inviting them needs Pro, so an edition without it only shows who already has access)
                if state.chords.proAvailable || tab.isSharedWithOthers {
                    Button { showingShare = true } label: {
                        Label(L.s("generic_action_share"), systemImage: "person.badge.plus")
                    }
                }
            } else {
                ShareLink(item: URL(string: TabLink.link(tabId: tab.tabId))!, subject: Text(tab.title)) {
                    Label(L.s("generic_action_share"), systemImage: "square.and.arrow.up")
                }
            }
            Menu {
                Button { export(as: .pdf) } label: { Label(L.s("generic_action_export_to_pdf"), systemImage: "doc.richtext") }
                Button { export(as: .chordPro) } label: { Label(L.s("action_export_chordpro"), systemImage: "doc.plaintext") }
                Button { export(as: .ultimateGuitar) } label: { Label(L.s("action_export_ultimate_guitar"), systemImage: "doc.plaintext") }
                Button { export(as: .plainText) } label: { Label(L.s("action_export_plain_text"), systemImage: "doc.text") }
            } label: {
                Label(L.s("label_export"), systemImage: "square.and.arrow.up.on.square")
            }
            if state.canEditOwn {
                Menu {
                    // the user's own private, pending or declined tab is changed in place (`navigateToEditOwnTab`)
                    Button {
                        router.push(.createTabContent(songId: tab.songId, tabId: nil, editTabId: tab.tabId, importUri: nil, editOwn: true))
                    } label: {
                        Label(L.s("action_edit_own_tab"), systemImage: "square.and.pencil")
                    }
                    Button {
                        router.push(.createTabContent(songId: tab.songId, tabId: tab.tabId, editTabId: nil, importUri: nil))
                    } label: {
                        Label(L.s("action_add_new_version"), systemImage: "plus.square.on.square")
                    }
                    if state.isOwnTab && tab.isPrivate {
                        Button(role: .destructive) { confirmingDelete = true } label: {
                            Label(L.s("action_delete_tab"), systemImage: "trash")
                        }
                        .disabled(state.isChangingStatus)
                    }
                } label: {
                    Label(L.s("action_edit_tab"), systemImage: "square.and.pencil")
                }
            } else {
                Button { showingEditChoice = true } label: { Label(L.s("action_edit_tab"), systemImage: "square.and.pencil") }
            }
            Divider()
            Button { showingTextAndLayout = true } label: { Label(L.s("tab_text_and_layout"), systemImage: "textformat.size") }
            ChordSettingsMenu(chords: state.chords, landscape: landscape, viewModel: viewModel, from: .menu) { proNeeded = $0 }
            viewModeMenu
            // only a tab with chords to follow can be followed; Android hides the switch otherwise
            if state.autoscroll.canFollowChords {
                Picker(selection: Binding(get: { state.autoscroll.mode }, set: { viewModel.onAutoscrollModeChange(mode: $0) })) {
                    ForEach(AutoscrollMode.allCases, id: \.self) { Text($0.label).tag($0) }
                } label: {
                    Label(L.s("autoscroll_mode_selection_title"), systemImage: "arrow.down.to.line")
                }
                .pickerStyle(.menu)
            }
            Divider()
            Button { viewModel.onReload() } label: { Label(L.s("generic_action_reload"), systemImage: "arrow.clockwise") }
            Button {
                showingFeedback = true
            } label: { Label(L.s("tab_action_report_problem"), systemImage: "exclamationmark.bubble") }
        } label: {
            Label(L.s("generic_action_more"), systemImage: "ellipsis.circle")
        }
    }

    /// Picks how much of the tab is shown, for every tab. A mode with nothing of this tab to show can't be picked, and says why.
    private var viewModeMenu: some View {
        Menu {
            Section(L.s("tab_view_mode_all_tabs")) {
                ForEach(TabViewMode.allCases, id: \.self) { mode in
                    let isAvailable = state.availableViewModes.contains(mode)
                    Toggle(isOn: Binding(get: { state.viewMode == mode }, set: { _ in viewModel.onViewModeChange(mode: mode) })) {
                        Text(mode.label)
                        Text(mode.detail(isAvailable: isAvailable))
                    }
                    .disabled(!isAvailable)
                }
            }
        } label: {
            Label(L.s("tab_view_mode_item", state.viewMode.label), systemImage: "eye")
        }
    }

    private func export(as format: TabFileFormat) {
        exportFormat = format
        exporting = true
    }

    private var exportFilename: String {
        let name = state.tab.map { "\($0.songName) - \($0.artistName)" } ?? "tab"
        return name + "." + exportFormat.fileExtension
    }

    private func updateAutoscroll() {
        let paused = state.autoscroll.paused
        autoscroll.pointsPerSecond = Autoscroll.pointsPerSecond(delayMs: state.autoscroll.shownDelayMs)
        // following chords moves the tab to the chord being played instead of at a set speed
        if !paused && state.autoscroll.mode == .timed {
            autoscroll.start()
        } else {
            autoscroll.stop()
        }
    }

    /// The screen is hidden (closed, or the app is in the background): stop scrolling and listening
    private func pause() {
        autoscroll.stop()
        viewModel.stopListening()
        viewModel.onScreenHidden()
    }

    /// Listen for chords if the tab is following them and the microphone is allowed
    private func listenIfAllowed() {
        if state.wantsMicrophone, AVAudioApplication.shared.recordPermission == .granted { viewModel.startListening() }
    }

    private func requestMicrophone() {
        AVAudioApplication.requestRecordPermission { granted in
            DispatchQueue.main.async {
                viewModel.onMicrophonePermissionResult(granted: granted)
                // the user may have paused, or left the screen, while the permission was asked for
                if granted && showing && viewModel.state.wantsMicrophone { viewModel.startListening() }
            }
        }
    }

    /// The Tab menu's keyboard shortcuts (`AppCommands`). Moving through the playlist from the keyboard goes with
    /// the page turner as a Tabs Lite Pro feature; the buttons on screen are for everyone.
    private var keyboardCommands: TabCommands {
        let playlist = state.chords.isPlus ? state.playlist : nil
        return TabCommands(
            id: TabCommands.ID(
                viewModel: ObjectIdentifier(viewModel),
                canTranspose: state.showsChords,
                nextEntryId: playlist?.nextEntryId,
                previousEntryId: playlist?.previousEntryId
            ),
            biggerText: { viewModel.onZoom(zoomFactor: 1.1); viewModel.onZoomFinished() },
            smallerText: { viewModel.onZoom(zoomFactor: 1 / 1.1); viewModel.onZoomFinished() },
            resetText: { viewModel.onZoomReset() },
            transposeUp: state.showsChords ? { viewModel.onTransposeUpClick() } : nil,
            transposeDown: state.showsChords ? { viewModel.onTransposeDownClick() } : nil,
            toggleAutoscroll: { viewModel.onAutoscrollButtonClick() },
            stepAutoscrollSpeed: { viewModel.onKeyboardSpeedStep(faster: $0) },
            toggleFavorite: { viewModel.onFavoriteButtonClick() },
            nextSong: playlist?.nextEntryId.map { id in { router.openPlaylistEntry(entryId: id) } },
            previousSong: playlist?.previousEntryId.map { id in { router.openPlaylistEntry(entryId: id) } }
        )
    }

    /// A Bluetooth page turner, foot pedal or keyboard press (`PageTurnerKeys.kt`)
    private func pageTurner(forward: Bool, press: KeyPress) -> KeyPress.Result {
        // ⌘, ⌥ or ⌃ with an arrow is a keyboard shortcut (`AppCommands`), not a page turner press
        if !press.modifiers.isDisjoint(with: [.command, .option, .control]) { return .ignored }
        if state.pageTurnerNeedsPro && usesKeyboard {
            // Page Up and Page Down scroll without Pro on a keyboard, as anywhere
            guard press.key == .pageUp || press.key == .pageDown else { return .ignored }
            autoscroll.scroll(by: forward ? autoscroll.pageHeight : -autoscroll.pageHeight)
            return .handled
        }
        if state.pageTurnerNeedsPro {
            // a held key repeats, and would bring the message back as soon as it's gone
            if press.phase == .down { viewModel.onPageTurnerNeedsPro() }
            return .ignored
        }
        switch state.pageTurnerMode {
        case .off:
            return .ignored
        case .autoscroll:
            if forward { viewModel.onAutoscrollButtonClick() } else { autoscroll.scroll(by: -autoscroll.pageHeight / 4) }
        case .pageDown:
            autoscroll.scroll(by: forward ? autoscroll.pageHeight : -autoscroll.pageHeight)
        case .lineDown:
            autoscroll.scroll(by: forward ? state.fontSizeSp * 2.4 : -state.fontSizeSp * 2.4)
        }
        return .handled
    }
}

/// Turns `MagnifyGesture`'s magnification, which is since the pinch started, into each event's change, since
/// `onZoom` multiplies the current font size (`TabViewModel.onZoom`). Each pinch starts with a new one.
struct PinchZoom {
    /// The text size when the pinch started, or nil when there's none
    var startSize: Double?
    private var last: Double = 1

    mutating func factor(magnification: Double) -> Double {
        guard magnification > 0 else { return 1 }
        defer { last = magnification }
        return magnification / last
    }
}

/// The previous and next songs of the playlist a tab was opened from (`TabPlaylistNavigation.kt`)
private struct PlaylistNavigationBar: View {
    let playlist: TabPlaylistUiState
    let onOpen: (Int) -> Void

    var body: some View {
        HStack {
            Button { if let id = playlist.previousEntryId { onOpen(id) } } label: {
                Image(systemName: "chevron.backward")
            }
            .disabled(playlist.previousEntryId == nil)
            .accessibilityLabel(L.s("generic_action_back"))
            Spacer()
            Label(playlist.title, systemImage: "music.note.list")
                .font(.footnote)
                .lineLimit(1)
            Spacer()
            Button { if let id = playlist.nextEntryId { onOpen(id) } } label: {
                Image(systemName: "chevron.forward")
            }
            .disabled(playlist.nextEntryId == nil)
            .accessibilityLabel(L.s("generic_action_next"))
        }
        .font(.title3)
        .padding(.horizontal)
        .padding(.vertical, 10)
        .background(.bar)
    }
}

/// An empty file for `fileExporter` to create where the user chooses; the ViewModel writes the export there
struct ExportPlaceholderDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.pdf, .plainText] }
    static var writableContentTypes: [UTType] { [.pdf, .plainText] }
    init() {}
    init(configuration: ReadConfiguration) throws {}
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: Data()) }
}

#Preview("Tab") {
    NavigationStack {
        TabScreen(viewModel: FakeTabViewModel(tabId: "sample-amazing-grace"))
    }
    .environment(Router())
}

#Preview("Tablature, dark") {
    NavigationStack {
        TabScreen(viewModel: FakeTabViewModel(tabId: "sample-greensleeves"))
    }
    .environment(Router())
    .preferredColorScheme(.dark)
}
