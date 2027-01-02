import AVFAudio
import SharedStubs
import SwiftUI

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
    /// The sheets that are open over the tab
    @State private var sheets = TabScreenSheets()
    @State private var autoscroll = AutoscrollDriver()
    @State private var followChords = FollowChordsScroller()
    /// Keeps the tab in step with the TV's while casting
    @State private var castSync = CastScrollSyncer()
    /// Whether the remote shows all its controls, rather than just its bar: pulled up when casting starts, and when
    /// the tab was opened from the cast bar
    @State private var remoteExpanded = false
    /// Whether the song's name is on the screen; the bar has it once it's scrolled away
    @State private var titleShown = true
    /// Asking before deleting the user's own tab
    @State private var confirmingDelete = false
    /// Saying that the microphone was refused before, and that Settings can allow it
    @State private var microphoneRefused = false
    /// Whether the user went to Settings to allow it, so they're still to answer
    @State private var allowingMicrophone = false
    /// Goes up each time the user has scrolled by hand and stopped while chords are followed
    @State private var followSettles = 0
    /// Whether the launch argument has opened the share sheet. Cancelling a review offers sharing again, which would reopen it.
    @State private var openedShareAtLaunch = false
    /// The space for the tab, under the bars too, which says whether the pinned chords go down the side
    @State private var space = CGSize.zero
    /// The part of it the tab scrolls in, clear of the pinned chords and of the bars, even while those are hidden
    @State private var page = CGSize.zero
    /// How tall what's above the song is, which the columns after the first leave as much room for
    @State private var headerHeight: CGFloat = 0
    /// The ID of the tab that has its size, when songs are fitted on the page (`SongFitter`)
    @State private var sizedTabId: String?
    /// Whether autoscroll just started, or the user tapped or scrolled the tab while it autoscrolls, which shows its
    /// controls and the hidden bars for a moment
    @State private var controlsRevealed = false
    @State private var hidingControls: Task<Void, Never>?
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOverEnabled
    @Environment(\.accessibilitySwitchControlEnabled) private var switchControlEnabled
    /// Whether this screen is the one showing, so only it takes the Tab menu's keyboard shortcuts
    @State private var showing = false
    /// Whether the tab editor opened over this screen, which shows again once it closes
    @State private var underEditor = false
    /// The pinch in progress, reset when it ends or is cancelled
    @GestureState private var pinch = PinchZoom()
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL

    private var state: TabUiState { viewModel.state }

    // split into parts so the Swift compiler type-checks it in reasonable time
    var body: some View {
        lifecycle(screen)
            .modifier(TabScreenSheetsModifier(
                viewModel: viewModel,
                join: join,
                makeSharing: makeSharing,
                landscape: landscape,
                docksChords: docksChords,
                mostColumns: TabColumnsLayout.mostColumns(width: widthBesideChords),
                sheets: $sheets
            ))
            .onChange(of: state.userMessage) { _, message in
                if let message { shareExport(after: message) }
            }
            .userMessage(state.userMessage?.saysExported == true ? nil : state.userMessage, onShown: viewModel.onUserMessageShown) { action in
                if action == .getPro { router.push(.account) } else { viewModel.onUserMessageAction(action: action) }
            }
            .modifier(TabKeyHandling(viewModel: viewModel, autoscroll: autoscroll))
            .alert(L.s("chord_follow_permission_title"), isPresented: $microphoneRefused) {
                Button(L.s("tuner_permission_open_settings")) {
                    allowingMicrophone = true
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                }
                Button(L.s("generic_action_not_now"), role: .cancel) { viewModel.onMicrophonePermissionResult(granted: false) }
            } message: {
                Text(L.s("ios_chord_follow_permission_settings"))
            }
            .deletesOwnTab(isPresented: $confirmingDelete, isDeleted: state.isTabDeleted, onDelete: { viewModel.onDeleteTab() }, onDeleted: onDeleted)
    }

    /// The song on the TV while casting, which somebody may have picked there, or this one once its name has scrolled away
    private var barTitle: String {
        if state.castRemote != nil { return state.castTitle }
        return titleShown ? "" : state.tab?.songName ?? ""
    }

    /// Opens the share sheet with the file the tab was exported to, if `message` says it was
    private func shareExport(after message: UserMessage) {
        guard let file = sheets.exporting else { return }
        guard message.saysExported else {
            // the message says what went wrong, or the export is still going on
            if message.isError { sheets.exporting = nil }
            return
        }
        sheets.exporting = nil
        viewModel.onUserMessageShown()
        if showing { presentShareSheet(for: [file]) }
    }

    /// Whether trying to load the tab again could work: one taken down stays so
    private var canLoadAgain: Bool {
        if case .error(let message, _) = state.loadingState { return message.rawValue != "message_tab_unavailable_for_legal_reasons" }
        return true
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
                        Button(L.s("action_join_shared")) { sheets.join = true }
                            .buttonStyle(.tintProminent)
                    }
                    if canLoadAgain { Button(L.s("generic_action_reload")) { viewModel.onReload() } }
                    if state.canReportLink {
                        Button(L.s("action_report_link")) { sheets.feedback = true }
                    }
                }
            } else {
                ProgressView()
            }
        }
        .navigationTitle(barTitle)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { toolbarItems }
        .toolbar(barsHidden ? .hidden : .automatic, for: .navigationBar)
        // the tab bar would cover the music, as in the editor; beside a list it's how the user gets around
        .toolbar(barsHidden || !router.isSplit ? .hidden : .automatic, for: .tabBar)
        .statusBarHidden(statusBarHidden)
        .persistentSystemOverlays(statusBarHidden ? .hidden : .automatic)
        .focusedSceneValue(\.tabCommands, showing && state.tab != nil ? TabCommands.forTab(viewModel, router: router) : nil)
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
            if LaunchArguments.current.sheet == .simplify { sheets.simplify = true }
            if LaunchArguments.current.sheet == .textAndLayout { sheets.textAndLayout = true }
            if LaunchArguments.current.sheet == .keyCalculator { sheets.keyCalculator = true }
            if LaunchArguments.current.sheet == .editTab { sheets.editChoice = true }
            if LaunchArguments.current.sheet == .tags { sheets.tags = true }
            if LaunchArguments.current.sheet == .remote { remoteExpanded = true }
        }
        .onDisappear { hide() }
        // iOS doesn't count a screen under a full-screen cover as gone
        .onChange(of: router.editor == nil) { _, closed in
            if !closed && showing {
                underEditor = true
                hide()
            } else if closed && underEditor {
                underEditor = false
                showing = true
                viewModel.onScreenShown()
                syncWithTv()
            }
        }
        // the tab is still loading as the screen appears
        .onChange(of: state.offersPrivateSharing, initial: true) { _, offers in
            guard offers, !openedShareAtLaunch, LaunchArguments.current.sheet == .shareTab else { return }
            openedShareAtLaunch = true
            sheets.share = true
        }
        .task(id: state.playlist == nil ? nil : state.tab?.tabId) { await takePlace() }
        .onChange(of: sheets.playlistsAreUp ? nil : state.openPlaylistEntry) { _, entryId in
            if let entryId { goOnAsPlaylistEntry(entryId) }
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
                if allowingMicrophone {
                    allowingMicrophone = false
                    if AVAudioApplication.shared.recordPermission != .granted { viewModel.onMicrophonePermissionResult(granted: false) }
                }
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

    /// Shows the autoscroll controls and the bars until they've been unused for a few seconds, if the tab is autoscrolling: with the bars
    /// hidden and the button faded out, it's the only way to stop. A menu opened from the bar would close with it.
    private func revealControls() {
        guard !state.autoscroll.paused else { return }
        withAnimation { controlsRevealed = true }
        hidingControls?.cancel()
        hidingControls = Task { @MainActor in
            do {
                try await ControlsHiding.waitUntilUnused { autoscroll.scrollView?.window?.isInUse == true }
            } catch { return }
            withAnimation { controlsRevealed = false }
        }
    }

    /// Portrait and landscape each remember whether the chords are pinned
    private var landscape: Bool { TabPageLayout.isLandscape(space) }
    private var chordsPinned: Bool { state.chords.isPinned(landscape: landscape) && state.showsChords }
    /// Whether the pinned chords go down the side: in landscape, and beside columns, which leave no place for them on top
    private var chordsInRail: Bool {
        chordsPinned && (TabPageLayout.chordsInRail(space)
            || (state.songColumns != .one && TabColumnsLayout.mostColumns(width: widthBesideChords) > 1))
    }
    /// Whether a tapped chord opens in a panel at the side, in place of the pinned chords, and the tab makes room for it, since a sheet would
    /// cover the music: on an iPhone in landscape, and on an iPad where there's room for both
    private var docksChords: Bool {
        verticalSizeClass == .compact ? landscape : horizontalSizeClass == .regular && space.width >= 600
    }
    /// Whether that panel is open
    private var chordPanelOpen: Bool { docksChords && state.chordDetails != nil }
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
                        followChords.start(
                            driver: autoscroll,
                            sequence: state.chordSequence,
                            onFollowPositionSet: { viewModel.onFollowPositionSet(eventIndex: $0) },
                            onSettled: { followSettles += 1 }
                        )
                        reportLastVisibleChord()
                    } else {
                        followChords.stop(driver: autoscroll)
                    }
                }
                .onChange(of: state.currentChord) { _, chord in
                    guard state.wantsMicrophone, let chord else { return }
                    followChords.follow(chord, blocks: state.content, proxy: proxy)
                    reportLastVisibleChord()
                }
                .onChange(of: followSettles) { _, _ in
                    guard state.wantsMicrophone else { return }
                    // first, since following doesn't go past it
                    reportLastVisibleChord()
                    followChords.settle(
                        current: state.currentChord,
                        blocks: state.content,
                        sequence: state.chordSequence,
                        driver: autoscroll,
                        proxy: proxy
                    ) { viewModel.onFollowPositionSet(eventIndex: $0) }
                }
        }
        .background { SpaceReader(space: $space) }
        .barsStayOpaque(chordsInRail || chordPanelOpen)
        .onChange(of: chordPanelOpen) { _, _ in keepPlace() }
    }

    /// Keeps the line at the top of the screen there while the tab gets another width, which wraps its lines again
    private func keepPlace() {
        let before = followChords.blockFrames
        guard let scrollView = autoscroll.scrollView,
              let position = ContentPosition.at(y: scrollView.contentOffset.y + scrollView.adjustedContentInset.top, blockFrames: before) else { return }
        Task { @MainActor in
            // at most a third of a second, as nothing moves in a tab that doesn't wrap
            for _ in 0..<20 where followChords.blockFrames == before { try? await Task.sleep(for: .milliseconds(16)) }
            guard followChords.blockFrames != before, let y = ContentPosition.y(of: position, blockFrames: followChords.blockFrames) else { return }
            autoscroll.scrollToTop(of: CGRect(x: 0, y: y, width: 0, height: 0))
        }
    }

    /// Tells chord following how far the player can see, which it doesn't go past
    private func reportLastVisibleChord() {
        followChords.reportLastVisible(driver: autoscroll, sequence: state.chordSequence) {
            viewModel.onFollowVisibleRangeChanged(lastVisibleEventIndex: $0)
        }
    }

    /// The whole tab, as it is in a column of `layout`. Only the first has what's above the song, and says where its lines are.
    private func strip(_ tab: Tab, column: Int, layout: TabColumnsLayout) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if column == 0 {
                TabDetails(tab: tab, viewModel: viewModel, canShare: makeSharing != nil, sheets: $sheets, titleShown: $titleShown)
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { headerHeight = $0 }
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
                // none before the page is measured
                knownWidth: layout.width > 0 ? layout.width : nil,
                column: column,
                playing: state.currentChord.map { TabTextPosition(block: $0.blockIndex, offset: $0.charOffset) },
                onBlockFrames: column == 0 ? takeBlockFrames : nil,
                onFollowTap: state.wantsMicrophone ? { followFrom($0, $1) } : nil,
                opensLink: { router.openFromTab($0) }
            )
            .opacity(isSizing ? 0 : 1)
            // asked once the user has seen all of it; private tabs aren't rated
            if state.showRating && !state.content.isEmpty {
                TabRating(myRating: state.myRating) { viewModel.onRate(stars: $0) }.padding(.top, 20)
            }
            Spacer(minLength: 96)
        }
        .padding(.vertical, 8)
        // the scroll view's content coordinates, where the blocks report their frames
        .coordinateSpace(.named(TabContentView.coordinateSpace))
    }

    /// The tab was added to a playlist: goes on with it as that playlist's entry `entryId`, where the user is in it
    private func goOnAsPlaylistEntry(_ entryId: Int) {
        viewModel.onPlaylistEntryOpened()
        guard showing, let tabId = state.tab?.tabId else { return }
        let top = autoscroll.scrollView.map { $0.contentOffset.y + $0.adjustedContentInset.top }
        // the remote's panel is as it was
        router.openRemote = remoteExpanded && state.castRemote != nil
        router.goOnAsPlaylistEntry(TabPlace(
            entryId: entryId,
            tabId: tabId,
            position: top.flatMap { ContentPosition.at(y: $0, blockFrames: followChords.blockFrames) },
            isAutoscrolling: !state.autoscroll.paused
        ))
    }

    /// Goes on from where the user was in the tab when it was added to the playlist this screen shows it from, if it just was
    private func takePlace() async {
        guard let playlist = state.playlist, let tabId = state.tab?.tabId, let place = TabPlace.take(tabId: tabId) else { return }
        // only the bar at the bottom says so, which VoiceOver doesn't read by itself
        UIAccessibility.post(notification: .announcement, argument: L.s("message_songs_added_to_playlist", playlist.title))
        let deadline = ContinuousClock.now + .seconds(3)
        do {
            while isSizing || followChords.blockFrames.isEmpty || autoscroll.scrollView == nil {
                if ContinuousClock.now > deadline { return }
                try await Task.sleep(for: .milliseconds(20))
            }
            // the scroll view has its full height only once it's laid out
            try await Task.sleep(for: .milliseconds(50))
        } catch { return }
        if let position = place.position, let y = ContentPosition.y(of: position, blockFrames: followChords.blockFrames) {
            autoscroll.scrollToTop(of: CGRect(x: 0, y: y, width: 0, height: 0))
        }
        if place.isAutoscrolling && state.autoscroll.paused { viewModel.onAutoscrollButtonClick() }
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
        .overlay(alignment: .top) {
            // the tab stays readable while it's downloaded again
            if state.isReloading {
                ProgressView()
                    .padding(10)
                    .background(.regularMaterial, in: Circle())
                    .padding(.top, 8)
                    .transition(.opacity)
            }
        }
        .animation(.default, value: state.isReloading)
        // in landscape they'd take height from the tab, so they go down the side. After the autoscroll button, which
        // then sits beside them rather than over the last chord.
        .safeAreaInset(edge: .trailing, spacing: 0) {
            if chordPanelOpen, let details = state.chordDetails {
                ChordSheet(details: details, chords: state.chords, landscape: landscape, viewModel: viewModel, docked: true) {
                    viewModel.onChordDetailsDismiss()
                    router.push(.account)
                }
                .frame(width: ChordSheet.panelWidth(beside: space.width))
            } else if chordsInRail {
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
                TabRemotePanel(state: state, remote: remote, viewModel: viewModel, onPlaylistEntry: { router.openPlaylistEntry(entryId: $0) }, besideChords: chordsInRail && !chordPanelOpen, expanded: $remoteExpanded)
                    .padding(.trailing, chordPanelOpen ? ChordSheet.panelWidth(beside: space.width) : 0)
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

    /// The autoscroll button, and its speed and mode
    private var autoscrollControls: some View {
        AutoscrollControls(
            autoscroll: state.autoscroll,
            revealed: controlsShown,
            onToggle: { viewModel.onAutoscrollButtonClick() },
            onSpeedChange: { viewModel.onAutoscrollSliderValueChange(newValue: $0) },
            onSpeedChangeFinished: { viewModel.onAutoscrollSliderValueChangeFinished() },
            onModeChange: { viewModel.onAutoscrollModeChange(mode: $0) },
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

            ShareTabButton(tab: tab, state: state, canShare: makeSharing != nil) { sheets.share = true }
        }

        TabMoreMenu(
            tab: tab,
            viewModel: viewModel,
            landscape: landscape,
            canShare: makeSharing != nil,
            sheets: $sheets,
            confirmingDelete: $confirmingDelete
        )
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

    /// The screen closed, or another covers it
    private func hide() {
        showing = false
        pause()
        castSync.stop()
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
        if AVAudioApplication.shared.recordPermission == .denied {
            // iOS only asks once
            microphoneRefused = true
            return
        }
        AVAudioApplication.requestRecordPermission { granted in
            DispatchQueue.main.async {
                viewModel.onMicrophonePermissionResult(granted: granted)
                // the user may have paused, or left the screen, while the permission was asked for
                if granted && showing && viewModel.state.wantsMicrophone { viewModel.startListening() }
            }
        }
    }

}

#if DEBUG
#Preview("Tab") {
    NavigationStack {
        TabScreen(viewModel: SampleViewModelFactory.shared.tab(tabId: "sample-amazing-grace"))
    }
    .environment(Router())
}

#Preview("Tablature, dark") {
    NavigationStack {
        TabScreen(viewModel: SampleViewModelFactory.shared.tab(tabId: "sample-greensleeves"))
    }
    .environment(Router())
    .preferredColorScheme(.dark)
}
#endif
