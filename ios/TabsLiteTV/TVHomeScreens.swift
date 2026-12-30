import SharedStubs
import SwiftUI

/// The home screen's pages, each with the screens opened from it
struct TVRootView: View {
    @Environment(TVRouter.self) private var router
    /// Favorites, Popular and the playlists, which the pages share
    @State private var home: (any HomeViewModeling)?

    var body: some View {
        @Bindable var router = router
        TabView(selection: $router.page) {
            page(.favorites, title: L.s("title_favorites_playlist")) { TVSongsPage(viewModel: $0, list: .favorites) }
            page(.popular, title: L.s("title_popular_playlist")) { TVSongsPage(viewModel: $0, list: .popular) }
            page(.playlists, title: L.s("title_playlists_page")) { TVPlaylistsPage(viewModel: $0) }
            NavigationStack(path: path(of: .search)) {
                ZStack {
                    if let home { TVSearchScreen(searchBar: home.tabSearchBarViewModel) }
                }
                .navigationDestination(for: TVRoute.self) { destination($0) }
            }
            .tabItem { Label(L.s("ios_tv_search"), systemImage: "magnifyingglass") }
            .tag(TVPage.search)
            page(.settings, title: L.s("tab_tv_settings")) { TVSettingsPage(home: $0) }
        }
        .preferredColorScheme(home?.state.appTheme.colorScheme)
        .onAppear { if home == nil { home = TVScreens.home() } }
        .tvMessage(home?.state.userMessage) { home?.onUserMessageShown() }
    }

    private func path(of page: TVPage) -> Binding<[TVRoute]> {
        Binding(get: { router.paths[page] ?? [] }, set: { router.paths[page] = $0 })
    }

    /// One of the home ViewModel's pages, once it's there
    private func page(_ page: TVPage, title: String, @ViewBuilder content: @escaping (any HomeViewModeling) -> some View) -> some View {
        NavigationStack(path: path(of: page)) {
            ZStack {
                if let home { content(home) }
            }
            .navigationDestination(for: TVRoute.self) { destination($0) }
        }
        .tabItem { Text(title) }
        .tag(page)
    }

    // the ids make a new screen, with its own ViewModel, when one replaces another in the same place
    @ViewBuilder private func destination(_ route: TVRoute) -> some View {
        switch route {
        case .song(let songId, let name): TVSongVersionsScreen(songId: songId, name: name).id(songId)
        case .artist(let artistId, let name): TVArtistScreen(artistId: artistId, name: name).id(artistId)
        case .tab, .playlistEntry: TVTabScreen(route: route).id(route)
        case .account: TVAccountScreen()
        case .playlist(let playlistId): TVPlaylistScreen(playlistId: playlistId).id(playlistId)
        }
    }
}

/// How wide a card is, so three fit across
let tvCardColumns = Array(repeating: GridItem(.flexible(), spacing: 40), count: 3)

/// A song or tab in a grid: its title, and a line or two about it
struct TVCard: View {
    let title: String
    let subtitle: String
    var detail = ""
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 6) {
                Text(title).font(.headline).lineLimit(1)
                // a space keeps the cards of a row as high as each other
                Text(subtitle.isEmpty ? " " : subtitle).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                if !detail.isEmpty { Text(detail).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(24)
        }
        .buttonStyle(.card)
    }
}

/// A button that shows how a list is sorted and picks another order
struct TVSortMenu<Option: Hashable>: View {
    let options: [Option]
    let selected: Option
    let label: (Option) -> String
    let onSelect: (Option) -> Void

    var body: some View {
        Menu {
            ForEach(options, id: \.self) { option in
                Button { onSelect(option) } label: {
                    if option == selected { Label(label(option), systemImage: "checkmark") } else { Text(label(option)) }
                }
            }
        } label: {
            Text(L.s("sort_by", label(selected)))
        }
    }
}

/// How to cast to this TV, once it can be
private struct TVCastHint: View {
    var body: some View {
        if let name = TVScreens.useFakes ? "Living Room" : TVSharedApp.shared.server.advertisedName {
            Label(L.s("ios_tv_ready_to_cast", name), systemImage: "tv.badge.wifi")
                .font(.callout)
                .foregroundStyle(.secondary)
        }
    }
}

/// Favorites or Popular, under how to cast to this TV
struct TVSongsPage: View {
    enum List { case favorites, popular }

    let viewModel: any HomeViewModeling
    let list: List
    @Environment(TVRouter.self) private var router
    /// The playlist entries whose cards are on screen
    @State private var visibleIds: Set<Int> = []

    private var songList: SongListUiState { list == .favorites ? viewModel.state.favorites : viewModel.state.popular }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 40) {
                // the button first, above the first song
                HStack(spacing: 40) {
                    // also over no songs in Popular, since the newly added ones may not have loaded
                    if list == .popular || !songList.songs.isEmpty {
                        TVSortMenu(options: songList.sortOptions, selected: songList.sortBy, label: \.label) { sort in
                            list == .favorites ? viewModel.sortFavorites(sortBy: sort) : viewModel.sortPopular(sortBy: sort)
                        }
                    }
                    TVCastHint()
                    Spacer()
                }
                .focusSection()
                if songList.songs.isEmpty, let more = songList.more {
                    moreSongs(more).frame(maxWidth: .infinity, minHeight: 400)
                } else if songList.songs.isEmpty {
                    Text(L.s(list == .favorites ? "empty_favorites" : "empty_popular"))
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, minHeight: 400)
                } else {
                    LazyVGrid(columns: tvCardColumns, spacing: 40) {
                        ForEach(songList.songs) { song in
                            card(song)
                                .onAppear {
                                    visibleIds.insert(song.entry.entryId)
                                    loadMoreIfNearEnd()
                                }
                                .onDisappear { visibleIds.remove(song.entry.entryId) }
                        }
                    }
                    .focusSection()
                    if let more = songList.more { moreSongs(more) }
                }
            }
            .padding(.vertical, 40)
        }
        // the last songs can already be on screen when more can be fetched, so their onAppear doesn't run again
        .onChange(of: songList.more) { loadMoreIfNearEnd() }
    }

    private func loadMoreIfNearEnd() {
        if list == .popular { viewModel.loadMorePopular(ifNearEndOf: visibleIds) }
    }

    /// The end of Popular while there are more songs: that they're loading or couldn't be, or a button to load them
    @ViewBuilder private func moreSongs(_ more: MoreSongsUiState) -> some View {
        if let error = L.error(more.loadingState) {
            VStack(alignment: .leading, spacing: 24) {
                Text(error)
                Button(L.s("generic_action_try_again")) { viewModel.loadMorePopular() }
            }
            .focusSection()
        } else if more.loadingState == .loading {
            ProgressView().frame(maxWidth: .infinity)
        } else if !more.loadsAtEnd {
            Button(L.s("action_load_more")) { viewModel.loadMorePopular() }
                .frame(maxWidth: .infinity)
                .focusSection()
        }
    }

    @ViewBuilder private func card(_ song: PlaylistTab) -> some View {
        let card = TVCard(title: song.tab.songName, subtitle: song.tab.artistName, detail: song.tab.kindLabel) {
            router.open(list == .favorites ? .playlistEntry(entryId: song.entry.entryId) : .tab(tabId: song.tab.tabId))
        }
        if list == .favorites {
            card.contextMenu {
                Button(L.s("ios_tv_remove_favorite"), role: .destructive) { viewModel.removeFavorite(entry: song.entry) }
            }
        } else {
            card
        }
    }
}

/// The user's playlists, and a button to make one
struct TVPlaylistsPage: View {
    let viewModel: any HomeViewModeling
    @Environment(TVRouter.self) private var router
    @State private var creating = false

    private var state: HomeUiState { viewModel.state }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 40) {
                HStack(spacing: 40) {
                    Button { creating = true } label: { Label(L.s("title_create_playlist_dialog"), systemImage: "plus") }
                    if state.playlists.count > 1 {
                        TVSortMenu(options: PlaylistsSortBy.allCases, selected: state.playlistsSortBy, label: \.label) { viewModel.sortPlaylists(sortBy: $0) }
                    }
                    Spacer()
                }
                .focusSection()
                LazyVGrid(columns: tvCardColumns, spacing: 40) {
                    ForEach(state.playlists) { playlist in
                        TVCard(title: playlist.title, subtitle: playlist.description) { router.open(.playlist(playlistId: playlist.playlistId)) }
                    }
                }
                .focusSection()
            }
            .padding(.vertical, 40)
        }
        .sheet(isPresented: $creating) {
            TVPlaylistForm(heading: L.s("title_create_playlist_dialog")) { viewModel.createPlaylist(title: $0, description: $1) }
        }
    }
}

/// The versions of a song, best first as the ViewModel lists them, with a button for each kind
struct TVSongVersionsScreen: View {
    let songId: String
    let name: String
    @Environment(TVRouter.self) private var router
    @State private var viewModel: (any SongVersionViewModeling)?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 40) {
                Text(name).font(.title2)
                if let viewModel {
                    let state = viewModel.state
                    if state.typeCounts.count > 1 {
                        HStack(spacing: 24) {
                            ForEach(TabType.allCases.filter { state.typeCounts[$0] != nil }, id: \.self) { type in
                                Button { viewModel.onTypeSelected(type: type) } label: {
                                    Label(type.label, systemImage: type == state.selectedType ? "checkmark.circle.fill" : "circle")
                                }
                            }
                        }
                    }
                    if let error = L.error(state.loadingState) {
                        Text(error)
                        Button(L.s("generic_action_try_again")) { viewModel.onRetry() }
                    } else if state.versions.isEmpty {
                        ProgressView().frame(maxWidth: .infinity)
                    }
                    LazyVGrid(columns: tvCardColumns, spacing: 40) {
                        ForEach(state.versions) { tab in
                            TVCard(title: L.s("tab_version_number", tab.version), subtitle: tab.artistName, detail: tab.ratingSummary) {
                                router.open(.tab(tabId: tab.tabId))
                            }
                        }
                    }
                }
            }
            .padding(.vertical, 40)
        }
        .toolbar(.hidden, for: .tabBar)
        .onAppear { if viewModel == nil { viewModel = TVScreens.songVersions(songId) } }
    }
}

extension SharedStubs.Tab {
    /// "★ 4.8 (120)", or nothing without votes
    var ratingSummary: String {
        votes > 0 ? "★ " + rating.formatted(.number.precision(.fractionLength(1))) + " (\(votes))" : ""
    }
}
