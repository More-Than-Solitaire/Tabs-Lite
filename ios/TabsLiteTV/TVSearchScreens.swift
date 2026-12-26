import SharedStubs
import SwiftUI

/// Search as you type, with suggestions: the songs found, each opening its versions
struct TVSearchScreen: View {
    /// Suggests searches and songs that are already here
    let searchBar: any TabSearchBarViewModeling
    @Environment(TVRouter.self) private var router
    /// `-query <text>` starts with it typed, for tests
    @State private var text = UserDefaults.standard.string(forKey: "query") ?? ""
    /// The search for what was typed last, or nil before there's enough to search for
    @State private var viewModel: (any SearchViewModeling)?

    /// How long typing has to pause before it searches: each letter with the remote takes a while
    private static let typingPause = Duration.milliseconds(700)

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 40) {
                searches
                if let viewModel {
                    yours
                    TVSearchResults(viewModel: viewModel)
                }
            }
            .padding(.vertical, 40)
        }
        .searchable(text: $text, prompt: L.s("ios_tv_search"))
        .onAppear { searchBar.onOpened() }
        .onChange(of: text, initial: true) { _, text in searchBar.onQueryChange(newQuery: text) }
        .task(id: text) {
            let query = text.trimmingCharacters(in: .whitespacesAndNewlines)
            guard query.count >= 2 else { return viewModel = nil }
            // coming back to the page runs this again, which mustn't lose the results
            guard query != viewModel?.state.query else { return }
            do { try await Task.sleep(for: Self.typingPause) } catch { return }
            viewModel = TVScreens.search(query)
        }
    }

    /// Searches to finish what's typed with. `searchSuggestions` doesn't show them here.
    @ViewBuilder private var searches: some View {
        if !searchBar.suggestions.searches.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 24) {
                    ForEach(searchBar.suggestions.searches, id: \.self) { search in
                        Button { text = search } label: { Label(search, systemImage: "magnifyingglass") }
                    }
                }
                // room for the button with focus, which grows
                .padding(.vertical, 12)
            }
            .scrollClipDisabled()
            .focusSection()
        }
    }

    /// Songs that match and are downloaded, which open straight away: a playlist's with its next and previous songs
    @ViewBuilder private var yours: some View {
        let suggestions = searchBar.suggestions.tabs.prefix(3)
        if !suggestions.isEmpty {
            Text(L.s("ios_tv_search_yours")).font(.headline).foregroundStyle(.secondary)
            LazyVGrid(columns: tvCardColumns, spacing: 40) {
                ForEach(suggestions, id: \.tab.tabId) { suggestion in
                    TVCard(title: suggestion.tab.songName, subtitle: suggestion.tab.artistName, detail: suggestion.tab.kindLabel) {
                        if let entryId = suggestion.entryId, suggestion.playlistId != Playlist.topTabsPlaylistId {
                            router.open(.playlistEntry(entryId: entryId))
                        } else {
                            router.open(.tab(tabId: suggestion.tab.tabId))
                        }
                    }
                }
            }
            .focusSection()
        }
    }
}

/// Every song of an artist, each opening its versions
struct TVArtistScreen: View {
    let artistId: String
    let name: String
    @State private var viewModel: (any SearchViewModeling)?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 40) {
                Text(name).font(.title2)
                if let viewModel { TVSearchResults(viewModel: viewModel) }
            }
            .padding(.vertical, 40)
        }
        .toolbar(.hidden, for: .tabBar)
        .onAppear { if viewModel == nil { viewModel = TVScreens.artistSongs(artistId) } }
    }
}

/// The songs a search found, under buttons for the kinds of tab to look for
struct TVSearchResults: View {
    let viewModel: any SearchViewModeling
    @Environment(TVRouter.self) private var router
    /// The results whose cards are on screen
    @State private var visibleIds: Set<String> = []

    private var state: SearchUiState { viewModel.state }

    var body: some View {
        VStack(alignment: .leading, spacing: 40) {
            if let selected = state.selectedTypes {
                HStack(spacing: 24) {
                    ForEach(TabType.allCases, id: \.self) { type in
                        let isOn = selected.contains(type)
                        Button { viewModel.onTypeToggled(type: type) } label: {
                            Label(type.label, systemImage: isOn ? "checkmark.circle.fill" : "circle")
                        }
                        .accessibilityAddTraits(isOn ? .isSelected : [])
                    }
                }
                .focusSection()
            }
            LazyVGrid(columns: tvCardColumns, spacing: 40) {
                ForEach(state.results) { result in
                    TVCard(title: result.song.songName, subtitle: result.song.artistName, detail: counts(result)) {
                        router.open(.song(songId: result.song.songId, name: result.song.songName))
                    }
                    .onAppear {
                        visibleIds.insert(result.id)
                        loadMoreIfAtEnd()
                    }
                    .onDisappear { visibleIds.remove(result.id) }
                }
            }
            .focusSection()
            status
        }
        // a page can add no songs of the kinds picked, so nothing appears to ask for the next one
        .onChange(of: state.loadingState) { loadMoreIfAtEnd() }
        .onChange(of: state.results.map(\.id)) { loadMoreIfAtEnd() }
    }

    /// Fetches the next page when the end of the results is on screen, but not after an error, which waits for Try again
    private func loadMoreIfAtEnd() {
        guard !state.allResultsLoaded else { return }
        switch state.loadingState {
        case .loading, .error: return
        case .notStarted, .success: break
        }
        if state.results.last.map({ visibleIds.contains($0.id) }) ?? true { viewModel.onMoreSearchResultsNeeded() }
    }

    /// "Chords 5 · Tabs 2"
    private func counts(_ result: SongSearchResult) -> String {
        result.orderedTypeCounts.map { "\($0.0.label) \($0.1)" }.joined(separator: " · ")
    }

    @ViewBuilder private var status: some View {
        if let error = L.error(state.loadingState) {
            VStack(alignment: .leading, spacing: 24) {
                Text(error)
                Button(L.s("generic_action_try_again")) { viewModel.onRetry() }
            }
        } else if state.loadingState == .loading {
            ProgressView().frame(maxWidth: .infinity)
        } else {
            VStack(spacing: 24) {
                if state.results.isEmpty && state.allResultsLoaded {
                    Text(L.s("message_no_search_results")).foregroundStyle(.secondary)
                }
                // a song may only have tabs of a kind that's off, which search leaves out without saying so
                if state.canSearchAllTypes { Button(L.s("action_search_all_types")) { viewModel.onSearchAllTypes() } }
            }
            .frame(maxWidth: .infinity)
            .focusSection()
        }
    }
}
