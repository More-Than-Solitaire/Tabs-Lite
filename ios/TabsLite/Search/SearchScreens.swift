import SharedStubs
import SwiftUI

/// What a search results screen is for: the two Android routes that show `SearchViewModel` results
enum SearchPurpose: Hashable {
    /// `SearchRoute`: opening a song's versions
    case search
    /// `ArtistSongsRoute`: every song by an artist
    case artist
}

/// The Search tab's first screen: the search field, with its suggestions while the user types
struct SearchHomeScreen: View {
    let viewModel: any HomeViewModeling
    @Environment(Router.self) private var router

    var body: some View {
        ContentUnavailableView {
            Label(L.s("ios_search_title"), systemImage: "magnifyingglass")
        } description: {
            Text(L.s("ios_search_description"))
        } actions: {
            Button(L.s("menu_action_create_tab")) { router.push(.createTab(importUri: nil)) }
        }
        .navigationTitle(L.s("app_action_description_search"))
        // on a phone the system puts the field in the tab bar; beside a tab on an iPad it would only be an icon
        .tabSearch(viewModel.tabSearchBarViewModel, placement: router.isSplit ? .navigationBarDrawer(displayMode: .always) : .automatic) { router.push(.search(query: $0, tagIds: $1)) }
        .toolbar { ToolbarItem(placement: .topBarLeading) { SettingsButton() } }
    }
}

/// Search results, one row per song with how many versions of each kind it has (`SearchScreen.kt`)
struct SearchResultsScreen: View {
    let viewModel: any SearchViewModeling
    let purpose: SearchPurpose
    @Environment(Router.self) private var router
    /// The results whose rows are on screen
    @State private var visibleIds: Set<String> = []

    private var state: SearchUiState { viewModel.state }

    var body: some View {
        List {
            if state.isTagSearch { taggedSongs }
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
                            visibleIds.insert(result.id)
                            loadMoreIfAtEnd()
                        }
                        .onDisappear { visibleIds.remove(result.id) }
                }
                if state.loadingState == .loading && !state.results.isEmpty {
                    HStack { Spacer(); ProgressView(); Spacer() }
                }
            } footer: {
                if let error = L.error(state.loadingState), !state.results.isEmpty {
                    // a later page failed: the results so far stay, and the next page can be tried again
                    VStack(alignment: .leading, spacing: 4) {
                        Label(error, systemImage: "wifi.exclamationmark")
                        Button(L.s("generic_action_try_again")) { viewModel.onRetry() }
                    }
                    .padding(.top, 8)
                } else if state.loadingState != .loading && !state.results.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        // a song may only have tabs of a kind that's off, which search leaves out without saying so
                        if state.canSearchAllTypes { searchAllTypesButton.padding(.bottom, 8) }
                        if canWriteTab {
                            Text(L.s("message_song_not_found"))
                            writeTabButton
                        }
                    }
                    .padding(.top, 8)
                }
            }
        }
        .readableWidth(listMaxWidth)
        .overlay { emptyState }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .tabSearch(viewModel.tabSearchBarViewModel) { router.push(.search(query: $0, tagIds: $1)) }
        // a page can add no rows (all of another type) or the last row can already be on screen, so its onAppear
        // doesn't run again: check again whenever the results or loading change (`SearchScreen.kt` does too)
        .onChange(of: state.loadingState) { loadMoreIfAtEnd() }
        .onChange(of: state.results.map(\.id)) { loadMoreIfAtEnd() }
    }

    private func loadMoreIfAtEnd() { viewModel.loadMore(ifAtEndOf: visibleIds) }

    /// The user's songs with the tags they search by, which are chips that remove them
    @ViewBuilder private var taggedSongs: some View {
        Section {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(state.tags) { tag in
                        Button { remove(tag) } label: { FilterRowLabel(text: tag.name, systemImage: "xmark", isActive: true, tagColor: tag.color) }
                            .accessibilityLabel(L.s("action_remove_filter", tag.name))
                    }
                    Text(L.s("search_tagged_songs_only")).font(.subheadline).foregroundStyle(.secondary)
                }
                // each button is its own: in a list, a plain row would send a tap to all of them
                .buttonStyle(.borderless)
                .padding(.horizontal)
            }
            .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
        }
        Section {
            ForEach(state.taggedTabs, id: \.tabId) { tab in
                NavigationLink(value: Route.tab(tabId: tab.tabId)) { SongRow(tab: tab).tabMenu(tab) }
                    .highlightedWhenOpen(.tab(tabId: tab.tabId))
            }
        }
    }

    /// Searches again without `tag`, or goes back if there's nothing left to search for
    private func remove(_ tag: SongTag) {
        let left = Set(state.tags.map(\.tagId)).subtracting([tag.tagId])
        if left.isEmpty && state.query.trimmingCharacters(in: .whitespaces).isEmpty {
            router.pop()
        } else {
            router.push(.search(query: state.query, tagIds: left))
        }
    }

    /// Whether the results end with writing a tab for the song searched for (`SearchScreen.kt`'s `WriteTabRow`)
    private var canWriteTab: Bool {
        purpose == .search && !state.query.trimmingCharacters(in: .whitespaces).isEmpty
    }

    private var searchAllTypesButton: some View {
        Button { viewModel.onSearchAllTypes() } label: { Label(L.s("action_search_all_types"), systemImage: "magnifyingglass") }
    }

    private var writeTabButton: some View {
        Button {
            router.push(.createTab(importUri: nil, songQuery: state.query))
        } label: {
            Label(L.s("action_write_tab_for", state.query.trimmingCharacters(in: .whitespaces)), systemImage: "square.and.pencil")
        }
    }

    @ViewBuilder private var emptyState: some View {
        if state.isTagSearch {
            if state.taggedTabs.isEmpty && state.loadingState == .success {
                ContentUnavailableView(L.s("message_no_tagged_songs"), systemImage: "tag")
            }
        } else if state.results.isEmpty {
            if let error = L.error(state.loadingState) {
                ContentUnavailableView {
                    Label(L.s("error"), systemImage: "wifi.exclamationmark")
                } description: {
                    Text(error)
                } actions: {
                    Button(L.s("generic_action_try_again")) { viewModel.onRetry() }
                }
            } else if state.loadingState == .loading {
                ProgressView()
            } else {
                ContentUnavailableView {
                    Label(L.s("message_no_search_results"), systemImage: "magnifyingglass")
                } actions: {
                    if state.canSearchAllTypes { searchAllTypesButton }
                    if canWriteTab { writeTabButton }
                }
            }
        }
    }

    private var title: String {
        switch purpose {
        case .search: state.query.isEmpty ? L.s("app_action_description_search") : state.query
        case .artist: state.results.first?.song.artistName ?? ""
        }
    }

    private func open(_ result: SongSearchResult) {
        router.push(.songVersion(songId: result.song.songId, type: result.firstType))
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
        .contentShape(.hoverEffect, Capsule())
        .hoverEffect()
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
                        SongRow(tab: version, showVersion: true, hasNewResponse: state.newResponseTabIds.contains(version.tabId))
                            .tabMenu(version)
                        if !version.versionDescription.isEmpty {
                            Text(version.versionDescription)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(2)
                        }
                    }
                }
                .highlightedWhenOpen(.tab(tabId: version.tabId))
            }
        }
        .readableWidth(listMaxWidth)
        .listStyle(.plain)
        .overlay {
            // after an error, versions already on the device are still listed
            if state.versions.isEmpty {
                if let error = L.error(state.loadingState) {
                    ContentUnavailableView {
                        Label(L.s("error"), systemImage: "wifi.exclamationmark")
                    } description: {
                        Text(error)
                    } actions: {
                        Button(L.s("generic_action_try_again")) { viewModel.onRetry() }
                    }
                } else if state.loadingState == .success {
                    ContentUnavailableView(L.s("message_no_search_results"), systemImage: "magnifyingglass")
                } else {
                    ProgressView()
                }
            }
        }
        .navigationTitle(state.songName)
        .navigationBarTitleDisplayMode(.inline)
        .tabSearch(viewModel.tabSearchBarViewModel) { router.push(.search(query: $0, tagIds: $1)) }
    }
}
