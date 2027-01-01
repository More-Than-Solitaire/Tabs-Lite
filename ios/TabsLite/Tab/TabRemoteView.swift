import SharedStubs
import SwiftUI

/// The remote for the TV showing the tab (`TabRemote.kt`), as a panel over the bottom of the tab screen: a bar with
/// what the TV shows, autoscroll's play/pause and a line of how far through the tab it is, which pulls up into all the
/// controls, with paging and autoscroll at the bottom, nearest the thumb. Leave `barHeight` clear under the tab.
struct TabRemotePanel: View {
    let state: TabUiState
    let remote: TabRemoteUiState
    let viewModel: any TabViewModeling
    let onPlaylistEntry: (Int) -> Void
    /// Whether the pinned chords go down the trailing side, so it keeps to the other side where there's room for both
    var besideChords = false
    /// Whether it shows all its controls, or only its bar
    @Binding var expanded: Bool
    /// How far the panel is being dragged, down positive
    @GestureState private var drag: CGFloat = 0
    /// The height of the controls under the bar, which it takes up to the most it's given
    @State private var controlsHeight: CGFloat = 0
    /// The height of `playback`, which stays below the others while they scroll
    @State private var playbackHeight: CGFloat = 0
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    /// How much of the bottom of the tab the collapsed panel covers, above the home indicator
    static let barHeight: CGFloat = 16 + 64 + 3
    /// The widest it gets
    private static let maxWidth: CGFloat = 640

    var body: some View {
        GeometryReader { space in
            VStack(spacing: 0) {
                header
                if expanded {
                    VStack(spacing: 0) {
                        ScrollView {
                            VStack(spacing: 20) {
                                status
                                if let capoAndTuning { Text(capoAndTuning).font(.subheadline) }
                                viewControls
                                playlist
                            }
                            .padding()
                            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { controlsHeight = $0 }
                        }
                        // the tab's top stays in view, so it's clear the panel is over it
                        .frame(height: min(controlsHeight, max(space.size.height - Self.barHeight - playbackHeight - 48, 0)))
                        playback
                            .padding(.horizontal)
                            .padding(.bottom)
                            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { playbackHeight = $0 }
                    }
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .frame(maxWidth: Self.maxWidth)
            // down under the home indicator too, so the tab doesn't show below it
            .background {
                UnevenRoundedRectangle(topLeadingRadius: 20, topTrailingRadius: 20).fill(.regularMaterial).ignoresSafeArea(edges: .bottom)
            }
            .offset(y: expanded ? max(drag, 0) : min(drag, 0) / 3)
            .padding(.leading, besideChords && space.size.width > Self.maxWidth + 32 ? 16 : 0)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: besideChords ? .bottomLeading : .bottom)
        }
    }

    // MARK: - Parts

    private var hasChords: Bool { remote.hasChords ?? state.hasChords }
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

    /// The handle, the bar and the line of how far through the tab the TV is; dragging or tapping it pulls the
    /// controls up or down
    private var header: some View {
        VStack(spacing: 0) {
            Capsule().fill(.secondary.opacity(0.5)).frame(width: 36, height: 5).padding(.top, 6).padding(.bottom, 5)
            HStack(spacing: 16) {
                Image(systemName: "tv").foregroundStyle(.tint).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(state.castTitle).font(.headline).lineLimit(1)
                    Text(statusText).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if expanded {
                    Button { setExpanded(false) } label: { Image(systemName: "chevron.down").frame(width: 44, height: 44) }
                        .accessibilityLabel(L.s("tab_remote_collapse"))
                } else {
                    playPauseButton(large: false)
                }
            }
            .padding(.horizontal)
            .frame(height: 64)
            // only shows how far the TV is: the tab on the phone is the way to move it
            ProgressView(value: min(max(remote.progress, 0), 1))
                .progressViewStyle(.linear)
                .frame(height: 3)
                .accessibilityLabel(L.s("tab_remote_progress"))
        }
        .contentShape(Rectangle())
        .onTapGesture { setExpanded(!expanded) }
        .gesture(
            DragGesture(minimumDistance: 8)
                .updating($drag) { value, drag, _ in drag = value.translation.height }
                .onEnded { value in
                    let moved = value.predictedEndTranslation.height
                    if moved < -60 { setExpanded(true) } else if moved > 60 { setExpanded(false) }
                }
        )
        .accessibilityAction(named: L.s(expanded ? "tab_remote_collapse" : "tab_remote_expand")) { setExpanded(!expanded) }
    }

    private func setExpanded(_ open: Bool) {
        withAnimation(.spring(duration: 0.3)) { expanded = open }
    }

    /// The capo and tuning, which the TV starts scrolled past. Nothing without a capo in standard tuning, or for
    /// another tab picked on the TV.
    private var capoAndTuning: String? {
        guard let tab = state.tab, state.castRemoteOnOtherTab == nil else { return nil }
        let parts = [
            tab.capo > 0 ? L.s("tab_capo", L.capo(tab.capo)) : nil,
            tab.tuning.isEmpty || tab.tuning == "E A D G B E" ? nil : L.s("tab_tuning", tab.tuning),
        ].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    /// While the TV doesn't show the tab: what it's waiting for or what went wrong, with Stop (and Try again)
    @ViewBuilder private var status: some View {
        if isWaiting || problem != nil {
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
    }

    /// Smart Scroll and autoscroll's speed, then paging and play/pause, at the bottom where the thumb is. Beside each other on an iPhone in
    /// landscape, to leave room for the rest.
    private var playback: some View {
        let layout = verticalSizeClass == .compact ? AnyLayout(HStackLayout(spacing: 20)) : AnyLayout(VStackLayout(spacing: 16))
        return layout {
            VStack(spacing: 12) {
                if state.autoscroll.offersFollowChords && remote.scrollsWith(tabId: state.tab?.tabId) { smartScroll }
                // the chords played set the pace of Smart Scroll
                if let speed = remote.autoscrollSpeed, !state.castFollowsChords {
                    HStack(spacing: 12) {
                        Text(L.s("tab_remote_speed_label")).font(.subheadline).accessibilityHidden(true)
                        RemoteSlider(tvValue: speed, label: L.s("tab_remote_speed")) { viewModel.onCastAutoscrollSpeed(speed: $0) }
                    }
                    .disabled(!remote.isReady)
                }
            }
            .frame(maxWidth: .infinity)
            HStack(spacing: 28) {
                pageButton(forward: false)
                playPauseButton(large: true)
                pageButton(forward: true)
            }
            .disabled(!remote.isReady)
        }
    }

    /// Turns Smart Scroll on or off: the phone listens and follows the chords, and the TV follows the phone. While it runs it says whether
    /// it has found the player's place.
    private var smartScroll: some View {
        HStack(spacing: 12) {
            Toggle(isOn: Binding(get: { state.castFollowsChords }, set: { viewModel.onCastAutoscrollModeChange(mode: $0 ? .followChords : .timed) })) {
                Label(L.s("tab_remote_smart_scroll"), systemImage: "mic")
            }
            .toggleStyle(.button)
            .buttonStyle(.bordered)
            if state.castFollowsChords && !state.autoscroll.paused {
                Text(L.s(followStatus)).font(.subheadline).foregroundStyle(.secondary)
            }
        }
    }

    /// The key of the string that says how following the chords is going
    private var followStatus: String {
        switch state.autoscroll.followStatus {
        case .following: "chord_follow_status_following"
        case .lost: "chord_follow_status_lost"
        default: "chord_follow_status_listening"
        }
    }

    private func playPauseButton(large: Bool) -> some View {
        Button { viewModel.onCastAutoscroll(running: !state.castAutoscrollRunning) } label: {
            Image(systemName: state.castAutoscrollRunning ? "pause.fill" : "play.fill")
                .font(large ? .largeTitle : .title2)
                .frame(width: large ? 64 : 44, height: large ? 64 : 44)
        }
        .buttonStyle(.tintProminent)
        .buttonBorderShape(.circle)
        .disabled(!remote.isReady)
        .accessibilityLabel(L.s(state.castAutoscrollRunning ? "tab_remote_pause" : "tab_remote_play"))
    }

    private func pageButton(forward: Bool) -> some View {
        Button { viewModel.onCastScrollPage(forward: forward) } label: {
            Image(systemName: forward ? "chevron.down" : "chevron.up").font(.title).frame(width: 44, height: 44)
        }
        .buttonStyle(.bordered)
        .buttonBorderShape(.circle)
        .accessibilityLabel(L.s(forward ? "tab_remote_page_down" : "tab_remote_page_up"))
    }

    /// The TV's key and text size, and how it shows chords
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
                simplify
                Toggle(L.s("tab_use_flats"), isOn: Binding(get: { useFlats }, set: { viewModel.onUseFlatsToggled(useFlats: $0, from: .remote) }))
            }
            .toggleStyle(.button)
            .buttonStyle(.bordered)
            .disabled(!remote.isReady)
        }
    }

    /// How far the TV simplifies chords, with a menu of the levels. A TV app that doesn't say its level gets a plain switch, as the menu
    /// couldn't show which one is on.
    @ViewBuilder private var simplify: some View {
        if remote.shownTabId != nil && remote.isSimplified && remote.simplifyLevel == nil {
            Toggle(L.s("tab_simplify"), isOn: Binding(get: { true }, set: { viewModel.onCastSimplify(enabled: $0) }))
        } else {
            let original = SimplifyChordsUiState.originalLevel
            let level = remote.isSimplified ? remote.simplifyLevel : original
            Menu {
                Picker(L.s("simplify_title"), selection: Binding(get: { level }, set: { if let level = $0 { viewModel.onCastSimplifyLevel(level: level) } })) {
                    ForEach(0...original, id: \.self) { Text(L.s("simplify_level_\($0)")).tag(Optional($0)) }
                }
            } label: {
                HStack(spacing: 4) {
                    Text(level.map { $0 < original ? L.s("simplify_short_\($0)") : L.s("tab_simplify") } ?? L.s("tab_simplify"))
                    Image(systemName: "chevron.up.chevron.down").imageScale(.small).accessibilityHidden(true)
                }
            }
        }
    }

    /// The playlist the tab was opened from, with its previous and next songs
    @ViewBuilder private var playlist: some View {
        if let playlist = state.playlist {
            HStack(spacing: 24) {
                Text(playlist.title).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                Button { if let id = playlist.previousEntryId { onPlaylistEntry(id) } } label: { Image(systemName: "backward.end.fill") }
                    .disabled(playlist.previousEntryId == nil)
                    .accessibilityLabel(L.s("shortcut_previous_song"))
                Button { if let id = playlist.nextEntryId { onPlaylistEntry(id) } } label: { Image(systemName: "forward.end.fill") }
                    .disabled(playlist.nextEntryId == nil)
                    .accessibilityLabel(L.s("shortcut_next_song"))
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
