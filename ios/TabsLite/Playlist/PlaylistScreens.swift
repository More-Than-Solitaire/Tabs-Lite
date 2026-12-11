import SharedStubs
import SwiftUI

/// A playlist (`PlaylistScreen.kt`): its title and description to edit, its songs to reorder with Edit and
/// remove with a swipe, sharing it with a link (Pro), and deleting it
struct PlaylistScreen: View {
    let viewModel: any PlaylistViewModeling
    @Environment(Router.self) private var router
    @State private var editMode: EditMode = .inactive
    @State private var confirmingDelete = false
    @State private var showingShare = false
    @State private var addingToPlaylist = false
    @State private var title = ""
    @State private var description = ""

    private var state: PlaylistUiState { viewModel.state }

    var body: some View {
        List(selection: selection) {
            Section {
                TextField(L.s("placeholder_playlist_title"), text: $title)
                    .font(.title2.bold())
                    .onSubmit { viewModel.titleChanged(newTitle: title) }
                TextField(L.s("placeholder_playlist_description"), text: $description, axis: .vertical)
                    .foregroundStyle(.secondary)
                    .onSubmit { viewModel.descriptionChanged(newDescription: description) }
                if let link = state.shareLink {
                    Label(L.s("playlist_shared_status"), systemImage: "link")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .help(link)
                }
            }
            .selectionDisabled()

            Section {
                ForEach(state.songs) { song in
                    NavigationLink(value: Route.playlistEntry(entryId: song.entry.entryId)) {
                        SongRow(tab: song.tab)
                    }
                    .tag(song.entry.entryId)
                }
                .onMove { from, to in
                    guard let fromIndex = from.first else { return }
                    // List's destination counts the moved row; the ViewModel wants the row's final index
                    viewModel.reorderPlaylistEntry(fromIndex: fromIndex, toIndex: to > fromIndex ? to - 1 : to)
                }
                .onDelete { offsets in
                    for index in offsets { viewModel.entryRemoved(entry: state.songs[index].entry) }
                }
            }
        }
        .overlay {
            if state.songs.isEmpty {
                ContentUnavailableView(L.s("message_empty_list"), systemImage: "music.note.list", description: Text(L.s("playlist_empty_description")))
            }
        }
        .navigationTitle(state.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if state.canShare, state.isPlus, let link = state.shareLink, let url = URL(string: link) {
                    ShareLink(item: url, subject: Text(state.title)) {
                        Label(L.s("playlist_action_send_link"), systemImage: "square.and.arrow.up")
                    }
                }
                Menu {
                    // sharing needs Pro: without it, Share opens the Pro screen (as on Android). An edition
                    // without accounts can't share playlists.
                    if state.canShare {
                        Button { if state.isPlus { showingShare = true } else { router.push(.account) } } label: {
                            Label(L.s("playlist_action_share"), systemImage: "link")
                        }
                    }
                    if state.canShare && state.isPlus && state.shareLink != nil {
                        Button { viewModel.stopSharing() } label: {
                            Label(L.s("playlist_action_stop_sharing"), systemImage: "link.badge.plus")
                        }
                    }
                    Button(role: .destructive) { confirmingDelete = true } label: {
                        Label(L.s("generic_action_delete"), systemImage: "trash")
                    }
                } label: {
                    Label(L.s("generic_action_more"), systemImage: "ellipsis.circle")
                }
                EditButton()
            }
            if editMode.isEditing && state.selection.isSelecting {
                ToolbarItemGroup(placement: .bottomBar) {
                    Button(L.s("song_selection_action_clear")) { viewModel.clearSongSelection() }
                    Spacer()
                    Button(L.s("title_add_to_playlist_dialog")) { addingToPlaylist = true }
                }
            }
        }
        .environment(\.editMode, $editMode)
        .onAppear {
            title = state.title
            description = state.description
            if ScreenshotOptions.sheet == .sharePlaylist { showingShare = true }
        }
        .onDisappear {
            if !title.isEmpty && title != state.title { viewModel.titleChanged(newTitle: title) }
            if description != state.description { viewModel.descriptionChanged(newDescription: description) }
        }
        .onChange(of: editMode.isEditing) { _, editing in
            if !editing {
                viewModel.clearSongSelection()
                if title != state.title { viewModel.titleChanged(newTitle: title) }
                if description != state.description { viewModel.descriptionChanged(newDescription: description) }
            }
        }
        .confirmationDialog(L.s("generic_action_delete"), isPresented: $confirmingDelete, titleVisibility: .visible) {
            Button(L.s("generic_action_delete"), role: .destructive) {
                viewModel.playlistDeleted()
                router.pop()
            }
        } message: {
            Text(state.title)
        }
        .sheet(isPresented: $showingShare) {
            SharePlaylistSheet(state: state, viewModel: viewModel)
        }
        .sheet(isPresented: $addingToPlaylist) {
            AddToPlaylistSheet(
                playlists: state.selection.playlists,
                selected: state.selection.targetPlaylist,
                onSelect: { viewModel.chooseSelectionTargetPlaylist(playlist: $0) },
                onCreate: { viewModel.createSelectionTargetPlaylist(title: $0, description: $1) },
                onAdd: {
                    viewModel.addSelectedSongsToPlaylist()
                    editMode = .inactive
                }
            )
        }
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown)
    }

    private var selection: Binding<Set<Int>> {
        Binding(
            get: { state.selection.selectedEntryIds },
            set: { newValue in
                for id in state.selection.selectedEntryIds.symmetricDifference(newValue) { viewModel.toggleSongSelected(entryId: id) }
            }
        )
    }
}

/// Share a playlist with a link (`SharePlaylistDialog.kt`)
private struct SharePlaylistSheet: View {
    let state: PlaylistUiState
    let viewModel: any PlaylistViewModeling
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                Text(L.s("playlist_share_dialog_message"))
                if let error = state.shareError {
                    Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.red)
                }
                if let link = state.shareLink, let url = URL(string: link) {
                    ShareLinkField(link: link)
                    ShareLink(item: url) {
                        Label(L.s("playlist_action_send_link"), systemImage: "square.and.arrow.up")
                    }
                    .buttonStyle(.borderedProminent)
                    Button(L.s("playlist_action_stop_sharing"), role: .destructive) { viewModel.stopSharing() }
                } else {
                    Button {
                        // send the new link right away, as on Android
                        viewModel.share { link in Task { @MainActor in presentShareSheet(for: link) } }
                    } label: {
                        if state.isUpdatingShare { ProgressView() } else { Label(L.s("playlist_action_share"), systemImage: "link") }
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(state.isUpdatingShare)
                }
                Spacer()
            }
            .padding()
            .navigationTitle(L.s("playlist_share_dialog_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
            }
        }
        .presentationDetents([.medium])
    }
}

/// A playlist someone shared with a link (`SharedPlaylistScreen.kt`): read-only, with Save a copy
struct SharedPlaylistScreen: View {
    let viewModel: any SharedPlaylistViewModeling
    @Environment(Router.self) private var router

    private var state: SharedPlaylistUiState { viewModel.state }

    var body: some View {
        Group {
            switch state.status {
            case .loading:
                ProgressView()
            case .notFound:
                // without accounts, a playlist shared only with people can't be opened either
                ContentUnavailableView(
                    L.s("shared_playlist_title"),
                    systemImage: "link.badge.plus",
                    description: Text(L.s(state.notFoundMayBePrivate ? "shared_playlist_not_found_or_private" : "shared_playlist_not_found"))
                )
            case .error:
                ContentUnavailableView {
                    Label(L.s("shared_playlist_title"), systemImage: "wifi.exclamationmark")
                } description: {
                    Text(L.s("shared_playlist_load_failed"))
                } actions: {
                    Button(L.s("generic_action_try_again")) { viewModel.retry() }
                }
            case .loaded(let playlist):
                List {
                    Section {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(playlist.title).font(.title2.bold())
                            if !playlist.description.isEmpty { Text(playlist.description).foregroundStyle(.secondary) }
                            Text(L.s("shared_playlist_read_only")).font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                    Section {
                        if playlist.entries.isEmpty {
                            Text(L.s("shared_playlist_empty")).foregroundStyle(.secondary)
                        }
                        ForEach(Array(playlist.entries.enumerated()), id: \.offset) { _, entry in
                            NavigationLink(value: Route.tab(tabId: entry.tabId)) {
                                VStack(alignment: .leading) {
                                    Text(entry.songName.isEmpty ? L.s("shared_playlist_unnamed_tab") : entry.songName).font(.headline)
                                    if !entry.artistName.isEmpty { Text(entry.artistName).font(.subheadline).foregroundStyle(.secondary) }
                                }
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle(L.s("shared_playlist_title"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if case .loaded = state.status {
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        viewModel.saveCopy { playlistId in router.replaceTop(with: .playlist(playlistId: playlistId)) }
                    } label: {
                        if state.isSaving { ProgressView() } else { Text(L.s("shared_playlist_action_save_copy")) }
                    }
                    .disabled(state.isSaving)
                }
            }
        }
    }
}

#Preview("Playlist") {
    NavigationStack { PlaylistScreen(viewModel: FakePlaylistViewModel(playlistId: 1)) }.environment(Router())
}

#Preview("Shared playlist") {
    NavigationStack { SharedPlaylistScreen(viewModel: FakeSharedPlaylistViewModel(shareId: "abc")) }.environment(Router())
}
