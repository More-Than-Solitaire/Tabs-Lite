import SharedStubs
import SwiftUI
import UniformTypeIdentifiers

/// Which home song list a `SongListScreen` shows
enum HomeList { case favorites, popular }

/// Favorites or Popular (two of the Android home screen's pages). Edit mode picks songs to add to a playlist,
/// as a long press does on Android.
struct SongListScreen: View {
    let list: HomeList
    let viewModel: any HomeViewModeling
    @Environment(Router.self) private var router
    @Environment(\.openURL) private var openURL
    @State private var editMode: EditMode = .inactive
    @State private var addingToPlaylist = false
    @State private var importingTab = false

    private var state: HomeUiState { viewModel.state }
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
            ForEach(songList.songs) { song in
                NavigationLink(value: Route.playlistEntry(entryId: song.entry.entryId)) {
                    SongRow(tab: song.tab)
                }
                .tag(song.entry.entryId)
            }
        }
        .listStyle(.plain)
        .readableWidth(listMaxWidth)
        .overlay {
            if songList.songs.isEmpty {
                ContentUnavailableView(
                    list == .favorites ? L.s("title_favorites_playlist") : L.s("title_popular_playlist"),
                    systemImage: list == .favorites ? "heart" : "flame",
                    description: Text(list == .favorites ? L.s("empty_favorites") : L.s("empty_popular"))
                )
            }
        }
        .navigationTitle(list == .favorites ? L.s("title_favorites_playlist") : L.s("title_popular_playlist"))
        .tabSearch(viewModel.tabSearchBarViewModel) { router.push(.search(query: $0)) }
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                CreateTabMenu(
                    onCreate: {
                        // without accounts, tabs are created on tabslite.com
                        if let web = state.createTabOnWebUrl, let url = URL(string: web) { openURL(url) } else { router.push(.createTab(importUri: nil)) }
                    },
                    onImport: state.showImportTab ? { importingTab = true } : nil
                )
            }
            ToolbarItemGroup(placement: .topBarTrailing) {
                SortMenu(options: SortBy.allCases, selected: songList.sortBy, label: \.label) { sort in
                    list == .favorites ? viewModel.sortFavorites(sortBy: sort) : viewModel.sortPopular(sortBy: sort)
                }
                EditButton()
            }
            if editMode.isEditing && !selectedHere.isEmpty {
                ToolbarItemGroup(placement: .bottomBar) {
                    Button(L.s("song_selection_action_clear")) { viewModel.clearSongSelection() }
                    Spacer()
                    Text(L.s("ios_songs_selected", selectedHere.count)).font(.footnote)
                    Spacer()
                    Button(L.s("title_add_to_playlist_dialog")) { addingToPlaylist = true }
                }
            }
        }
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
        .fileImporter(isPresented: $importingTab, allowedContentTypes: [.plainText, .text, .data]) { result in
            if case .success(let url) = result { router.push(.createTab(importUri: url)) }
        }
        .userMessage(router.selectedTab == tab ? state.userMessage : nil, onShown: viewModel.onUserMessageShown)
    }

    /// The ViewModel's picked entries that are in this list
    private var selectedHere: Set<Int> {
        state.selection.selectedEntryIds.intersection(songList.songs.map(\.entry.entryId))
    }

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

/// Creating or importing a tab, from the home screens' toolbar
struct CreateTabMenu: View {
    let onCreate: () -> Void
    /// Picks a tab file to import, or nil to only offer creating one (an edition without accounts)
    let onImport: (() -> Void)?
    var body: some View {
        if let onImport {
            Menu {
                Button(action: onCreate) { Label(L.s("menu_action_create_tab"), systemImage: "square.and.pencil") }
                Button(action: onImport) { Label(L.s("menu_action_import_tab"), systemImage: "square.and.arrow.down") }
            } label: {
                Label(L.s("action_create_tab"), systemImage: "plus")
            }
        } else {
            Button(action: onCreate) { Label(L.s("action_create_tab"), systemImage: "plus") }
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

    private var state: HomeUiState { viewModel.state }

    var body: some View {
        List {
            ForEach(state.playlists) { playlist in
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
                            Text(playlist.description).font(.subheadline).foregroundStyle(.secondary)
                        }
                    }
                    .accessibilityElement(children: .combine)
                }
            }
        }
        .listStyle(.plain)
        .readableWidth(listMaxWidth)
        .overlay {
            if state.playlists.isEmpty {
                ContentUnavailableView(L.s("title_playlists_page"), systemImage: "music.note.list", description: Text(L.s("playlist_empty_description")))
            }
        }
        .navigationTitle(L.s("title_playlists_page"))
        .tabSearch(viewModel.tabSearchBarViewModel) { router.push(.search(query: $0)) }
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                SortMenu(options: PlaylistsSortBy.allCases, selected: state.playlistsSortBy, label: \.label) { viewModel.sortPlaylists(sortBy: $0) }
                Button { creating = true } label: {
                    Label(L.s("app_action_description_create_playlist"), systemImage: "plus")
                }
            }
        }
        .sheet(isPresented: $creating) {
            CreatePlaylistSheet { viewModel.createPlaylist(title: $0, description: $1) }
        }
        .userMessage(router.selectedTab == .playlists ? state.userMessage : nil, onShown: viewModel.onUserMessageShown)
    }
}

/// The settings and app menu (Android's `AboutDialog`): appearance, autoscroll, backups, creating tabs,
/// the account, advanced settings and feedback
struct SettingsScreen: View {
    let viewModel: any HomeViewModeling
    @Environment(Router.self) private var router
    @Environment(\.openURL) private var openURL
    @State private var exporting = false
    @State private var importing = false
    /// What the file importer is picking a file for (one importer: SwiftUI shows only one per view). Kept apart
    /// from `importing`, which the importer clears when it closes, possibly before it reports the file.
    @State private var importKind = ImportKind.tab
    @State private var sendingFeedback = false

    private enum ImportKind { case playlists, tab }

    private var state: HomeUiState { viewModel.state }

    var body: some View {
        Form {
            if state.showAccount {
                Section {
                    NavigationLink(value: Route.account) {
                        HStack {
                            Label(L.s("plus_title"), systemImage: "person.crop.circle")
                            Spacer()
                            if state.isPlus { ProBadge(isPlus: true) }
                        }
                    }
                }
            }

            Section(L.s("menu_section_settings")) {
                Picker(L.s("theme_selection_title"), selection: Binding(get: { state.appTheme }, set: { viewModel.setAppTheme(theme: $0) })) {
                    ForEach(ThemeSelection.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                Picker(L.s("font_style_selection_title"), selection: Binding(get: { state.fontStyle }, set: { viewModel.setTextStyle(style: $0) })) {
                    ForEach(FontStyle.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                Picker(selection: Binding(get: { state.autoscrollMode }, set: { viewModel.setAutoscrollMode(mode: $0) })) {
                    ForEach(AutoscrollMode.allCases, id: \.self) { Text($0.label).tag($0) }
                } label: {
                    VStack(alignment: .leading) {
                        Text(L.s("autoscroll_mode_selection_title"))
                        Text(state.autoscrollMode.detail).font(.caption).foregroundStyle(.secondary)
                    }
                }
                NavigationLink(value: Route.advancedSettings) {
                    Label(L.s("advanced_settings_title"), systemImage: "slider.horizontal.3")
                }
            }

            Section(L.s("action_create_tab")) {
                Button {
                    // without accounts, tabs are created on tabslite.com
                    if let web = state.createTabOnWebUrl, let url = URL(string: web) { openURL(url) } else { router.push(.createTab(importUri: nil)) }
                } label: {
                    Label(L.s("menu_action_create_tab"), systemImage: "square.and.pencil")
                }
                if state.showImportTab {
                    Button { importKind = .tab; importing = true } label: {
                        Label {
                            VStack(alignment: .leading) {
                                Text(L.s("menu_action_import_tab"))
                                Text(L.s("menu_description_import_tab")).font(.caption).foregroundStyle(.secondary)
                            }
                        } icon: { Image(systemName: "square.and.arrow.down") }
                    }
                }
            }

            Section(L.s("menu_section_backup")) {
                Button { exporting = true } label: {
                    Label(L.s("app_action_export_playlists"), systemImage: "square.and.arrow.up")
                }
                Button { importKind = .playlists; importing = true } label: {
                    Label {
                        VStack(alignment: .leading) {
                            Text(L.s("app_action_import_playlists"))
                            Text(L.s("menu_description_import_playlists")).font(.caption).foregroundStyle(.secondary)
                        }
                    } icon: { Image(systemName: "square.and.arrow.down.on.square") }
                }
                if state.importProgress > 0 { ProgressView(value: state.importProgress) }
            }

            Section {
                Button {
                    // without accounts (or Sentry), feedback is an email to support
                    if state.sendsFeedbackByEmail {
                        if let url = SupportEmail.url(subject: "Tabs Lite feedback") { openURL(url) }
                    } else {
                        sendingFeedback = true
                    }
                } label: {
                    Label(L.s("menu_action_send_feedback"), systemImage: "envelope")
                }
                Link(destination: URL(string: "https://tabslite.com/privacy")!) {
                    Label(L.s("feedback_privacy_policy"), systemImage: "hand.raised")
                }
                Link(destination: URL(string: "https://tabslite.com/dmca")!) {
                    Label(L.s("advanced_settings_copyright"), systemImage: "c.circle")
                }
            } footer: {
                Text(L.s("ios_settings_version", Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""))
            }
        }
        .readableWidth()
        .navigationTitle(L.s("menu_section_settings"))
        .fileExporter(isPresented: $exporting, document: JSONPlaceholderDocument(), contentType: .json, defaultFilename: "tabslite_backup.json") { result in
            if case .success(let url) = result { viewModel.exportPlaylists(destinationFile: url) }
        }
        .fileImporter(
            isPresented: $importing,
            allowedContentTypes: importKind == .playlists ? [.json] : [.plainText, .text, .data]
        ) { result in
            guard case .success(let url) = result else { return }
            if importKind == .playlists { viewModel.importPlaylists(sourceFile: url) } else { router.push(.createTab(importUri: url)) }
        }
        .sheet(isPresented: $sendingFeedback) {
            FeedbackSheet(title: L.s("feedback_title")) { message, email in
                viewModel.sendFeedback(message: message, email: email)
            }
        }
        .userMessage(router.selectedTab == .settings ? state.userMessage : nil, onShown: viewModel.onUserMessageShown)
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
