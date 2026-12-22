import SharedStubs
import SwiftUI

/// The home screen's pages, each with the screens opened from it
struct TVRootView: View {
    @Environment(TVRouter.self) private var router

    var body: some View {
        @Bindable var router = router
        TabView(selection: $router.page) {
            NavigationStack(path: $router.popularPath) {
                TVPopularScreen().navigationDestination(for: TVRoute.self) { destination($0) }
            }
            .tabItem { Text(L.s("title_popular_playlist")) }
            .tag(TVPage.popular)
            NavigationStack(path: $router.searchPath) {
                TVSearchScreen().navigationDestination(for: TVRoute.self) { destination($0) }
            }
            .tabItem { Label(L.s("ios_tv_search"), systemImage: "magnifyingglass") }
            .tag(TVPage.search)
        }
    }

    // the ids make a new screen, with its own ViewModel, when a phone replaces the tab shown
    @ViewBuilder private func destination(_ route: TVRoute) -> some View {
        switch route {
        case .song(let songId, let name): TVSongVersionsScreen(songId: songId, name: name).id(songId)
        case .tab(let tabId): TVTabScreen(tabId: tabId).id(tabId)
        }
    }
}

/// How wide a card is, so three fit across
private let cardColumns = Array(repeating: GridItem(.flexible(), spacing: 40), count: 3)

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
                Text(subtitle).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                if !detail.isEmpty { Text(detail).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(24)
        }
        .buttonStyle(.card)
    }
}

/// The popular tabs, under how to cast to this TV
struct TVPopularScreen: View {
    @Environment(TVRouter.self) private var router
    @State private var viewModel: (any HomeViewModeling)?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 40) {
                castHint
                if let songs = viewModel?.state.popular.songs, !songs.isEmpty {
                    LazyVGrid(columns: cardColumns, spacing: 40) {
                        ForEach(songs) { song in
                            TVCard(title: song.tab.songName, subtitle: song.tab.artistName, detail: song.tab.tabType?.label ?? "") {
                                router.popularPath.append(.tab(tabId: song.tab.tabId))
                            }
                        }
                    }
                } else {
                    Text(L.s("empty_popular")).foregroundStyle(.secondary).frame(maxWidth: .infinity, minHeight: 400)
                }
            }
            .padding(.vertical, 40)
        }
        .onAppear { if viewModel == nil { viewModel = TVScreens.home() } }
    }

    @ViewBuilder private var castHint: some View {
        if let name = TVScreens.useFakes ? "Living Room" : TVSharedApp.shared.server.advertisedName {
            Label(L.s("ios_tv_ready_to_cast", name), systemImage: "tv.badge.wifi")
                .font(.callout)
                .foregroundStyle(.secondary)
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
                LazyVGrid(columns: cardColumns, spacing: 40) {
                    ForEach(state.results) { result in
                        TVCard(title: result.song.songName, subtitle: result.song.artistName, detail: counts(result)) {
                            router.searchPath.append(.song(songId: result.song.songId, name: result.song.songName))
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
                    LazyVGrid(columns: cardColumns, spacing: 40) {
                        ForEach(state.versions) { tab in
                            TVCard(title: L.s("tab_version_number", tab.version), subtitle: tab.artistName, detail: rating(tab)) {
                                open(tab)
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

    private func open(_ tab: SharedStubs.Tab) {
        if router.page == .popular { router.popularPath.append(.tab(tabId: tab.tabId)) } else { router.searchPath.append(.tab(tabId: tab.tabId)) }
    }

    /// "★ 4.8 (120)", or nothing without votes
    private func rating(_ tab: SharedStubs.Tab) -> String {
        tab.votes > 0 ? "★ " + tab.rating.formatted(.number.precision(.fractionLength(1))) + " (\(tab.votes))" : ""
    }
}
