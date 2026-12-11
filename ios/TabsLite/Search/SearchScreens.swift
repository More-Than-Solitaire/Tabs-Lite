import SharedStubs
import SwiftUI

/// What a search results screen is for: the three Android routes that show `SearchViewModel` results
enum SearchPurpose: Hashable {
    /// `SearchRoute`: opening a song's versions
    case search
    /// `ArtistSongsRoute`: every song by an artist
    case artist
    /// `SongSelectionRoute`: picking the song a new tab is a version of
    case songSelection(importUri: URL?)
}

/// Search results, one row per song with how many versions of each kind it has (`SearchScreen.kt`)
struct SearchResultsScreen: View {
    let viewModel: any SearchViewModeling
    let purpose: SearchPurpose
    @Environment(Router.self) private var router
    @Environment(\.openURL) private var openURL

    private var state: SearchUiState { viewModel.state }

    var body: some View {
        List {
            if let selected = state.selectedTypes {
                Section {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            ForEach(TabType.allCases, id: \.self) { type in
                                TypeChip(type: type, isOn: selected.contains(type)) { viewModel.onTypeToggled(type: type) }
                            }
                        }
                        .padding(.horizontal)
                    }
                    .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
                }
            }

            Section {
                ForEach(state.results) { result in
                    Button { open(result) } label: { ResultRow(result: result) }
                        .foregroundStyle(.primary)
                        .onAppear {
                            if result.id == state.results.last?.id && !state.allResultsLoaded { viewModel.onMoreSearchResultsNeeded() }
                        }
                }
                if state.loadingState == .loading && !state.results.isEmpty {
                    HStack { Spacer(); ProgressView(); Spacer() }
                }
            } footer: {
                if case .songSelection(let importUri) = purpose {
                    Button {
                        // without accounts, songs are added on tabslite.com
                        if let web = state.createSongOnWebUrl, let url = URL(string: web) { openURL(url) } else { router.push(.createSong(songName: state.query, importUri: importUri)) }
                    } label: {
                        Label(L.s("title_create_song"), systemImage: "plus.circle")
                    }
                    .padding(.top, 8)
                }
            }
        }
        .readableWidth(listMaxWidth)
        .overlay { emptyState }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .tabSearch(viewModel.tabSearchBarViewModel) { query in
            if case .songSelection(let importUri) = purpose {
                router.push(.songSelection(query: query, importUri: importUri))
            } else {
                router.push(.search(query: query))
            }
        }
    }

    @ViewBuilder private var emptyState: some View {
        if state.results.isEmpty {
            if let error = L.error(state.loadingState) {
                ContentUnavailableView {
                    Label(L.s("error"), systemImage: "wifi.exclamationmark")
                } description: {
                    Text(error)
                } actions: {
                    Button(L.s("generic_action_try_again")) { viewModel.onMoreSearchResultsNeeded() }
                }
            } else if state.loadingState == .loading {
                ProgressView()
            } else {
                ContentUnavailableView(L.s("message_no_search_results"), systemImage: "magnifyingglass")
            }
        }
    }

    private var title: String {
        switch purpose {
        case .search: state.query
        case .artist: state.results.first?.song.artistName ?? ""
        case .songSelection(let importUri): importUri == nil ? L.s("title_create_tab") : L.s("message_import_choose_song")
        }
    }

    private func open(_ result: SongSearchResult) {
        switch purpose {
        case .search, .artist:
            router.push(.songVersion(songId: result.song.songId, type: result.firstType))
        case .songSelection(let importUri):
            router.push(.createTabContent(songId: result.song.songId, tabId: nil, editTabId: nil, importUri: importUri))
        }
    }
}

private struct ResultRow: View {
    let result: SongSearchResult
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(result.song.songName).font(.headline)
            Text(result.song.artistName).font(.subheadline).foregroundStyle(.secondary)
            HStack(spacing: 6) {
                ForEach(result.orderedTypeCounts, id: \.0) { pair in
                    Text(L.s("search_result_type_count", pair.0.label, pair.1))
                        .font(.caption)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(.tint.opacity(0.12), in: Capsule())
                }
            }
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}

/// A kind of tab to include in or leave out of the results
private struct TypeChip: View {
    let type: TabType
    let isOn: Bool
    let onToggle: () -> Void
    var body: some View {
        Button(action: onToggle) {
            HStack(spacing: 4) {
                Image(systemName: isOn ? "checkmark" : "plus").imageScale(.small)
                Text(type.label)
            }
                .font(.subheadline)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(isOn ? AnyShapeStyle(.tint.opacity(0.2)) : AnyShapeStyle(.quaternary), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isOn ? .isSelected : [])
    }
}

/// Every version of one song, one kind of tab at a time (`SongVersionScreen.kt`)
struct SongVersionScreen: View {
    let viewModel: any SongVersionViewModeling
    @Environment(Router.self) private var router

    private var state: SongVersionUiState { viewModel.state }

    var body: some View {
        List {
            if state.typeCounts.count > 1, let selected = state.selectedType {
                Picker(L.s("ios_tab_type"), selection: Binding(get: { selected }, set: { viewModel.onTypeSelected(type: $0) })) {
                    ForEach(TabType.allCases.filter { state.typeCounts[$0] != nil }, id: \.self) { type in
                        Text(L.s("song_versions_type_tab", type.label, state.typeCounts[type] ?? 0)).tag(type)
                    }
                }
                .pickerStyle(.segmented)
                .listRowSeparator(.hidden)
            }
            ForEach(state.versions) { version in
                NavigationLink(value: Route.tab(tabId: version.tabId)) {
                    VStack(alignment: .leading, spacing: 4) {
                        SongRow(tab: version, showVersion: true)
                        if !version.versionDescription.isEmpty {
                            Text(version.versionDescription)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(2)
                        }
                    }
                }
            }
        }
        .readableWidth(listMaxWidth)
        .listStyle(.plain)
        .overlay {
            if state.versions.isEmpty { ProgressView() }
        }
        .navigationTitle(state.songName)
        .navigationBarTitleDisplayMode(.inline)
        .tabSearch(viewModel.tabSearchBarViewModel) { router.push(.search(query: $0)) }
    }
}
