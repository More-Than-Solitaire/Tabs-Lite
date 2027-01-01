import SharedStubs
import SwiftUI

/// A playlist (`PlaylistScreen.kt`): its title and description, its songs to pick or reorder from the
/// menu and remove with a swipe, sharing it with a link or with people (Pro), and deleting it
struct PlaylistScreen: View {
    let viewModel: any PlaylistViewModeling
    @Environment(Router.self) private var router
    @State private var editMode: EditMode = .inactive
    @State private var confirmingDelete = false
    @State private var showingShare = false
    @State private var choosingExport = false
    /// Whether the user hid the progress of the export, which carries on
    @State private var exportHidden = false
    /// What was just tapped that needs Pro (the key of a string), or nil
    @State private var proNeeded: String?
    @State private var choosingPlaylists = false
    @State private var choosingTags = false
    @State private var confirmingRemove = false
    /// What the sheet that changes the title and description opened with, or nil while it's closed
    @State private var editedDetails: PlaylistDetails?
    /// Whether the title above the songs is on screen, so the bar leaves it out
    @State private var titleShown = true
    /// What's typed in the field that finds songs
    @State private var findText = ""
    /// Whether that field is open
    @State private var finding = false

    private var state: PlaylistUiState { viewModel.state }
    /// What the songs are filtered by, or nil if they aren't
    private var filter: SongFilterUiState? { state.list.filter }

    /// The list and its toolbars, apart from `body` since the compiler gives up on one expression with everything
    private var list: some View {
        List(selection: selection) {
            details

            Section {
                // the rows as drawn: `state` is read live, so after a sync the offsets below could mean other songs in it
                let songs = state.songs
                if let filter, filter.isFiltering {
                    SongFilterSummary(
                        filter: filter,
                        countText: L.s("ios_favorites_filter_count", String(filter.shownCount), String(filter.totalCount)),
                        onToggle: viewModel.toggleFilter
                    ) {
                        findText = ""
                        viewModel.clearFilter()
                    }
                    .selectionDisabled()
                }
                ForEach(songs) { song in
                    NavigationLink(value: Route.playlistEntry(entryId: song.entry.entryId)) {
                        SongRow(
                            tab: song.tab, hasNewResponse: state.newResponseTabIds.contains(song.tab.tabId), tags: state.tagsOfTabs[song.tab.tabId] ?? [],
                            detail: state.list.lastPlayed.map { L.lastPlayed($0[song.tab.tabId], addedAt: song.entry.dateAdded) }
                                ?? state.list.timesPlayed.map { L.timesPlayed($0[song.tab.tabId] ?? 0) }
                        )
                            .tabMenu(song.tab) { menuItems(song, in: songs) }
                    }
                    .tag(song.entry.entryId)
                    .highlightedWhenOpen(.playlistEntry(entryId: song.entry.entryId))
                    // where a song would go isn't clear in another order, or while some are left out
                    .moveDisabled(!state.canReorder)
                    // not `onDelete`, which adds a minus to each row beside the circle that picks it
                    .swipeActions {
                        Button(L.s("playlist_song_remove"), systemImage: "trash", role: .destructive) { viewModel.removeSong(entry: song.entry) }
                    }
                }
                .onMove { from, to in
                    // by entry IDs, as Android does, since the ViewModel's list may already be newer than `songs`.
                    // `to` is an index in the list before the move, counting the moved row.
                    guard let fromIndex = from.first, songs.indices.contains(fromIndex), to != fromIndex, to != fromIndex + 1 else { return }
                    let after = to > fromIndex
                    let targetIndex = after ? to - 1 : to
                    guard songs.indices.contains(targetIndex) else { return }
                    viewModel.moveEntry(entryId: songs[fromIndex].entry.entryId, targetEntryId: songs[targetIndex].entry.entryId, after: after)
                }
            }
        }
        .readableWidth(listMaxWidth)
        .overlay {
            if state.songs.isEmpty && filter != nil {
                ContentUnavailableView(L.s("playlist_filter_no_results"), systemImage: "magnifyingglass")
            } else if state.songs.isEmpty && !state.list.isLoading {
                ContentUnavailableView(L.s("message_empty_list"), systemImage: "music.note.list", description: Text(L.s("playlist_empty_description")))
            }
        }
        .modifier(PlaylistFilter(viewModel: viewModel, findText: $findText, finding: $finding, isEditing: editMode.isEditing))
        .barTitle(state.title, isHidden: titleShown && filter == nil)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if editMode.isEditing {
                    Button(L.s("generic_action_done")) { editMode = .inactive }.bold()
                } else {
                    // an edition without Pro can't share playlists
                    if state.canShare {
                        Button(L.s("playlist_action_share"), systemImage: "square.and.arrow.up", action: share)
                    }
                    moreMenu
                }
            }
            if showsSelectionToolbar {
                ToolbarItemGroup(placement: .bottomBar) {
                    // iOS 26 cuts it short even where there's room, without a fixed size
                    Text(L.s("ios_songs_selected", state.selection.selectedEntryIds.count)).font(.footnote).fixedSize()
                    Spacer()
                    SongSelectionButtons(
                        selection: state.selection,
                        removeLabel: L.s("playlist_song_remove"),
                        removeQuestion: L.s("playlist_entry_remove_confirm_title"),
                        removedCount: state.selection.selectedEntryIds.count,
                        confirmingRemove: $confirmingRemove,
                        onAddToFavorites: {
                            viewModel.addSelectedSongsToFavorites()
                            editMode = .inactive
                        },
                        onPlaylists: { choosingPlaylists = true },
                        onTags: { choosingTags = true },
                        onRemove: {
                            viewModel.removeSelectedSongs()
                            editMode = .inactive
                        }
                    )
                }
            }
        }
    }

    /// Everything there is to do with the playlist, apart from sharing it
    private var moreMenu: some View {
        Menu {
            Button(L.s("ios_edit_playlist_details"), systemImage: "pencil") {
                editedDetails = PlaylistDetails(title: state.title, description: state.description)
            }
            if state.canExport {
                Button(L.s("ios_select_or_move_songs"), systemImage: "checkmark.circle") { editMode = .active }
                Button(L.s("action_filter"), systemImage: "line.3.horizontal.decrease") { finding = true }
                SortMenu(options: state.list.sortOptions, selected: state.list.sortBy, label: \.label) { viewModel.sort(sortBy: $0) }
                Button(L.s("action_export_playlist"), systemImage: "square.and.arrow.up.on.square") {
                    exportHidden = false
                    choosingExport = true
                }
            }
            Button(L.s("generic_action_delete"), systemImage: "trash", role: .destructive) { confirmingDelete = true }
        } label: {
            Label(L.s("generic_action_more"), systemImage: "ellipsis.circle")
        }
        // on the menu's button, which iOS 26 and iPads point the question at; nothing inside the menu can show it
        .confirmationDialog(L.s("playlist_delete_confirm_title"), isPresented: $confirmingDelete, titleVisibility: .visible) {
            Button(L.s("generic_action_delete"), role: .destructive) {
                viewModel.playlistDeleted()
                router.pop()
            }
        } message: {
            Text(L.s("playlist_delete_confirm_message"))
        }
    }

    var body: some View {
        list
        .hidesTabBar(forSelectionToolbar: showsSelectionToolbar)
        .songSelectionShortcuts(
            isSelecting: editMode.isEditing,
            canRemove: state.selection.isSelecting && state.selection.canRemove,
            onSelectAll: { selection.wrappedValue = Set(state.songs.map(\.entry.entryId)) },
            onRemove: { confirmingRemove = true },
            onDone: { editMode = .inactive }
        )
        .environment(\.editMode, $editMode)
        .onAppear {
            if LaunchArguments.current.sheet == .sharePlaylist && state.canShare { showingShare = true }
        }
        .onChange(of: editMode.isEditing) { _, editing in
            if !editing { viewModel.clearSongSelection() }
        }
        .sheet(item: $editedDetails) { opened in
            PlaylistDetailsSheet(heading: L.s("ios_edit_playlist_details"), title: opened.title, description: opened.description) { title, description in
                // not compared with the playlist's own: saving only a new description would undo a new title synced meanwhile
                if title != opened.title { viewModel.titleChanged(newTitle: title) }
                if description != opened.description { viewModel.descriptionChanged(newDescription: description) }
            }
        }
        // not `share`, as this screen's state may not have the account's Pro yet; the share sheet takes it once it comes
        .proNeededAlert($proNeeded, onGetPro: { router.push(.account) }, onUnlocked: { showingShare = true })
        // the sheet shows sharing errors while it's open; one it showed is gone when it's opened again
        .sheet(isPresented: $showingShare, onDismiss: { if state.shareError != nil { viewModel.dismissShareError() } }) {
            SharePlaylistSheet(state: state, viewModel: viewModel) {
                showingShare = false
                router.push(.account)
            }
        }
        // a sharing error with the sheet closed (closed before it arrived), as Android's share error dialog
        .alert(
            L.s("error"),
            isPresented: Binding(get: { !showingShare && state.shareError != nil }, set: { if !$0 { viewModel.dismissShareError() } }),
            presenting: state.shareError
        ) { _ in
            Button(L.s("generic_action_close")) { viewModel.dismissShareError() }
        } message: { (error: MessageKey) in
            Text(L.s(error.rawValue))
        }
        .sheet(isPresented: $choosingPlaylists, onDismiss: clearMenuSelection) {
            PlaylistChecklistSheet(
                checklist: state.selection.checklist,
                onCreate: { viewModel.createPlaylistForSelectedSongs(title: $0, description: $1) },
                onDone: { add, remove in
                    // Done without a change keeps the songs picked
                    if add.isEmpty && remove.isEmpty { return }
                    viewModel.changeSelectedSongsPlaylists(add: add, remove: remove)
                    editMode = .inactive
                }
            )
        }
        .sheet(isPresented: $choosingTags, onDismiss: clearMenuSelection) {
            TagsSheet(checklist: state.selection.tagChecklist) { change in
                viewModel.changeSelectedSongsTags(change: change)
                editMode = .inactive
            }
        }
        .playlistExportSheet(state, choosing: $choosingExport, hidden: $exportHidden, viewModel: viewModel)
        // while the share sheet is open, it shows the messages (sharing errors)
        .userMessage(showingShare ? nil : state.userMessage, onShown: viewModel.onUserMessageShown) { viewModel.onUserMessageAction(action: $0) }
    }

    /// The title and description, and whether the playlist is shared
    @ViewBuilder private var details: some View {
        // the keyboard leaves room for little else than the songs
        if filter == nil {
            Section {
                PlaylistTitle(title: state.title, isShown: $titleShown)
                if !state.description.isEmpty { Text(state.description).foregroundStyle(.secondary) }
                if let link = state.shareLink {
                    Label(L.s("playlist_shared_status"), systemImage: "link")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .help(link)
                } else if state.memberCount > 0 {
                    Button { showingShare = true } label: {
                        Label(L.plural("label_shared_with_count", state.memberCount), systemImage: "person.2.fill")
                            .font(.footnote)
                    }
                    .accessibilityHint(L.s("playlist_shared_with_people_status"))
                }
            }
            .selectionDisabled()
        }
    }

    /// Opens the share sheet. Sharing needs Pro, which this says instead to an account without it, unless the playlist is
    /// already shared, whose owner can still see and remove the people it's shared with.
    private func share() {
        if !state.isPlus && !state.isCheckingPro && state.shareLink == nil && state.memberCount == 0 {
            proNeeded = "message_playlist_share_pro_needed"
        } else {
            showingShare = true
        }
    }

    /// What the long-press menu of a song, one of the `songs` shown, has besides sharing it
    @ViewBuilder private func menuItems(_ song: PlaylistTab, in songs: [PlaylistTab]) -> some View {
        if !editMode.isEditing {
            let entryId = song.entry.entryId
            if !state.favoriteTabIds.contains(song.tab.tabId) {
                Button(L.s("action_add_to_favorites"), systemImage: "heart") {
                    viewModel.toggleSongSelected(entryId: entryId)
                    viewModel.addSelectedSongsToFavorites()
                }
            }
            Button(L.s("title_add_to_playlist_dialog"), systemImage: "text.badge.plus") {
                viewModel.toggleSongSelected(entryId: entryId)
                choosingPlaylists = true
            }
            Button(L.s("title_tags"), systemImage: "tag") {
                viewModel.toggleSongSelected(entryId: entryId)
                choosingTags = true
            }
            if state.canReorder, let index = songs.firstIndex(where: { $0.entry.entryId == entryId }) {
                if index > 0 {
                    Button(L.s("playlist_song_move_up"), systemImage: "arrow.up") {
                        viewModel.moveEntry(entryId: entryId, targetEntryId: songs[index - 1].entry.entryId, after: false)
                    }
                }
                if index < songs.count - 1 {
                    Button(L.s("playlist_song_move_down"), systemImage: "arrow.down") {
                        viewModel.moveEntry(entryId: entryId, targetEntryId: songs[index + 1].entry.entryId, after: true)
                    }
                }
            }
            Button(L.s("playlist_song_remove"), systemImage: "trash", role: .destructive) { viewModel.removeSong(entry: song.entry) }
        }
    }

    /// Unpicks a song picked from its menu, whose sheet was closed without a change
    private func clearMenuSelection() {
        if !editMode.isEditing { viewModel.clearSongSelection() }
    }

    /// Whether the bottom toolbar for the picked songs is shown
    private var showsSelectionToolbar: Bool { editMode.isEditing && state.selection.isSelecting }

    private var selection: Binding<Set<Int>> {
        Binding(
            get: { state.selection.selectedEntryIds },
            set: { newValue in
                for id in state.selection.selectedEntryIds.symmetricDifference(newValue) { viewModel.toggleSongSelected(entryId: id) }
            }
        )
    }
}

/// A playlist's title and description when the user started changing them
private struct PlaylistDetails: Identifiable {
    let id = UUID()
    let title: String
    let description: String
}

/// A playlist's title above its songs, on as many lines as it needs, where the bar has room for a word or two
private struct PlaylistTitle: View {
    let title: String
    /// Set to whether it's on screen
    @Binding var isShown: Bool

    var body: some View {
        Text(title)
            .font(.title2.bold())
            .accessibilityAddTraits(.isHeader)
            .onAppear { isShown = true }
            .onDisappear { isShown = false }
    }
}

private extension View {
    /// Names the screen, and shows the name in the middle of the bar unless it `isHidden`
    func barTitle(_ title: String, isHidden: Bool) -> some View {
        navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Text(title).font(.headline).lineLimit(1).opacity(isHidden ? 0 : 1).accessibilityHidden(isHidden)
                }
            }
    }
}

/// Finds and filters a playlist's songs, and says when its screen is in front
private struct PlaylistFilter: ViewModifier {
    let viewModel: any PlaylistSongsViewModeling
    /// What's typed in the field
    @Binding var findText: String
    /// Whether the field is open
    @Binding var finding: Bool
    /// Whether songs are being picked, which Esc then ends first
    var isEditing = false
    /// Gets the filters that aren't there yet, or nil if they all are
    var onMoreFilters: (() -> Void)?
    @Environment(\.scenePhase) private var scenePhase

    func body(content: Content) -> some View {
        content
            .songSearch(
                L.s("playlist_find_hint"), filter: viewModel.songList.filter, text: $findText, isPresented: $finding, isEditing: isEditing,
                actions: SongSearchActions(
                    onOpen: { viewModel.openFilter() }, onClose: { viewModel.closeFilter() }, onText: { viewModel.setFilterText(text: $0) },
                    onToggle: viewModel.toggleFilter, onTextButtonUsed: viewModel.onFilterTextButtonUsed, onMoreFilters: onMoreFilters
                )
            )
            .onAppear(perform: viewModel.onShown)
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { viewModel.onShown() }
            }
    }
}

/// Share a playlist with a link anyone can open, or with people the user invites (a 7-day invite link), and see
/// who it's shared with, with a button to remove each (`SharePlaylistDialog.kt`). A playlist can be shared one
/// way at a time.
private struct SharePlaylistSheet: View {
    let state: PlaylistUiState
    let viewModel: any PlaylistViewModeling
    let onGetPro: () -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let link = state.shareLink
        NavigationStack {
            Form {
                Section {
                    Text(L.s("playlist_share_dialog_message"))
                    if let error = state.shareError {
                        Label(L.s(error.rawValue), systemImage: "exclamationmark.triangle").foregroundStyle(.red)
                    }
                    if let link, let url = URL(string: link) {
                        ShareLinkField(link: link)
                        ShareLink(item: url) {
                            Label(L.s("playlist_action_send_link"), systemImage: "square.and.arrow.up")
                        }
                        .disabled(state.isUpdatingShare)
                        Button(L.s("playlist_action_stop_sharing"), role: .destructive) { viewModel.stopSharing() }
                            .disabled(state.isUpdatingShare)
                    } else if state.isPlus {
                        HStack {
                            // the rules don't allow a playlist shared with people to also have a link
                            Button {
                                viewModel.share { link in Task { @MainActor in presentShareSheet(for: link) } }
                            } label: {
                                HStack(spacing: 8) {
                                    if state.isUpdatingShare { ProgressView() }
                                    Label(L.s("playlist_action_share_link"), systemImage: "link")
                                }
                            }
                            .disabled(state.isUpdatingShare || state.memberCount > 0)
                            Spacer()
                            // sharing with a link is a Pro feature, which the user has
                            ProBadge(isPlus: true)
                        }
                    }
                } header: {
                    Text(L.s("playlist_share_option_link"))
                }

                Section {
                    Text(L.s("playlist_share_option_people_description"))
                    InviteSection(
                        isPro: state.isPlus,
                        isCheckingPro: state.isCheckingPro,
                        inviteLink: state.inviteLink,
                        isCreatingInvite: state.isCreatingInvite,
                        enabled: link == nil,
                        onCreateInvite: { viewModel.invite { link in Task { @MainActor in presentShareSheet(for: link) } } },
                        onGetPro: onGetPro
                    )
                } header: {
                    Text(L.s("playlist_share_option_people"))
                }

                if state.memberCount > 0 || !(state.people ?? []).isEmpty {
                    PeopleWithAccessSection(people: state.people, removing: state.removingMembers, error: state.peopleError, onRetry: { viewModel.loadPeople() }) { viewModel.askToRemoveMember(uid: $0) }
                }
            }
            .navigationTitle(L.s("playlist_action_share"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        .onChange(of: state.memberCount, initial: true) { _, count in
            if count > 0 { viewModel.loadPeople() }
        }
        .removePersonSheet(
            state.confirmingRemoval, isTab: false,
            onConfirm: { viewModel.onRemoveMemberConfirmed(links: $0) { link in Task { @MainActor in presentShareSheet(for: link) } } },
            onDismiss: { viewModel.onRemoveMemberDismissed() }
        )
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown)
    }
}

/// A playlist someone shared (`SharedPlaylistScreen.kt`): with a link, read-only with Save a copy, or with the
/// user, who joined it with an invite (`join`, when opened from the invite link), with the owner's private tabs
/// they can't open yet locked
struct SharedPlaylistScreen: View {
    let viewModel: any SharedPlaylistViewModeling
    /// Joining a playlist opened from an invite link, or nil if it wasn't opened from one
    var join: (any JoinViewModeling)? = nil
    @Environment(Router.self) private var router
    /// The join sheet, open at first when the playlist was opened from an invite link
    @State private var showingJoin = true
    /// What's typed in the field that finds songs
    @State private var findText = ""
    /// Whether that field is open
    @State private var finding = false
    /// Whether the title above the songs is on screen, so the bar leaves it out
    @State private var titleShown = false

    private var state: SharedPlaylistUiState { viewModel.state }
    /// What the songs are filtered by, or nil if they aren't
    private var filter: SongFilterUiState? { state.list.filter }

    var body: some View {
        Group {
            switch state.status {
            case .loading:
                ProgressView()
            case .notFound:
                if join != nil {
                    // a private playlist opened from an invite can't be read until the user joins it
                    ContentUnavailableView {
                        Label(L.s("shared_playlist_title"), systemImage: "lock")
                    } description: {
                        Text(L.s("shared_playlist_join_to_open"))
                    } actions: {
                        Button(L.s("action_join_shared")) { showingJoin = true }
                            .buttonStyle(.tintProminent)
                    }
                } else {
                    ContentUnavailableView(
                        L.s("shared_playlist_title"),
                        systemImage: "link.badge.plus",
                        description: Text(L.s("shared_playlist_not_found"))
                    )
                }
            case .error:
                ContentUnavailableView {
                    Label(L.s("shared_playlist_title"), systemImage: "wifi.exclamationmark")
                } description: {
                    Text(L.s("shared_playlist_load_failed"))
                } actions: {
                    Button(L.s("generic_action_try_again")) { viewModel.retry() }
                }
            case .loaded(let playlist, let lockedTabIds, let isJoiningTabs):
                List {
                    if filter == nil { about(playlist, isJoiningTabs: isJoiningTabs) }
                    songs(playlist, lockedTabIds: lockedTabIds)
                }
                .modifier(PlaylistFilter(
                    viewModel: viewModel, findText: $findText, finding: $finding,
                    onMoreFilters: state.hasMoreFilters ? { viewModel.downloadDetails() } : nil
                ))
            }
        }
        .barTitle(title, isHidden: titleShown && filter == nil)
        .toolbar {
            if case .loaded(let playlist, _, _) = state.status, !playlist.entries.isEmpty {
                ToolbarItemGroup(placement: .topBarTrailing) {
                    SortMenu(options: state.list.sortOptions, selected: state.list.sortBy, label: \.label) { viewModel.sort(sortBy: $0) }
                }
            }
            // saving a copy of a playlist shared with the user (and its private tabs) isn't offered yet
            if case .loaded(let playlist, _, _) = state.status, !playlist.isMember {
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
        .joinWithInvite(join, isPresented: $showingJoin) { viewModel.retry() }
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown)
    }

    /// The playlist's title, or what it is until that's loaded
    private var title: String {
        guard case .loaded(let playlist, _, _) = state.status, !playlist.title.trimmingCharacters(in: .whitespaces).isEmpty else { return L.s("shared_playlist_title") }
        return playlist.title
    }

    /// What the playlist says about itself, which makes room for its songs while they're filtered
    private func about(_ playlist: SharedPlaylist.Snapshot, isJoiningTabs: Bool) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 6) {
                PlaylistTitle(title: title, isShown: $titleShown)
                if !playlist.description.isEmpty { Text(playlist.description).foregroundStyle(.secondary) }
                // only Pro subscribers can share playlists; an edition without Pro doesn't mention it
                if state.showSharedByPro {
                    Text(L.s("shared_playlist_shared_by_pro")).font(.subheadline)
                }
                Text(L.s(playlist.isMember ? "shared_playlist_member_description" : "shared_playlist_read_only"))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                if isJoiningTabs {
                    // the owner's private tabs in it are being joined
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
        }
    }

    /// The songs, under how they're filtered and whether they're being downloaded for that
    private func songs(_ playlist: SharedPlaylist.Snapshot, lockedTabIds: Set<String>) -> some View {
        Section {
            if let filter, filter.isFiltering {
                SongFilterSummary(
                    filter: filter,
                    countText: L.s("ios_favorites_filter_count", String(filter.shownCount), String(filter.totalCount)),
                    onToggle: viewModel.toggleFilter
                ) {
                    findText = ""
                    viewModel.clearFilter()
                }
            }
            if state.songDetails == .downloading {
                ProgressView().frame(maxWidth: .infinity)
            } else if state.songDetails == .failed {
                VStack(alignment: .leading, spacing: 6) {
                    Text(L.s("shared_playlist_details_failed"))
                    Button(L.s("generic_action_try_again")) { viewModel.downloadDetails() }.buttonStyle(.borderless)
                }
            }
            if playlist.entries.isEmpty {
                Text(L.s("shared_playlist_empty")).foregroundStyle(.secondary)
            } else if filter != nil && state.list.songs.isEmpty && state.songDetails != .downloading {
                Text(L.s("playlist_filter_no_results")).foregroundStyle(.secondary)
            }
            // by entry, as a tab can be in the playlist twice
            ForEach(state.list.songs) { song in
                if lockedTabIds.contains(song.tab.tabId) {
                    LockedEntryRow(tab: song.tab)
                } else {
                    NavigationLink(value: Route.tab(tabId: song.tab.tabId)) {
                        EntryRow(
                            tab: song.tab,
                            detail: state.list.lastPlayed.map { L.lastPlayed($0[song.tab.tabId], addedAt: song.entry.dateAdded) }
                                ?? state.list.timesPlayed.map { L.timesPlayed($0[song.tab.tabId] ?? 0) }
                        )
                    }
                    .highlightedWhenOpen(.tab(tabId: song.tab.tabId))
                }
            }
        }
    }
}

/// A song in a shared playlist
private struct EntryRow: View {
    let tab: SharedStubs.Tab
    /// What it says about its plays while the songs are sorted by them, or nil
    let detail: String?

    var body: some View {
        VStack(alignment: .leading) {
            Text(tab.songName.isEmpty ? L.s("shared_playlist_unnamed_tab") : tab.songName).font(.headline)
            if !tab.artistName.isEmpty { Text(tab.artistName).font(.subheadline).foregroundStyle(.secondary) }
            if let detail { Text(detail).font(.caption).foregroundStyle(.secondary) }
        }
    }
}

/// A private tab in a playlist shared with the user that its owner hasn't shared with them, so it can't open
private struct LockedEntryRow: View {
    let tab: SharedStubs.Tab

    var body: some View {
        HStack {
            VStack(alignment: .leading) {
                Text(tab.songName.isEmpty ? L.s("shared_playlist_unnamed_tab") : tab.songName).font(.headline)
                if !tab.artistName.isEmpty { Text(tab.artistName).font(.subheadline) }
                Text(L.s("shared_playlist_locked_tab")).font(.caption)
            }
            Spacer()
            Image(systemName: "lock.fill")
        }
        .foregroundStyle(.secondary)
        .accessibilityElement(children: .combine)
    }
}

#if DEBUG
#Preview("Playlist") {
    NavigationStack { PlaylistScreen(viewModel: SampleViewModelFactory.shared.playlist(playlistId: 2)) }.environment(Router())
}

#Preview("Shared playlist") {
    NavigationStack { SharedPlaylistScreen(viewModel: SampleViewModelFactory.shared.sharedPlaylist(shareId: SampleData.folkNightId)) }.environment(Router())
}

#Preview("Playlist shared with the user") {
    NavigationStack { SharedPlaylistScreen(viewModel: SampleViewModelFactory.shared.sharedPlaylist(shareId: SampleData.bandSetlistId)) }.environment(Router())
}
#endif
