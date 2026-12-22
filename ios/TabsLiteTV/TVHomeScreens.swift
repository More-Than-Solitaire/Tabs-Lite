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
                TVSearchScreen().navigationDestination(for: TVRoute.self) { destination($0) }
            }
            .tabItem { Label(L.s("ios_tv_search"), systemImage: "magnifyingglass") }
            .tag(TVPage.search)
        }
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
        case .tab, .playlistEntry: TVTabScreen(route: route).id(route)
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

    private var songList: SongListUiState { list == .favorites ? viewModel.state.favorites : viewModel.state.popular }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 40) {
                // the button first, above the first song
                HStack(spacing: 40) {
                    if !songList.songs.isEmpty {
                        TVSortMenu(options: SortBy.allCases, selected: songList.sortBy, label: \.label) { sort in
                            list == .favorites ? viewModel.sortFavorites(sortBy: sort) : viewModel.sortPopular(sortBy: sort)
                        }
                    }
                    TVCastHint()
                    Spacer()
                }
                .focusSection()
                if songList.songs.isEmpty {
                    Text(L.s(list == .favorites ? "empty_favorites" : "empty_popular"))
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, minHeight: 400)
                } else {
                    LazyVGrid(columns: tvCardColumns, spacing: 40) {
                        ForEach(songList.songs) { song in card(song) }
                    }
                    .focusSection()
                }
            }
            .padding(.vertical, 40)
        }
    }

    @ViewBuilder private func card(_ song: PlaylistTab) -> some View {
        let card = TVCard(title: song.tab.songName, subtitle: song.tab.artistName, detail: song.tab.tabType?.label ?? "") {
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

/// Search as you type: the songs found, each opening its versions
struct TVSearchScreen: View {
    @Environment(TVRouter.self) private var router
    @State private var text = ""
    /// The search for what was typed last, or nil before there's enough to search for
    @State private var viewModel: (any SearchViewModeling)?

    /// How long typing has to pause before it searches: each letter with the remote takes a while
    private static let typingPause = Duration.milliseconds(700)

    var body: some View {
        ScrollView {
            if let state = viewModel?.state {
                LazyVGrid(columns: tvCardColumns, spacing: 40) {
                    ForEach(state.results) { result in
                        TVCard(title: result.song.songName, subtitle: result.song.artistName, detail: counts(result)) {
                            router.open(.song(songId: result.song.songId, name: result.song.songName))
                        }
                        .onAppear { if result.id == state.results.last?.id { viewModel?.onMoreSearchResultsNeeded() } }
                    }
                }
                .padding(.vertical, 40)
                status(state)
            }
        }
        .searchable(text: $text, prompt: L.s("ios_tv_search"))
        .task(id: text) {
            let query = text.trimmingCharacters(in: .whitespacesAndNewlines)
            guard query.count >= 2 else { return viewModel = nil }
            // coming back to the page runs this again, which mustn't lose the results
            guard query != viewModel?.state.query else { return }
            do { try await Task.sleep(for: Self.typingPause) } catch { return }
            viewModel = TVScreens.search(query)
        }
    }

    /// "Chords 5 · Tabs 2"
    private func counts(_ result: SongSearchResult) -> String {
        result.orderedTypeCounts.map { "\($0.0.label) \($0.1)" }.joined(separator: " · ")
    }

    @ViewBuilder private func status(_ state: SearchUiState) -> some View {
        if let error = L.error(state.loadingState) {
            VStack(spacing: 24) {
                Text(error)
                Button(L.s("generic_action_try_again")) { viewModel?.onRetry() }
            }
        } else if state.loadingState == .loading {
            ProgressView()
        } else if state.results.isEmpty && state.allResultsLoaded {
            Text(L.s("message_no_search_results")).foregroundStyle(.secondary)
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
                            TVCard(title: L.s("tab_version_number", tab.version), subtitle: tab.artistName, detail: rating(tab)) {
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

    /// "★ 4.8 (120)", or nothing without votes
    private func rating(_ tab: SharedStubs.Tab) -> String {
        tab.votes > 0 ? "★ " + tab.rating.formatted(.number.precision(.fractionLength(1))) + " (\(tab.votes))" : ""
    }
}
