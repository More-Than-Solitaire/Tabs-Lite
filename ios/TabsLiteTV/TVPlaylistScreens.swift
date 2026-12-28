import SharedStubs
import SwiftUI

/// A playlist: its songs in order, each with a menu to move or remove it, and buttons to rename and delete it
struct TVPlaylistScreen: View {
    let playlistId: Int
    @Environment(TVRouter.self) private var router
    @State private var viewModel: (any PlaylistViewModeling)?
    @State private var editing = false
    @State private var confirmingDelete = false

    var body: some View {
        ZStack {
            if let viewModel { content(viewModel) }
        }
        .toolbar(.hidden, for: .tabBar)
        .onAppear { if viewModel == nil { viewModel = TVScreens.playlist(playlistId) } }
    }

    private func content(_ viewModel: any PlaylistViewModeling) -> some View {
        let state = viewModel.state
        return ScrollView {
            VStack(alignment: .leading, spacing: 32) {
                HStack(spacing: 24) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(state.title).font(.title2).lineLimit(1)
                        if !state.description.isEmpty { Text(state.description).foregroundStyle(.secondary).lineLimit(2) }
                    }
                    Spacer()
                    Button { editing = true } label: { Image(systemName: "pencil") }
                        .accessibilityLabel(L.s("ios_tv_edit_playlist"))
                    Button { confirmingDelete = true } label: { Image(systemName: "trash") }
                        .accessibilityLabel(L.s("generic_action_delete"))
                }
                .focusSection()
                Text(L.s(state.songs.isEmpty ? "ios_tv_playlist_empty" : "ios_tv_playlist_hint"))
                    .font(.callout)
                    .foregroundStyle(.secondary)
                LazyVStack(spacing: 24) {
                    ForEach(Array(state.songs.enumerated()), id: \.element.id) { index, song in
                        TVCard(title: "\(index + 1). \(song.tab.songName)", subtitle: song.tab.artistName) {
                            router.open(.playlistEntry(entryId: song.entry.entryId))
                        }
                        .contextMenu { songMenu(viewModel, song.entry, at: index) }
                    }
                }
                .focusSection()
            }
            .padding(40)
        }
        .tvMessage(state.userMessage) { viewModel.onUserMessageShown() }
        .sheet(isPresented: $editing) {
            TVPlaylistForm(heading: L.s("ios_tv_edit_playlist"), title: state.title, description: state.description) { title, description in
                if title != state.title { viewModel.titleChanged(newTitle: title) }
                if description != state.description { viewModel.descriptionChanged(newDescription: description) }
            }
        }
        .confirmationDialog(L.s("playlist_delete_confirm_title"), isPresented: $confirmingDelete, titleVisibility: .visible) {
            Button(L.s("generic_action_delete"), role: .destructive) {
                viewModel.playlistDeleted()
                router.back()
            }
            Button(L.s("generic_action_cancel"), role: .cancel) {}
        } message: {
            Text(L.s("playlist_delete_confirm_message"))
        }
    }

    @ViewBuilder private func songMenu(_ viewModel: any PlaylistViewModeling, _ entry: PlaylistEntry, at index: Int) -> some View {
        let songs = viewModel.state.songs
        if index > 0, index - 1 < songs.count {
            Button(L.s("playlist_song_move_up")) {
                viewModel.moveEntry(entryId: entry.entryId, targetEntryId: songs[index - 1].entry.entryId, after: false)
            }
        }
        if index + 1 < songs.count {
            Button(L.s("playlist_song_move_down")) {
                viewModel.moveEntry(entryId: entry.entryId, targetEntryId: songs[index + 1].entry.entryId, after: true)
            }
        }
        Button(L.s("playlist_song_remove"), role: .destructive) { viewModel.entryRemoved(entry: entry) }
    }
}

/// A playlist's name and description to type, for a new playlist or one that's there
struct TVPlaylistForm: View {
    let heading: String
    let onSave: (_ title: String, _ description: String) -> Void
    @State private var title: String
    @State private var description: String
    @Environment(\.dismiss) private var dismiss

    init(heading: String, title: String = "", description: String = "", onSave: @escaping (_ title: String, _ description: String) -> Void) {
        self.heading = heading
        self.onSave = onSave
        _title = State(initialValue: title)
        _description = State(initialValue: description)
    }

    private var trimmedTitle: String { title.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        VStack(alignment: .leading, spacing: 32) {
            Text(heading).font(.title3)
            TextField(L.s("placeholder_playlist_title"), text: $title)
            TextField(L.s("placeholder_playlist_description"), text: $description)
            HStack(spacing: 24) {
                Button(L.s("generic_action_save")) {
                    onSave(trimmedTitle, description)
                    dismiss()
                }
                .disabled(trimmedTitle.isEmpty)
                Button(L.s("generic_action_cancel"), role: .cancel) { dismiss() }
            }
        }
        .frame(maxWidth: 1000)
        .padding(60)
    }
}

/// The user's playlists with a check mark at each that has the tab shown, to add it or remove it, and a button to make one for it
struct TVPlaylistChecklist: View {
    let viewModel: any TabViewModeling
    @State private var creating = false
    /// The IDs of the playlists there were when the user asked for a new one, which the tab is added to once it's in the list
    @State private var knownBeforeCreating: Set<Int>?
    @Environment(\.dismiss) private var dismiss

    private var checklist: PlaylistChecklistUiState { viewModel.state.playlistChecklist }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Text(L.s("title_add_to_playlist_dialog")).font(.title3)
                ForEach(checklist.playlists) { playlist in
                    let hasTab = checklist.withAll.contains(playlist.playlistId)
                    Button {
                        change(add: hasTab ? [] : [playlist], remove: hasTab ? [playlist] : [])
                    } label: {
                        HStack {
                            Text(playlist.title).lineLimit(1)
                            Spacer()
                            if hasTab { Image(systemName: "checkmark").accessibilityHidden(true) }
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .accessibilityAddTraits(hasTab ? .isSelected : [])
                }
                Button { creating = true } label: {
                    Label(L.s("title_create_playlist_dialog"), systemImage: "plus").frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .frame(maxWidth: 1000)
            .padding(60)
        }
        .sheet(isPresented: $creating) {
            TVPlaylistForm(heading: L.s("title_create_playlist_dialog")) { title, description in
                knownBeforeCreating = Set(checklist.playlists.map(\.playlistId))
                viewModel.onCreatePlaylist(title: title, description: description)
            }
        }
        .onChange(of: checklist.playlists) { _, playlists in
            guard let known = knownBeforeCreating, let created = playlists.first(where: { !known.contains($0.playlistId) }) else { return }
            knownBeforeCreating = nil
            change(add: [created], remove: [])
        }
    }

    private func change(add: [Playlist], remove: [Playlist]) {
        viewModel.onPlaylistsChanged(add: add, remove: remove)
        dismiss()
    }
}

extension View {
    /// Shows what a ViewModel wants said for a few seconds, then calls `onShown`
    func tvMessage(_ message: UserMessage?, onShown: @escaping () -> Void) -> some View {
        overlay(alignment: .bottom) {
            if let message {
                Text(L.message(message))
                    .padding(24)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
                    .task(id: message.id) {
                        try? await Task.sleep(for: .seconds(4))
                        if !Task.isCancelled { onShown() }
                    }
            }
        }
    }
}
