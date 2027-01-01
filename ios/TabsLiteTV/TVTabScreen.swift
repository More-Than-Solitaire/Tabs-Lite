import SharedStubs
import SwiftUI

/// A tab with its buttons above it and its chords beside it; the rest is in `TVTabSettings`. The remote scrolls the tab
/// once it's moved down to it, and its play button runs autoscroll from anywhere.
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
    @State private var choosingPlaylists = false
    @State private var showingSettings = false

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
        .sheet(isPresented: $choosingPlaylists) { TVPlaylistChecklist(viewModel: viewModel) }
        .fullScreenCover(isPresented: $showingSettings) {
            TVTabSettings(viewModel: viewModel) { router.open($0) }
        }
        .fullScreenCover(isPresented: Binding(get: { state.chordDetails != nil }, set: { if !$0 { viewModel.onChordDetailsDismiss() } })) {
            TVChordDetails(viewModel: viewModel) {
                viewModel.onChordDetailsDismiss()
                router.open(.account)
            }
        }
    }

    private var speed: Double {
        Autoscroll.pointsPerSecond(delayMs: state.autoscroll.shownDelayMs) * state.fontSizeSp / Self.phoneFontSize
    }

    private func header(_ tab: SharedStubs.Tab) -> some View {
        HStack(spacing: 24) {
            iconButton(state.autoscroll.paused ? "play.fill" : "pause.fill", L.s(state.autoscroll.paused ? "generic_action_play" : "generic_action_pause")) {
                viewModel.onAutoscrollButtonClick()
            }
            .focused($playFocused)
            HStack(alignment: .firstTextBaseline, spacing: 24) {
                Text(tab.songName).font(.title3).lineLimit(1)
                Text(tab.artistName).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
            // the easier keys are in the settings
            let key = KeyPickerState(state)?.keyAndCapo ?? (tab.capo > 0 ? L.s("tab_capo", L.capo(tab.capo)) : "")
            if !key.isEmpty { Text(key).foregroundStyle(.secondary).lineLimit(1) }
            if let playlist = state.playlist { playlistControls(playlist) }
            // a tab a phone sent isn't stored, so it can't be kept
            if !state.isCopyFromPhone {
                iconButton(state.isFavorite ? "heart.fill" : "heart", L.s("tab_favorite_button_accessibility_text")) { viewModel.onFavoriteButtonClick() }
                    .accessibilityAddTraits(state.isFavorite ? .isSelected : [])
                iconButton("text.badge.plus", L.s("title_add_to_playlist_dialog")) { choosingPlaylists = true }
            }
            if state.hasChords {
                Button { viewModel.onChordsPinnedToggled(pinChords: !state.chords.pinnedInLandscape, landscape: true) } label: {
                    // the hidden symbol keeps the button the size of the others, whose icons are symbols
                    Image(systemName: "pin.fill").hidden().overlay {
                        Image(state.chords.pinnedInLandscape ? "ChordsPinned" : "Chords").resizable().aspectRatio(contentMode: .fill)
                    }
                }
                .accessibilityLabel(L.s("ios_pin_chords"))
                .accessibilityAddTraits(state.chords.pinnedInLandscape ? .isSelected : [])
            }
            iconButton("gearshape.fill", L.s("tab_tv_settings")) { showingSettings = true }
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

    private func iconButton(_ symbol: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Image(systemName: symbol) }.accessibilityLabel(label)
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
                    onChordClick: { _, _ in },
                    spacing: state.compactSpacing ? .compact : .normal,
                    smallestTablature: 0,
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
        .overlay {
            TVTabSurface(scroller: model.scroller, hasChordsBeside: showsChords) { viewModel.onAutoscrollButtonClick() }
        }
    }

    /// Every chord of the tab with its diagram, which opens the chord's other shapes
    private var chordColumn: some View {
        ScrollView(showsIndicators: false) {
            LazyVStack(spacing: 20) {
                if state.chords.instrument == .piano {
                    ForEach(state.chords.pinnedPianoChords, id: \.self) { voicing in
                        chordButton(voicing.chordId) { PianoKeyboardView(voicing: voicing, notation: state.chords.chordNotation).frame(width: 200) }
                    }
                } else {
                    ForEach(state.chords.pinnedVariations) { variation in
                        chordButton(variation.chordId) { ChordDiagramView(variation: variation, showStringLabels: false, labelSize: 16).frame(height: 110) }
                    }
                }
            }
            // room for the chord with focus, which grows
            .padding(20)
        }
        .frame(width: state.chords.instrument == .piano ? 270 : 190)
        .focusSection()
    }

    private func chordButton(_ chordId: String, @ViewBuilder diagram: () -> some View) -> some View {
        let name = state.chords.chordNotation.display(chordId)
        return Button { viewModel.onChordClick(chord: chordId) } label: {
            VStack(spacing: 4) {
                Text(name).font(.caption.bold())
                diagram()
            }
            .frame(maxWidth: .infinity)
            .padding(8)
        }
        .buttonStyle(.card)
        .accessibilityLabel(name)
    }
}
