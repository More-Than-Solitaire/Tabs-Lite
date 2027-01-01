import SharedStubs
import SwiftUI
import UniformTypeIdentifiers

/// Which home song list a `SongListScreen` shows
enum HomeList { case favorites, popular }

/// Favorites or Popular (two of the Android home screen's pages). Edit mode picks songs to add to a playlist or
/// Favorites, or remove from Favorites, as a long press does on Android.
struct SongListScreen: View {
    let list: HomeList
    let viewModel: any HomeViewModeling
    @Environment(Router.self) private var router
    @Environment(\.scenePhase) private var scenePhase
    @State private var editMode: EditMode = .inactive
    @State private var choosingPlaylists = false
    @State private var choosingTags = false
    @State private var confirmingRemove = false
    /// What the + menu was asked to import, until the picker opens
    @State private var importRequest: TabImport?
    /// What's typed in the field that finds favorites
    @State private var findText = ""
    /// Whether that field is open
    @State private var finding = false
    /// The playlist entries whose rows are on screen
    @State private var visibleIds: Set<Int> = []

    private var state: HomeUiState { viewModel.state }
    /// What Favorites is filtered by, or nil if it isn't
    private var filter: SongFilterUiState? { list == .favorites ? state.favorites.filter : nil }
    private var songList: SongListUiState { list == .favorites ? state.favorites : state.popular }
    private var tab: AppTab { list == .favorites ? .favorites : .popular }

    var body: some View {
        List(selection: selection) {
            if state.storageFull {
                StorageFullBanner(onTryAgain: viewModel.onStorageFullTryAgain)
            }
            if state.importProgress > 0 {
                ProgressView(value: state.importProgress)
                    .accessibilityLabel(L.s("app_action_import_playlists"))
            }
            if let filter, filter.isFiltering {
                SongFilterSummary(
                    filter: filter,
                    countText: L.s("ios_favorites_filter_count", String(filter.shownCount), String(filter.totalCount)),
                    onToggle: viewModel.toggleFavoritesFilter
                ) {
                    findText = ""
                    viewModel.clearFavoritesFilter()
                }
                .selectionDisabled()
            }
            ForEach(songList.songs) { song in
                NavigationLink(value: route(song)) {
                    SongRow(
                        tab: song.tab, hasNewResponse: state.newResponseTabIds.contains(song.tab.tabId), tags: state.tagsOfTabs[song.tab.tabId] ?? [],
                        detail: songList.lastPlayed.map { L.lastPlayed($0[song.tab.tabId], addedAt: song.entry.dateAdded) }
                            ?? songList.timesPlayed.map { L.timesPlayed($0[song.tab.tabId] ?? 0) }
                    )
                        .tabMenu(song.tab) { menuItems(song) }
                }
                .tag(song.entry.entryId)
                .highlightedWhenOpen(route(song))
                .onAppear {
                    visibleIds.insert(song.entry.entryId)
                    loadMoreIfNearEnd()
                }
                .onDisappear { visibleIds.remove(song.entry.entryId) }
                .swipeActions {
                    if list == .favorites {
                        Button(L.s("action_remove_from_favorites"), systemImage: "heart.slash", role: .destructive) {
                            viewModel.removeFavorite(entry: song.entry)
                        }
                    }
                }
            }
            if let more = filter?.moreInPlaylist {
                MoreInPlaylistRow(more: more) { router.push(.playlist(playlistId: more.playlistId)) }.selectionDisabled()
            }
            if let more = songList.more {
                MoreSongsRow(more: more, onLoadMore: viewModel.loadMorePopular).selectionDisabled()
            }
        }
        .listStyle(.plain)
        // the last songs can already be on screen when more can be fetched, so their onAppear doesn't run again
        .onChange(of: songList.more) { loadMoreIfNearEnd() }
        .refreshable(list == .popular ? { await viewModel.refreshPopular() } : nil)
        .readableWidth(listMaxWidth)
        .overlay {
            if songList.songs.isEmpty, let filter, filter.isFiltering {
                ContentUnavailableView(L.s("favorites_filter_no_results"), systemImage: "magnifyingglass")
            } else if songList.songs.isEmpty && songList.more == nil && !songList.isLoading {
                ContentUnavailableView(
                    list == .favorites ? L.s("title_favorites_playlist") : L.s("title_popular_playlist"),
                    systemImage: list == .favorites ? "heart" : "flame",
                    description: Text(list == .favorites ? L.s("empty_favorites") : L.s("empty_popular"))
                )
            }
        }
        .modifier(FavoritesSearch(isOn: list == .favorites, viewModel: viewModel, text: $findText, isPresented: $finding, isEditing: editMode.isEditing))
        .onAppear { if list == .favorites && LaunchArguments.current.filtersFavorites { finding = true } }
        .onAppear(perform: viewModel.onShown)
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { viewModel.onShown() }
        }
        .navigationTitle(list == .favorites ? L.s("title_favorites_playlist") : L.s("title_popular_playlist"))
        .toolbar {
            ToolbarItem(placement: .topBarLeading) { SettingsButton() }
            ToolbarItemGroup(placement: .topBarTrailing) {
                if editMode.isEditing {
                    Button(L.s("generic_action_done")) { editMode = .inactive }.bold()
                } else {
                    CreateTabMenu(draftCount: state.draftCount, onImport: { importRequest = $0 })
                    Menu {
                        Button(L.s("ios_select"), systemImage: "checkmark.circle") { editMode = .active }
                            .disabled(songList.songs.isEmpty)
                        if list == .favorites {
                            Button(L.s("action_filter"), systemImage: "line.3.horizontal.decrease") { finding = true }
                                .disabled(filter == nil && songList.songs.isEmpty)
                        }
                        SortMenu(options: songList.sortOptions, selected: songList.sortBy, label: \.label) { sort in
                            list == .favorites ? viewModel.sortFavorites(sortBy: sort) : viewModel.sortPopular(sortBy: sort)
                        }
                    } label: {
                        Label(L.s("generic_action_more"), systemImage: "ellipsis.circle")
                    }
                }
            }
            if showsSelectionToolbar {
                ToolbarItemGroup(placement: .bottomBar) {
                    // iOS 26 cuts it short even where there's room, without a fixed size
                    Text(L.s("ios_songs_selected", selectedHere.count)).font(.footnote).fixedSize()
                    Spacer()
                    SongSelectionButtons(
                        selection: state.selection,
                        removeLabel: L.s("action_remove_from_favorites"),
                        onAddToFavorites: {
                            viewModel.addSelectedSongsToFavorites()
                            editMode = .inactive
                        },
                        onPlaylists: { choosingPlaylists = true },
                        onTags: { choosingTags = true },
                        onRemove: { confirmingRemove = true }
                    )
                }
            }
        }
        .hidesTabBar(forSelectionToolbar: showsSelectionToolbar)
        .songSelectionShortcuts(
            isSelecting: editMode.isEditing,
            canRemove: !selectedHere.isEmpty && state.selection.canRemove,
            onSelectAll: { selection.wrappedValue = Set(songList.songs.map(\.entry.entryId)) },
            onRemove: { confirmingRemove = true },
            onDone: { editMode = .inactive }
        )
        .environment(\.editMode, $editMode)
        // Favorites and Popular share the ViewModel's selection, so a page's picks end with its edit mode, which
        // ends when the user leaves the page
        .onChange(of: editMode.isEditing) { _, editing in
            if !editing { viewModel.clearSongSelection() }
        }
        .onChange(of: router.selectedTab) { _, selected in
            if selected != tab && editMode.isEditing { editMode = .inactive }
        }
        .onAppear {
            // a selection made elsewhere (the other page, left without ending its edit mode) isn't this page's
            if !editMode.isEditing && state.selection.isSelecting { viewModel.clearSongSelection() }
        }
        .confirmationDialog(L.s("favorites_remove_confirm_title"), isPresented: $confirmingRemove, titleVisibility: .visible) {
            Button(L.s("generic_action_delete"), role: .destructive) {
                viewModel.removeSelectedSongs()
                editMode = .inactive
            }
        } message: {
            Text(L.plural("song_selection_remove_confirm_message", selectedHere.count))
        }
        .sheet(isPresented: $choosingPlaylists, onDismiss: {
            // a song picked from its menu, whose sheet was closed without adding it
            if !editMode.isEditing { viewModel.clearSongSelection() }
        }) {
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
        .sheet(isPresented: $choosingTags, onDismiss: {
            // a song picked from its menu, whose sheet was closed without a change
            if !editMode.isEditing { viewModel.clearSongSelection() }
        }) {
            TagsSheet(checklist: state.selection.tagChecklist) { change in
                viewModel.changeSelectedSongsTags(change: change)
                editMode = .inactive
            }
        }
        .modifier(TabImporter(viewModel: viewModel, request: $importRequest, isShown: router.selectedTab == tab && !router.showingSettings))
        .userMessage(router.selectedTab == tab && !router.showingSettings ? state.userMessage : nil, onShown: viewModel.onUserMessageShown) {
            viewModel.onUserMessageAction(action: $0)
        }
    }

    /// Popular's songs after the first page aren't in the stored playlist (their entry IDs are negative), so those open by tab
    private func route(_ song: PlaylistTab) -> Route {
        song.entry.entryId < 0 ? .tab(tabId: song.tab.tabId) : .playlistEntry(entryId: song.entry.entryId)
    }

    private func loadMoreIfNearEnd() {
        if list == .popular { viewModel.loadMorePopular(ifNearEndOf: visibleIds) }
    }

    /// What a song's long-press menu has besides sharing it
    @ViewBuilder private func menuItems(_ song: PlaylistTab) -> some View {
        if !editMode.isEditing {
            if !state.favoriteTabIds.contains(song.tab.tabId) {
                Button(L.s("action_add_to_favorites"), systemImage: "heart") {
                    viewModel.toggleSongSelected(entryId: song.entry.entryId)
                    viewModel.addSelectedSongsToFavorites()
                }
            }
            Button(L.s("title_add_to_playlist_dialog"), systemImage: "text.badge.plus") {
                viewModel.toggleSongSelected(entryId: song.entry.entryId)
                choosingPlaylists = true
            }
            Button(L.s("title_tags"), systemImage: "tag") {
                viewModel.toggleSongSelected(entryId: song.entry.entryId)
                choosingTags = true
            }
        }
        if list == .favorites {
            Button(L.s("action_remove_from_favorites"), systemImage: "heart.slash", role: .destructive) {
                viewModel.removeFavorite(entry: song.entry)
            }
        }
    }

    /// The ViewModel's picked entries that are in this list
    private var selectedHere: Set<Int> {
        state.selection.selectedEntryIds.intersection(songList.songs.map(\.entry.entryId))
    }

    /// Whether the bottom toolbar for the picked songs is shown
    private var showsSelectionToolbar: Bool { editMode.isEditing && !selectedHere.isEmpty }

    /// The list's selection, mirrored to and from the ViewModel's picked entries
    private var selection: Binding<Set<Int>> {
        Binding(
            get: { selectedHere },
            set: { newValue in
                let current = selectedHere
                for id in current.symmetricDifference(newValue) { viewModel.toggleSongSelected(entryId: id) }
            }
        )
    }
}

private extension View {
    /// Pulling the list down runs `action`, unless it's nil
    @ViewBuilder
    func refreshable(_ action: (@Sendable () async -> Void)?) -> some View {
        if let action { refreshable(action: action) } else { self }
    }
}

/// The end of Popular while there are more songs: that they're loading or couldn't be, or a button to load them
struct MoreSongsRow: View {
    let more: MoreSongsUiState
    let onLoadMore: () -> Void

    var body: some View {
        if let error = L.error(more.loadingState) {
            VStack(alignment: .leading, spacing: 4) {
                Label(error, systemImage: "wifi.exclamationmark")
                Button(L.s("generic_action_try_again"), action: onLoadMore)
            }
        } else if more.loadingState == .loading {
            ProgressView().frame(maxWidth: .infinity)
        } else if !more.loadsAtEnd {
            Button(L.s("action_load_more"), action: onLoadMore).frame(maxWidth: .infinity)
        }
    }
}

/// `songSearch` for Favorites, which Popular goes without
private struct FavoritesSearch: ViewModifier {
    let isOn: Bool
    let viewModel: any HomeViewModeling
    @Binding var text: String
    @Binding var isPresented: Bool
    let isEditing: Bool

    func body(content: Content) -> some View {
        if isOn {
            content.songSearch(
                L.s("favorites_find_hint"), filter: viewModel.state.favorites.filter, text: $text, isPresented: $isPresented, isEditing: isEditing,
                actions: SongSearchActions(
                    onOpen: { viewModel.openFavoritesFilter() }, onClose: { viewModel.closeFavoritesFilter() },
                    onText: { viewModel.setFavoritesFilterText(text: $0) }, onToggle: viewModel.toggleFavoritesFilter,
                    onTextButtonUsed: viewModel.onFavoritesTextButtonUsed
                )
            )
        } else {
            content
        }
    }
}

/// What the + menu can import
enum TabImport {
    case tab, folder

    /// The files the picker offers
    var contentTypes: [UTType] {
        switch self {
        case .tab: [.plainText, .text, .data]
        case .folder: [.folder]
        }
    }
}

/// The home screens' + menu: creating a tab, importing one or a folder of them, and the tabs that aren't finished
struct CreateTabMenu: View {
    /// How many drafts there are; with none, the menu doesn't list them
    let draftCount: Int
    let onImport: (TabImport) -> Void
    @Environment(Router.self) private var router

    var body: some View {
        Menu {
            Button(L.s("menu_action_create_tab"), systemImage: "square.and.pencil") { router.push(.createTab(importUri: nil)) }
            Button(L.s("menu_action_import_tab"), systemImage: "square.and.arrow.down") { onImport(.tab) }
            Button(L.s("menu_action_import_folder"), systemImage: "folder.badge.plus") { onImport(.folder) }
            if draftCount > 0 {
                Divider()
                Button(L.s("menu_action_drafts", draftCount), systemImage: DraftSummary.systemImage) { router.push(.drafts) }
            }
        } label: {
            Label(L.s("menu_action_create_tab"), systemImage: "plus")
        }
    }
}

/// Picks what the + menu was asked to import, and shows how importing a folder goes
private struct TabImporter: ViewModifier {
    let viewModel: any HomeViewModeling
    /// What to import, set back to nil once it's been seen to
    @Binding var request: TabImport?
    /// Whether the screen is in front: the other tabs' stay alive, and can't show a sheet
    let isShown: Bool
    @Environment(Router.self) private var router
    @State private var picking = false
    /// Kept apart from `picking`, which the picker clears when it closes, possibly before it reports the file
    @State private var kind = TabImport.tab
    @State private var askingToSignIn = false
    /// Whether the folder's import is this screen's to show, as Favorites and Popular both could
    @State private var showsImport = false
    /// Whether the user hid the progress of a folder's import, which carries on
    @State private var importHidden = false

    private var state: HomeUiState { viewModel.state }

    func body(content: Content) -> some View {
        content
            .onChange(of: request) { _, requested in
                guard let requested else { return }
                request = nil
                switch requested {
                case .tab: pick(.tab)
                case .folder: importFolder()
                }
            }
            .fileImporter(isPresented: $picking, allowedContentTypes: kind.contentTypes) { result in
                guard case .success(let url) = result else { return }
                switch kind {
                case .tab: router.push(.createTab(importUri: url))
                case .folder:
                    showsImport = true
                    viewModel.scanFolder(folder: url)
                }
            }
            .signInPrompt(Binding(get: { askingToSignIn ? "message_import_folder_sign_in" : nil }, set: { askingToSignIn = $0 != nil }), onSignedIn: importFolder)
            .folderImportSheet(
                isShown && showsImport ? state.folderImport : FolderImportState(),
                // leaving the screen looks like the end of the import, which would show its progress again
                hidden: Binding(get: { importHidden }, set: { if isShown { importHidden = $0 } }),
                viewModel: viewModel
            ) { router.push(.playlist(playlistId: $0)) }
    }

    private func pick(_ kind: TabImport) {
        self.kind = kind
        picking = true
    }

    /// Picks a folder to import, or asks to sign in first, or shows how the import there already is stands
    private func importFolder() {
        if !state.isSignedIn {
            askingToSignIn = true
        } else if state.folderImport.stage != .idle {
            showsImport = true
            importHidden = false
        } else {
            pick(.folder)
        }
    }
}

/// Shown when the app started with storage full, so nothing is saved (`StorageFullBanner.kt`)
struct StorageFullBanner: View {
    let onTryAgain: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(L.s("message_storage_full_changes_not_saved"), systemImage: "externaldrive.badge.exclamationmark")
                .foregroundStyle(.red)
            Button(L.s("generic_action_try_again"), action: onTryAgain)
                .buttonStyle(.bordered)
        }
        .padding(.vertical, 4)
    }
}

/// The user's playlists (the Android home screen's third page)
struct PlaylistsScreen: View {
    let viewModel: any HomeViewModeling
    @Environment(Router.self) private var router
    @State private var creating = false
    /// The playlist the user is asked about deleting, or nil
    @State private var deleting: Playlist?
    /// The saved search the user is asked about deleting, or nil
    @State private var deletingSearch: SavedSearchDetails?
    /// Whether the field that finds playlists is open
    @State private var filtering = false
    /// What's typed in that field
    @State private var findText = ""

    private var state: HomeUiState { viewModel.state }
    /// Whether the saved data hasn't been read yet, which Favorites says for all of it
    private var isLoading: Bool { state.favorites.isLoading }

    var body: some View {
        List {
            ForEach(state.playlistItems) { item in
                switch item {
                case .ofPlaylist(let playlist): row(playlist)
                case .ofSearch(let details): row(details)
                }
            }
            // under the saved searches, which everyone starts with one of
            if state.playlistCount == 0 && !state.playlistItems.isEmpty && !isLoading && !filtering {
                Text(L.s("playlists_empty_description"))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .listRowSeparator(.hidden)
            }
        }
        .listStyle(.plain)
        .confirmationDialog(
            L.s("playlist_delete_confirm_title"),
            isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }),
            titleVisibility: .visible,
            presenting: deleting
        ) { playlist in
            Button(L.s("generic_action_delete"), role: .destructive) { viewModel.deletePlaylist(playlistId: playlist.playlistId) }
        } message: { _ in
            Text(L.s("playlist_delete_confirm_message"))
        }
        .readableWidth(listMaxWidth)
        .overlay {
            if state.playlistItems.isEmpty && state.playlistCount + state.savedSearchCount > 0 {
                ContentUnavailableView(L.s("playlist_search_no_results"), systemImage: "magnifyingglass")
            } else if state.playlistItems.isEmpty && !isLoading {
                ContentUnavailableView(L.s("title_playlists_page"), systemImage: "music.note.list", description: Text(L.s("playlists_empty_description")))
            }
        }
        .searchable(text: $findText, isPresented: $filtering, placement: .navigationBarDrawer(displayMode: .automatic), prompt: L.s("playlist_search_label"))
        .autocorrectionDisabled()
        .onChange(of: filtering) { _, open in if !open { findText = "" } }
        .onEscape(when: filtering) { filtering = false }
        .onChange(of: findText) { _, text in viewModel.searchPlaylists(query: text) }
        .onAppear {
            // the ViewModel outlives this view (an iPad window made narrower rebuilds it), and would go on filtering with no field
            if !filtering && !state.playlistQuery.isEmpty {
                findText = state.playlistQuery
                filtering = true
            }
        }
        .navigationTitle(L.s("title_playlists_page"))
        .toolbar {
            ToolbarItem(placement: .topBarLeading) { SettingsButton() }
            ToolbarItemGroup(placement: .topBarTrailing) {
                SortMenu(options: PlaylistsSortBy.allCases, selected: state.playlistsSortBy, label: \.label) { viewModel.sortPlaylists(sortBy: $0) }
                Button { creating = true } label: {
                    Label(L.s("app_action_description_create_playlist"), systemImage: "plus")
                }
            }
        }
        .sheet(isPresented: $creating) {
            PlaylistDetailsSheet(heading: L.s("title_create_playlist_dialog")) { viewModel.createPlaylist(title: $0, description: $1) }
        }
        .confirmationDialog(
            L.s("saved_search_delete_confirm_title"),
            isPresented: Binding(get: { deletingSearch != nil }, set: { if !$0 { deletingSearch = nil } }),
            titleVisibility: .visible,
            presenting: deletingSearch
        ) { details in
            Button(L.s("generic_action_delete"), role: .destructive) { viewModel.deleteSavedSearch(id: details.id) }
        } message: { _ in
            Text(L.s("saved_search_delete_confirm_message"))
        }
        .userMessage(router.selectedTab == .playlists && !router.showingSettings ? state.userMessage : nil, onShown: viewModel.onUserMessageShown) {
            viewModel.onUserMessageAction(action: $0)
        }
    }

    private func row(_ details: SavedSearchDetails) -> some View {
        NavigationLink(value: Route.savedSearch(id: details.id)) { SavedSearchRow(details: details) }
            // not `role: .destructive`, as for a playlist
            .swipeActions {
                Button(L.s("generic_action_delete"), systemImage: "trash") { deletingSearch = details }.tint(.red)
            }
            .contextMenu {
                Button(L.s("generic_action_delete"), systemImage: "trash", role: .destructive) { deletingSearch = details }
            }
    }

    private func row(_ playlist: Playlist) -> some View {
        NavigationLink(value: Route.playlist(playlistId: playlist.playlistId)) {
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(playlist.title).font(.headline)
                    if state.sharedPlaylistSyncIds.contains(playlist.syncId) {
                        Image(systemName: "link")
                            .foregroundStyle(.secondary)
                            .accessibilityLabel(L.s("playlist_shared_status"))
                    }
                    if state.playlistsSharedWithPeople.contains(playlist.syncId) {
                        Image(systemName: "person.2.fill")
                            .foregroundStyle(.tint)
                            .accessibilityLabel(L.s("playlist_shared_with_people_status"))
                    }
                }
                if !playlist.description.isEmpty {
                    Text(playlist.description).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                }
            }
            .accessibilityElement(children: .combine)
        }
        // not `role: .destructive`, which would take the row away before the user has confirmed
        .swipeActions {
            Button(L.s("generic_action_delete"), systemImage: "trash") { deleting = playlist }.tint(.red)
        }
        .contextMenu {
            Button(L.s("generic_action_delete"), systemImage: "trash", role: .destructive) { deleting = playlist }
        }
    }
}

/// The settings and app menu (Android's `MainMenuDialog`): the font, backups, the account,
/// advanced settings and feedback, in a sheet. What makes tabs is in the home screens' + menu instead.
struct SettingsScreen: View {
    let viewModel: any HomeViewModeling
    @Environment(Router.self) private var router
    @Environment(\.dismiss) private var dismiss
    @State private var exporting = false
    /// Asking whether to include the settings in the backup, before choosing where to save it
    @State private var askingToIncludeSettings = false
    @State private var includeSettings = true
    @State private var importing = false
    @State private var sendingFeedback = false

    private var state: HomeUiState { viewModel.state }

    /// Opens the tab of the only new answer from moderators, or the list of them
    private var newResponsesRow: some View {
        let only = state.newResponses.count == 1 ? state.newResponses.first : nil
        return Button {
            if let only { router.push(.tab(tabId: only.tabId)) } else { router.push(.reviewResponses) }
        } label: {
            if let only {
                ActionRowLabel(only.outcome.title, detail: "\(only.songName) · \(only.artistName)", systemImage: NewReviewResponseIcon.systemImage)
            } else {
                ActionRowLabel(L.plural("menu_new_review_responses", state.newResponses.count), detail: L.s("menu_description_review_responses"), systemImage: NewReviewResponseIcon.systemImage)
            }
        }
    }

    var body: some View {
        Form {
            if !state.newResponses.isEmpty {
                // above everything else, and highlighted, as in Android's menu
                Section { newResponsesRow }
                    .listRowBackground(Color.accentColor.opacity(0.15))
            }
            Section {
                NavigationLink(value: Route.account) {
                    HStack {
                        Label(L.s(state.proAvailable ? "ios_account_and_pro_title" : "ios_account_title"), systemImage: "person.crop.circle")
                        Spacer()
                        if state.isPlus { ProBadge(isPlus: true) }
                    }
                }
            }

            Section {
                Picker(L.s("font_style_selection_title"), selection: Binding(get: { state.fontStyle }, set: { viewModel.setTextStyle(style: $0) })) {
                    ForEach(FontStyle.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                NavigationLink(value: Route.advancedSettings) {
                    Label(L.s("advanced_settings_title"), systemImage: "slider.horizontal.3")
                }
            }

            Section(L.s("menu_section_backup")) {
                Button { askingToIncludeSettings = true } label: {
                    ActionRowLabel(L.s("app_action_export_playlists"), detail: L.s("menu_description_export_playlists"), systemImage: "square.and.arrow.up")
                }
                Button { importing = true } label: {
                    ActionRowLabel(L.s("app_action_import_playlists"), detail: L.s("menu_description_import_playlists"), systemImage: "square.and.arrow.down.on.square")
                }
                if state.importProgress > 0 { ProgressView(value: state.importProgress) }
            }

            Section {
                Button {
                    sendingFeedback = true
                } label: {
                    ActionRowLabel(L.s("menu_action_send_feedback"), systemImage: "envelope")
                }
                Link(destination: URL(string: "https://tabslite.com/privacy")!) {
                    ActionRowLabel(L.s("feedback_privacy_policy"), systemImage: "hand.raised")
                }
                Link(destination: URL(string: "https://tabslite.com/dmca")!) {
                    ActionRowLabel(L.s("advanced_settings_copyright"), systemImage: "c.circle")
                }
            } footer: {
                Text(L.s("ios_settings_version", Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""))
            }
        }
        .readableWidth()
        .navigationTitle(L.s("menu_section_settings"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
        }
        .alert(L.s("app_action_export_playlists"), isPresented: $askingToIncludeSettings) {
            Button(L.s("backup_include_settings")) { includeSettings = true; exporting = true }
            Button(L.s("ios_backup_without_settings")) { includeSettings = false; exporting = true }
            Button(L.s("generic_action_cancel"), role: .cancel) {}
        } message: {
            Text(L.s("message_export_backup"))
        }
        // the buttons answer it; the binding only closes it
        .alert(L.s("app_action_import_playlists"), isPresented: Binding(get: { state.askToRestoreSettings }, set: { _ in })) {
            Button(L.s("backup_restore_settings")) { viewModel.confirmImport(restoreSettings: true) }
            Button(L.s("ios_backup_without_settings")) { viewModel.confirmImport(restoreSettings: false) }
            Button(L.s("generic_action_cancel"), role: .cancel) { viewModel.cancelImport() }
        } message: {
            Text(L.s("message_import_backup"))
        }
        .fileExporter(isPresented: $exporting, document: JSONPlaceholderDocument(), contentType: .json, defaultFilename: "tabslite_backup.json") { result in
            if case .success(let url) = result { viewModel.exportPlaylists(destinationFile: url, includeSettings: includeSettings) }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.json]) { result in
            if case .success(let url) = result { viewModel.importPlaylists(sourceFile: url) }
        }
        .sheet(isPresented: $sendingFeedback) {
            FeedbackSheet(title: L.s("feedback_title")) { message, email in
                viewModel.sendFeedback(message: message, email: email)
            }
        }
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown) { viewModel.onUserMessageAction(action: $0) }
    }
}

/// An empty JSON file for `fileExporter` to create where the user chooses; the ViewModel then writes the backup
/// there (the Kotlin export writes to a file the user picked, as Android's create-document picker returns one)
struct JSONPlaceholderDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }
    init() {}
    init(configuration: ReadConfiguration) throws {}
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: Data("{}".utf8)) }
}

/// Send feedback to the developer (`FeedbackSheet.kt`), without the screenshot Android can attach
struct FeedbackSheet: View {
    let title: String
    /// The address the email field starts with, or nil to leave it empty
    var defaultEmail: String?
    let onSend: (_ message: String, _ email: String?) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var message = ""
    @State private var email = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("feedback_hint_message"), text: $message, axis: .vertical)
                        .lineLimit(4...10)
                } footer: {
                    Text(L.s("feedback_description"))
                }
                Section {
                    TextField(L.s("feedback_hint_email"), text: $email)
                        .keyboardType(.emailAddress)
                        .textContentType(.emailAddress)
                        .textInputAutocapitalization(.never)
                } footer: {
                    Text(L.s("feedback_email_supporting"))
                }
                Section {
                    Text(L.s("feedback_disclosure")).font(.footnote).foregroundStyle(.secondary)
                }
            }
            .onAppear { if email.isEmpty { email = defaultEmail ?? "" } }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("feedback_action_cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("feedback_action_send")) {
                        onSend(message, email.isEmpty ? nil : email)
                        dismiss()
                    }
                    .disabled(message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
}
