import SharedStubs
import SwiftUI

/// What a search results screen is for: the two Android routes that show `SearchViewModel` results
enum SearchPurpose: Hashable {
    /// `SearchRoute`: opening a song's versions
    case search
    /// `ArtistSongsRoute`: every song by an artist, whose `name` is empty if a link opened it
    case artist(name: String)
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
        .tabSearch(viewModel.tabSearchBarViewModel, placement: router.isSplit ? .navigationBarDrawer(displayMode: .always) : .automatic) { router.push(.results(of: $0)) }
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
    /// Asking what to call this search, to save it
    @State private var isNaming = false

    private var state: SearchUiState { viewModel.state }

    var body: some View {
        List {
            filters
            if state.isLocal { localResults }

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
        .tabSearch(viewModel.tabSearchBarViewModel) { definition in
            if viewModel.isThisArtist(definition: definition) {
                viewModel.searchArtistAgain()
            } else if state.saved != nil {
                // a saved search stays open, to save what it now looks for
                viewModel.changeTo(definition: definition)
            } else {
                router.push(.results(of: definition))
            }
        }
        .modifier(SavedSearchModifier(viewModel: viewModel, isNaming: $isNaming))
        // a page can add no rows (all of another type) or the last row can already be on screen, so its onAppear
        // doesn't run again: check again whenever the results or loading change (`SearchScreen.kt` does too)
        .onChange(of: state.loadingState) { loadMoreIfAtEnd() }
        .onChange(of: state.results.map(\.id)) { loadMoreIfAtEnd() }
        .onChange(of: state.localResults.map(\.id)) { loadMoreIfAtEnd() }
    }

    private func loadMoreIfAtEnd() { viewModel.loadMore(ifAtEndOf: visibleIds) }

    /// What the results are filtered by, which can be changed here, and saving that
    @ViewBuilder private var filters: some View {
        Section {
            if state.selectedTypes != nil || state.isLocal {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) { chips }
                        .padding(.horizontal)
                }
                .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
            }
            if state.canSave { saveButtons }
            if state.saved?.hasMissingTag == true, !state.hasNothingToFind {
                Text(L.s("saved_search_missing_tag")).font(.subheadline).foregroundStyle(.secondary)
            }
            if state.recent != nil, !state.keepPlayHistory {
                HStack {
                    Text(L.s("play_history_off")).font(.subheadline).foregroundStyle(.secondary)
                    Spacer()
                    Button(L.s("play_history_turn_on")) { viewModel.setKeepPlayHistory(keep: true) }.buttonStyle(.borderless)
                }
            }
        }
    }

    @ViewBuilder private var chips: some View {
        if let recent = state.recent { removableChip(recent.label, onRemove: viewModel.onRecentRemoved) }
        ForEach(state.tags) { tag in removableChip(tag.name, tagColor: tag.color) { viewModel.onTagRemoved(tagId: tag.tagId) } }
        if let selected = state.selectedTypes {
            ForEach(TabType.allCases, id: \.self) { type in
                TypeChip(type: type, isOn: selected.contains(type)) { viewModel.onTypeToggled(type: type) }
            }
        }
    }

    /// Something this device's songs are filtered by, in `tagColor` if it's a tag, which a tap takes away; goes back if nothing would be left to search for
    private func removableChip(_ name: String, tagColor: String? = nil, onRemove: @escaping () -> Void) -> some View {
        Button {
            let count = state.tags.count + (state.recent == nil ? 0 : 1)
            if count == 1, state.saved == nil, state.query.trimmingCharacters(in: .whitespaces).isEmpty { router.pop() } else { onRemove() }
        } label: {
            FilterRowLabel(text: name, systemImage: "xmark", isActive: true, tagColor: tagColor)
        }
        // each chip is its own: in a list, a plain row would send a tap to all of them
        .buttonStyle(.borderless)
        .accessibilityLabel(L.s("action_remove_filter", name))
    }

    @ViewBuilder private var saveButtons: some View {
        if state.saved == nil {
            Button { isNaming = true } label: { Label(L.s("search_save"), systemImage: "bookmark") }
        } else {
            HStack(spacing: 16) {
                Button(L.s("saved_search_update")) { viewModel.updateSaved() }.buttonStyle(.borderedProminent)
                Button(L.s("saved_search_save_as_new")) { isNaming = true }.buttonStyle(.bordered)
            }
        }
    }

    /// This device's songs that match
    private var localResults: some View {
        Section {
            ForEach(state.localResults) { found in
                NavigationLink(value: Route.tab(tabId: found.tab.tabId)) { localRow(found) }
                    .highlightedWhenOpen(.tab(tabId: found.tab.tabId))
                    .onAppear {
                        visibleIds.insert(found.id)
                        loadMoreIfAtEnd()
                    }
                    .onDisappear { visibleIds.remove(found.id) }
                    .swipeActions {
                        if state.recent != nil {
                            Button(L.s("play_history_remove_song"), systemImage: "clock.badge.xmark") { viewModel.removeFromHistory(tab: found.tab) }
                        }
                    }
            }
        } footer: {
            if state.canSearchAllTypes, !state.localResults.isEmpty { searchAllTypesButton.padding(.top, 8) }
        }
    }

    private func localRow(_ found: FoundTab) -> some View {
        SongRow(tab: found.tab, detail: found.at.flatMap { at in state.recent.map { L.recentTime(at, $0) } })
            .tabMenu(found.tab) {
                if state.recent != nil {
                    Button(L.s("play_history_remove_song"), systemImage: "clock.badge.xmark") { viewModel.removeFromHistory(tab: found.tab) }
                }
            }
    }

    /// Whether the results end with writing a tab for the song searched for (`SearchScreen.kt`'s `WriteTabRow`)
    private var canWriteTab: Bool {
        purpose == .search && !state.isLocal && !state.query.trimmingCharacters(in: .whitespaces).isEmpty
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
        if state.hasNothingToFind {
            ContentUnavailableView(L.s("saved_search_nothing_left"), systemImage: "tag.slash")
        } else if state.isLocal {
            if state.localResults.isEmpty && state.loadingState == .success { noLocalResults }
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

    /// Why none of this device's songs are shown
    @ViewBuilder private var noLocalResults: some View {
        let isWholeHistory = state.recent != nil && state.query.trimmingCharacters(in: .whitespaces).isEmpty && state.tags.isEmpty && !state.canSearchAllTypes
        let message = switch state.recent {
        case .played? where isWholeHistory: L.s("message_no_played_songs")
        case .opened? where isWholeHistory: L.s("message_no_opened_songs")
        case nil: L.s("message_no_tagged_songs")
        default: L.s("message_no_recent_songs")
        }
        // with the history off, the row above already says why
        if !isWholeHistory || state.keepPlayHistory {
            ContentUnavailableView {
                Label(message, systemImage: state.recent == nil ? "tag" : "clock")
            } actions: {
                if state.canSearchAllTypes { searchAllTypesButton }
            }
        }
    }

    private var title: String {
        if let saved = state.saved { return L.savedSearchName(saved.name) }
        return switch purpose {
        case .search: state.query.isEmpty ? (state.recent?.label ?? L.s("app_action_description_search")) : state.query
        case .artist(let name): state.results.first?.song.artistName ?? (name.isEmpty ? L.s("search_text_artist") : name)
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
        .tabSearch(viewModel.tabSearchBarViewModel) { router.push(.results(of: $0)) }
    }
}
