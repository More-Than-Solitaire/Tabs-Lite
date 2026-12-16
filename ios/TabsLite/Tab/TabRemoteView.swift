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
            if state.chords.pinned && state.hasChords {
                PinnedChordsStrip(chords: state.chords) { viewModel.onChordClick(chord: $0) }
            }
        }
    }

    // MARK: - Parts

    /// Why the TV doesn't show the tab; one that took longer than expected may still have opened it
    private var problem: MessageKey? { remote.shownTabId != nil && remote.shownTabId == state.tab?.tabId ? nil : remote.problem }

    private var isWaiting: Bool { remote.isReconnecting || (remote.shownTabId == nil && problem == nil) }

    private var statusText: String {
        if remote.isReconnecting { return L.s("tab_remote_reconnecting", remote.tvName) }
        if let problem { return L.s(problem.rawValue) }
        return isWaiting ? L.s("tab_remote_waiting") : L.s("tab_remote_casting_to", remote.tvName)
    }

    private var status: some View {
        HStack {
            if isWaiting { ProgressView() }
            Text(statusText).font(.headline).frame(maxWidth: .infinity, alignment: .leading)
            if problem != nil && !remote.isReconnecting {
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
        HStack(spacing: 40) {
            Button { viewModel.onCastScrollPage(forward: false) } label: { Image(systemName: "chevron.up").font(.title) }
                .accessibilityLabel(L.s("tab_remote_page_up"))
            Button { viewModel.onCastAutoscroll(running: !remote.isAutoscrolling) } label: {
                Image(systemName: remote.isAutoscrolling ? "pause.fill" : "play.fill").font(.largeTitle).frame(width: 64, height: 64)
            }
            .buttonStyle(.borderedProminent)
            .buttonBorderShape(.circle)
            .accessibilityLabel(L.s(remote.isAutoscrolling ? "tab_remote_pause" : "tab_remote_play"))
            Button { viewModel.onCastScrollPage(forward: true) } label: { Image(systemName: "chevron.down").font(.title) }
                .accessibilityLabel(L.s("tab_remote_page_down"))
        }
        if let speed = remote.autoscrollSpeed {
            HStack {
                Image(systemName: "gauge.with.needle").accessibilityHidden(true)
                RemoteSlider(tvValue: speed, label: L.s("tab_remote_speed")) { viewModel.onCastAutoscrollSpeed(speed: $0) }
            }
        }
    }

    @ViewBuilder private var viewControls: some View {
        HStack(spacing: 20) {
            Button { viewModel.onCastTranspose(halfSteps: -1) } label: { Image(systemName: "minus") }
                .accessibilityLabel(L.s("tab_remote_transpose_down"))
            Text(L.s("tab_transpose", remote.shownTabId == nil ? state.transpose : remote.transpose))
            Button { viewModel.onCastTranspose(halfSteps: 1) } label: { Image(systemName: "plus") }
                .accessibilityLabel(L.s("tab_remote_transpose_up"))
            Button { viewModel.onCastZoom(bigger: false) } label: { Image(systemName: "textformat.size.smaller") }
                .accessibilityLabel(L.s("tab_remote_text_smaller"))
            Button { viewModel.onCastZoom(bigger: true) } label: { Image(systemName: "textformat.size.larger") }
                .accessibilityLabel(L.s("tab_remote_text_bigger"))
        }
        .font(.title3)
        if state.hasChords {
            Toggle(L.s("tab_simplify"), isOn: Binding(get: { remote.isSimplified }, set: { viewModel.onCastSimplify(enabled: $0) }))
                .toggleStyle(.button)
        }
        if let chord = remote.currentChord {
            VStack {
                Text(L.s("tab_remote_current_chord")).font(.caption)
                Text(chord).font(.largeTitle.bold())
            }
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
}

/// A slider for something the TV says. It stays under the finger while dragged, and where it was left until the TV
/// says something new, rather than jumping to what the TV last said.
private struct RemoteSlider: View {
    let tvValue: Double
    let label: String
    var onChange: (Double) -> Void = { _ in }
    let onRelease: (Double) -> Void
    @State private var held: Double?

    var body: some View {
        Slider(
            value: Binding(
                get: { held ?? tvValue },
                set: {
                    held = $0
                    onChange($0)
                }
            ),
            in: 0...1
        ) {
            Text(label)
        } onEditingChanged: { editing in
            if !editing, let held { onRelease(held) }
        }
        .onChange(of: tvValue) { _, _ in held = nil }
    }
}
