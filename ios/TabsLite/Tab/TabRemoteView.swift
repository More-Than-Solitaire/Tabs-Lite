import SharedStubs
import SwiftUI

/// The tab screen while the phone controls a TV that shows the tab (`TabRemote.kt`): the tab itself is on the TV,
/// so this has what you reach for while playing. It shows what the TV says it shows.
struct TabRemoteView: View {
    let state: TabUiState
    let remote: TabRemoteUiState
    let viewModel: any TabViewModeling
    let onPlaylistEntry: (Int) -> Void
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @State private var space = CGSize.zero

    var body: some View {
        ScrollView {
            // a phone on its side has no room for everything in one column
            let layout = verticalSizeClass == .compact
                ? AnyLayout(HStackLayout(alignment: .top, spacing: 32))
                : AnyLayout(VStackLayout(spacing: 24))
            layout {
                VStack(spacing: 24) {
                    status
                    playback
                }
                VStack(spacing: 24) { viewControls }
            }
            .padding()
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if chordsPinned && verticalSizeClass != .compact {
                PinnedChordsStrip(chords: state.chords) { viewModel.onChordClick(chord: $0) }
            }
        }
        // on a phone on its side they'd cover the controls, so they go down the side
        .safeAreaInset(edge: .trailing, spacing: 0) {
            if chordsPinned && verticalSizeClass == .compact {
                ChordRail(chords: state.chords, space: space) {
                    viewModel.onChordClick(chord: $0)
                } onColumnsChange: {
                    viewModel.onPinnedChordColumnsChange(columns: $0)
                }
            }
        }
        .background { SpaceReader(space: $space) }
        .barsStayOpaque(chordsPinned && verticalSizeClass == .compact)
    }

    // MARK: - Parts

    private var hasChords: Bool { remote.hasChords ?? state.hasChords }
    /// Portrait and landscape each remember whether the chords are pinned
    private var landscape: Bool { TabPageLayout.isLandscape(width: space.width, height: space.height) }
    private var chordsPinned: Bool { state.chords.isPinned(landscape: landscape) && hasChords }
    private var useFlats: Bool { remote.useFlats ?? state.chords.useFlats }

    /// Why the TV doesn't show the tab; one that took longer than expected may still have opened it
    private var problem: MessageKey? { remote.shownTabId != nil && remote.shownTabId == state.tab?.tabId ? nil : remote.problem }

    private var isWaiting: Bool { remote.isConnecting || remote.isReconnecting || (remote.shownTabId == nil && problem == nil) }

    private var statusText: String {
        if remote.isConnecting { return L.s("tab_remote_connecting", remote.tvName) }
        if remote.isReconnecting { return L.s("tab_remote_reconnecting", remote.tvName) }
        if let problem { return L.s(problem.rawValue) }
        return isWaiting ? L.s("tab_remote_waiting") : L.s("tab_remote_casting_to", remote.tvName)
    }

    /// Which TV shows the tab, or a card with what it's waiting for or went wrong
    @ViewBuilder private var status: some View {
        if isWaiting || problem != nil {
            statusCard
        } else {
            Text(statusText).font(.subheadline).foregroundStyle(.secondary)
            if let capoAndTuning { Text(capoAndTuning).font(.subheadline) }
        }
    }

    /// How to play the tab that isn't in its chords: the TV starts below the header that says it. Nothing without a
    /// capo in standard tuning, or for another tab picked on the TV.
    private var capoAndTuning: String? {
        guard let tab = state.tab, state.castRemoteOnOtherTab == nil else { return nil }
        let parts = [
            tab.capo > 0 ? L.s("tab_capo", L.capo(tab.capo)) : nil,
            tab.tuning.isEmpty || tab.tuning == "E A D G B E" ? nil : L.s("tab_tuning", tab.tuning),
        ].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    private var statusCard: some View {
        HStack {
            if isWaiting { ProgressView() }
            Text(statusText).font(.headline).frame(maxWidth: .infinity, alignment: .leading)
            if problem != nil && remote.canRetry {
                Button(L.s("tab_remote_retry")) { viewModel.onCastRetry() }
            }
            Button(L.s("tab_remote_stop")) { viewModel.onCastStop() }
        }
        .padding()
        .background(.quaternary, in: RoundedRectangle(cornerRadius: 12))
    }

    @ViewBuilder private var playback: some View {
        RemoteSlider(tvValue: remote.progress, label: L.s("tab_remote_progress"), onChange: { viewModel.onCastSeek(percent: $0) }) {
            viewModel.onCastSeek(percent: $0)
        }
        .disabled(!remote.isReady)
        HStack(spacing: 28) {
            pageButton(forward: false)
            Button { viewModel.onCastAutoscroll(running: !remote.isAutoscrolling) } label: {
                Image(systemName: remote.isAutoscrolling ? "pause.fill" : "play.fill").font(.largeTitle).frame(width: 64, height: 64)
            }
            .buttonStyle(.borderedProminent)
            .buttonBorderShape(.circle)
            .accessibilityLabel(L.s(remote.isAutoscrolling ? "tab_remote_pause" : "tab_remote_play"))
            pageButton(forward: true)
        }
        .disabled(!remote.isReady)
        if let speed = remote.autoscrollSpeed {
            HStack(spacing: 12) {
                Text(L.s("tab_remote_speed_label")).font(.subheadline).accessibilityHidden(true)
                RemoteSlider(tvValue: speed, label: L.s("tab_remote_speed")) { viewModel.onCastAutoscrollSpeed(speed: $0) }
            }
            .disabled(!remote.isReady)
        }
    }

    private func pageButton(forward: Bool) -> some View {
        Button { viewModel.onCastScrollPage(forward: forward) } label: {
            Image(systemName: forward ? "chevron.down" : "chevron.up").font(.title).frame(width: 44, height: 44)
        }
        .buttonStyle(.bordered)
        .buttonBorderShape(.circle)
        .accessibilityLabel(L.s(forward ? "tab_remote_page_down" : "tab_remote_page_up"))
    }

    @ViewBuilder private var viewControls: some View {
        HStack(spacing: 8) {
            stepper(
                less: ("minus", "tab_remote_transpose_down"), more: ("plus", "tab_remote_transpose_up"),
                onStep: { viewModel.onCastTranspose(halfSteps: $0 ? 1 : -1) }
            ) {
                Text(L.s("tab_remote_transpose_label")).font(.caption)
                Text("\(remote.shownTabId == nil ? state.transpose : remote.transpose)").font(.headline)
            }
            stepper(
                less: ("textformat.size.smaller", "tab_remote_text_smaller"), more: ("textformat.size.larger", "tab_remote_text_bigger"),
                onStep: { viewModel.onCastZoom(bigger: $0) }
            ) {
                Text(L.s("tab_remote_text_size")).font(.caption)
            }
        }
        .disabled(!remote.isReady)
        if hasChords {
            HStack(spacing: 8) {
                Toggle(L.s("tab_simplify"), isOn: Binding(get: { remote.isSimplified }, set: { viewModel.onCastSimplify(enabled: $0) }))
                    .disabled(!remote.isReady)
                Toggle(L.s("tab_use_flats"), isOn: Binding(get: { useFlats }, set: { viewModel.onUseFlatsToggled(useFlats: $0, from: .remote) }))
                    .disabled(!remote.isReady)
                // the fingerings are on the phone, so they don't need the TV
                Toggle(isOn: Binding(
                    get: { state.chords.isPinned(landscape: landscape) },
                    set: { viewModel.onChordsPinnedToggled(pinChords: $0, landscape: landscape) }
                )) {
                    Label(L.s("tab_remote_chords"), systemImage: "pin")
                }
            }
            .toggleStyle(.button)
            .buttonStyle(.bordered)
        }
        if let playlist = state.playlist {
            HStack(spacing: 24) {
                Text(playlist.title).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                Button { if let id = playlist.previousEntryId { onPlaylistEntry(id) } } label: { Image(systemName: "backward.end.fill") }
                    .disabled(playlist.previousEntryId == nil)
                    .accessibilityLabel(L.s("generic_action_back"))
                Button { if let id = playlist.nextEntryId { onPlaylistEntry(id) } } label: { Image(systemName: "forward.end.fill") }
                    .disabled(playlist.nextEntryId == nil)
                    .accessibilityLabel(L.s("generic_action_next"))
            }
            .padding()
            .background(.quaternary, in: RoundedRectangle(cornerRadius: 12))
        }
    }

    /// What's changed, between buttons for less and more of it, each an icon with the key of its description
    private func stepper(
        less: (icon: String, label: String), more: (icon: String, label: String),
        onStep: @escaping (Bool) -> Void, @ViewBuilder value: () -> some View
    ) -> some View {
        HStack(spacing: 0) {
            Button { onStep(false) } label: { Image(systemName: less.icon).frame(width: 44, height: 44) }
                .accessibilityLabel(L.s(less.label))
            VStack(spacing: 2) { value() }.frame(maxWidth: .infinity)
            Button { onStep(true) } label: { Image(systemName: more.icon).frame(width: 44, height: 44) }
                .accessibilityLabel(L.s(more.label))
        }
        .frame(minHeight: 60)
        .background(.quaternary, in: RoundedRectangle(cornerRadius: 12))
    }
}

extension TabUiState {
    /// The song to name while casting: the one the TV shows, or the phone's own until the TV has said
    var castTitle: String { castRemote?.title ?? tab?.songName ?? "" }

    /// The TV, when it shows another tab than this screen's, since somebody picked another one there
    var castRemoteOnOtherTab: TabRemoteUiState? {
        guard let castRemote, let shownTabId = castRemote.shownTabId, shownTabId != tab?.tabId else { return nil }
        return castRemote
    }
}

/// Where a `RemoteSlider`'s thumb is
struct RemoteSliderPosition {
    private var isDragging = false
    /// Where the user put the thumb, until the TV says something new
    private(set) var held: Double?

    func shown(tvValue: Double) -> Double { held ?? tvValue }

    mutating func move(to value: Double) { held = value }

    mutating func draggingChanged(_ dragging: Bool) { isDragging = dragging }

    /// The TV also reports while the thumb is dragged (dragging the position scrolls it), when the thumb stays
    /// under the finger
    mutating func tvValueChanged() {
        if !isDragging { held = nil }
    }
}

/// A slider for something the TV says. It stays under the finger while dragged, and where it was left until the TV
/// says something new, rather than jumping to what the TV last said.
private struct RemoteSlider: View {
    let tvValue: Double
    let label: String
    var onChange: (Double) -> Void = { _ in }
    let onRelease: (Double) -> Void
    @State private var position = RemoteSliderPosition()

    var body: some View {
        Slider(
            value: Binding(
                get: { position.shown(tvValue: tvValue) },
                set: {
                    position.move(to: $0)
                    onChange($0)
                }
            ),
            in: 0...1
        ) {
            Text(label)
        } onEditingChanged: { editing in
            position.draggingChanged(editing)
            if !editing, let held = position.held { onRelease(held) }
        }
        .onChange(of: tvValue) { _, _ in position.tvValueChanged() }
    }
}
