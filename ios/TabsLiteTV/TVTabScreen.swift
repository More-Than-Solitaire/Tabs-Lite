import SharedStubs
import SwiftUI

/// A tab with its controls above it and its chords beside it. The remote scrolls the tab once it's moved down to it, and
/// its play button runs autoscroll from anywhere.
struct TVTabScreen: View {
    /// The tab to show, or the playlist entry it's in
    let route: TVRoute
    @State private var model: TVTabModel?

    var body: some View {
        ZStack {
            if let model { TVTabContent(model: model) } else { ProgressView() }
        }
        .toolbar(.hidden, for: .tabBar)
        .keepsScreenOn()
        .onAppear {
            if model == nil { model = TVScreens.tab(route) }
            model?.opened()
        }
        .onDisappear { model?.closed() }
    }
}

private struct TVTabContent: View {
    let model: TVTabModel
    @Environment(TVRouter.self) private var router
    @FocusState private var playFocused: Bool
    @State private var addingToPlaylist = false

    private var viewModel: any TabViewModeling { model.viewModel }
    private var state: TabUiState { viewModel.state }
    private var showsChords: Bool { state.chords.pinnedInLandscape && !(state.chords.pinnedVariations.isEmpty && state.chords.pinnedPianoChords.isEmpty) }

    /// Autoscroll's speed is for text of the iPhone app's size (`IosViewModels`), so the lines pass as fast here
    private static let phoneFontSize = 16.0

    var body: some View {
        Group {
            if let tab = state.tab, !state.content.isEmpty {
                VStack(alignment: .leading, spacing: 20) {
                    header(tab)
                    controls
                    HStack(alignment: .top, spacing: 40) {
                        content(tab)
                        if showsChords { chordColumn }
                    }
                }
                // a tab a phone opened has no focus otherwise, and the remote's play button needs some
                .task {
                    try? await Task.sleep(for: .milliseconds(100))
                    playFocused = true
                }
            } else if let error = L.error(state.loadingState) {
                VStack(spacing: 32) {
                    Text(error).multilineTextAlignment(.center)
                    Button(L.s("generic_action_try_again")) { viewModel.onReload() }
                }
            } else {
                ProgressView()
            }
        }
        .onPlayPauseCommand { viewModel.onAutoscrollButtonClick() }
        .onChange(of: state.autoscroll.paused, initial: true) { _, paused in
            if paused { model.scroller.driver.stop() } else { model.scroller.driver.start() }
        }
        .onChange(of: speed, initial: true) { _, speed in model.scroller.driver.pointsPerSecond = speed }
        .onChange(of: state.fontSizeSp, initial: true) { _, size in model.scroller.lineHeight = CGFloat(size) * 1.4 }
        .tvMessage(state.userMessage) { viewModel.onUserMessageShown() }
        .sheet(isPresented: $addingToPlaylist) { TVAddToPlaylist(viewModel: viewModel) }
    }

    private var speed: Double {
        Autoscroll.pointsPerSecond(delayMs: state.autoscroll.delayMs) * state.fontSizeSp / Self.phoneFontSize
    }

    private func header(_ tab: SharedStubs.Tab) -> some View {
        HStack(spacing: 24) {
            HStack(alignment: .firstTextBaseline, spacing: 24) {
                Text(tab.songName).font(.title3).lineLimit(1)
                Text(tab.artistName).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
            if tab.capo > 0 { Text(L.s("tab_capo", L.capo(tab.capo))).foregroundStyle(.secondary).lineLimit(1) }
            if let playlist = state.playlist { playlistControls(playlist) }
            // a tab a phone sent isn't stored, so it can't be kept
            if !state.isCopyFromPhone {
                iconButton(state.isFavorite ? "heart.fill" : "heart", L.s("tab_favorite_button_accessibility_text")) { viewModel.onFavoriteButtonClick() }
                    .accessibilityAddTraits(state.isFavorite ? .isSelected : [])
                iconButton("text.badge.plus", L.s("title_add_to_playlist_dialog")) { addingToPlaylist = true }
            }
        }
        .focusSection()
    }

    /// The playlist's name between buttons for its previous and next songs
    @ViewBuilder private func playlistControls(_ playlist: TabPlaylistUiState) -> some View {
        iconButton("backward.end.fill", L.s("shortcut_previous_song")) { openEntry(playlist.previousEntryId) }
            .disabled(playlist.previousEntryId == nil)
        Text(playlist.title).foregroundStyle(.secondary).lineLimit(1)
        iconButton("forward.end.fill", L.s("shortcut_next_song")) { openEntry(playlist.nextEntryId) }
            .disabled(playlist.nextEntryId == nil)
    }

    private func openEntry(_ entryId: Int?) {
        if let entryId { router.replaceTop(with: .playlistEntry(entryId: entryId)) }
    }

    private var controls: some View {
        HStack(spacing: 20) {
            iconButton(state.autoscroll.paused ? "play.fill" : "pause.fill", L.s(state.autoscroll.paused ? "generic_action_play" : "generic_action_pause")) {
                viewModel.onAutoscrollButtonClick()
            }
            .focused($playFocused)
            iconButton("tortoise.fill", L.s("ios_tv_slower")) { changeSpeed(by: -0.1) }
            iconButton("hare.fill", L.s("ios_tv_faster")) { changeSpeed(by: 0.1) }
            Spacer()
            iconButton("minus", L.s("shortcut_transpose_down")) { viewModel.onTransposeDownClick() }
            Text(state.transpose > 0 ? "+\(state.transpose)" : "\(state.transpose)").monospacedDigit().frame(minWidth: 60)
            iconButton("plus", L.s("shortcut_transpose_up")) { viewModel.onTransposeUpClick() }
            Spacer()
            Menu {
                ForEach((0...SimplifyChordsUiState.originalLevel).reversed(), id: \.self) { level in
                    Button { viewModel.onSimplifyLevelChange(level: level) } label: {
                        if level == state.chords.simplify.level { Label(L.s("simplify_level_\(level)"), systemImage: "checkmark") } else { Text(L.s("simplify_level_\(level)")) }
                    }
                }
            } label: {
                Image(systemName: state.chords.simplify.active ? "wand.and.stars.inverse" : "wand.and.stars")
            }
            .accessibilityLabel(L.s("tab_simplify"))
            iconButton("textformat.size.smaller", L.s("ios_tv_smaller_text")) { zoom(1 / 1.1) }
            iconButton("textformat.size.larger", L.s("ios_tv_larger_text")) { zoom(1.1) }
            iconButton(state.chords.pinnedInLandscape ? "pin.fill" : "pin", L.s("ios_pin_chords")) {
                viewModel.onChordsPinnedToggled(pinChords: !state.chords.pinnedInLandscape, landscape: true)
            }
        }
        .focusSection()
    }

    private func iconButton(_ symbol: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Image(systemName: symbol) }.accessibilityLabel(label)
    }

    private func changeSpeed(by step: Double) {
        viewModel.onAutoscrollSliderValueChange(newValue: min(max(state.autoscroll.sliderPosition + step, 0.05), 1))
        viewModel.onAutoscrollSliderValueChangeFinished()
    }

    private func zoom(_ factor: Double) {
        viewModel.onZoom(zoomFactor: factor)
        viewModel.onZoomFinished()
    }

    private func content(_ tab: SharedStubs.Tab) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Text(L.s("tab_tuning", tab.tuning)).font(.caption).foregroundStyle(.secondary)
                TabContentView(
                    blocks: state.content,
                    fontSize: state.fontSizeSp,
                    fontStyle: state.fontStyle,
                    notation: state.chords.chordNotation,
                    onChordClick: { _ in },
                    onBlockFrames: { [scroller = model.scroller] in scroller.blockFrames = $0 }
                )
                // the last lines can scroll up to where they're easy to read
                Spacer(minLength: 400)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .coordinateSpace(.named(TabContentView.coordinateSpace))
            .background(ScrollViewFinder { [scroller = model.scroller] in scroller.scrollView = $0 })
        }
        // over the tab, not in it: focus on something in a scroll view makes tvOS scroll to it
        .overlay { TVTabSurface(scroller: model.scroller) }
    }

    /// Every chord of the tab with its diagram; as many as fit, since nothing here scrolls
    private var chordColumn: some View {
        VStack(spacing: 10) {
            if state.chords.instrument == .piano {
                ForEach(state.chords.pinnedPianoChords.prefix(6), id: \.self) { voicing in
                    namedChord(voicing.chordId) { PianoKeyboardView(voicing: voicing).frame(width: 200) }
                }
            } else {
                ForEach(state.chords.pinnedVariations.prefix(5)) { variation in
                    namedChord(variation.chordId) { ChordDiagramView(variation: variation, showStringLabels: false, labelSize: 16).frame(height: 100) }
                }
            }
        }
        .frame(width: state.chords.instrument == .piano ? 200 : 140)
    }

    private func namedChord(_ chordId: String, @ViewBuilder diagram: () -> some View) -> some View {
        VStack(spacing: 4) {
            Text(state.chords.chordNotation.display(chordId)).font(.caption.bold())
            diagram()
        }
    }
}
