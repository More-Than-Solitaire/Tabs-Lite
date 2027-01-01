import SharedStubs
import SwiftUI

/// What a search results screen is for: the two Android routes that show `SearchViewModel` results
enum SearchPurpose: Hashable {
    /// `SearchRoute`: opening a song's versions
    case search
    /// `ArtistSongsRoute`: every song by an artist, whose `name` is empty if a link opened it
    case artist(name: String)
}

/// The searches made last, newest first, which the Search tab lists. Kept on this device, a line each.
enum RecentSearches {
    /// Where they are in the user defaults
    static let key = "recentSearches"
    /// How many are kept
    static let most = 10

    /// `stored` with `query` first, and without what's then too much
    static func adding(_ query: String, to stored: String) -> String {
        let others = list(stored).filter { $0.caseInsensitiveCompare(query) != .orderedSame }
        return ([query] + others).prefix(most).joined(separator: "\n")
    }

    /// The searches in `stored`
    static func list(_ stored: String) -> [String] { stored.split(separator: "\n").map(String.init) }
}

/// The Search tab's first screen: the search field, with its suggestions while the user types, and the searches made last
struct SearchHomeScreen: View {
    let viewModel: any HomeViewModeling
    @Environment(Router.self) private var router
    @AppStorage(RecentSearches.key) private var recentSearches = ""

    var body: some View {
        Group {
            if recentSearches.isEmpty { introduction } else { recents }
        }
        .navigationTitle(L.s("app_action_description_search"))
        // on a phone the system puts the field in the tab bar; beside a tab on an iPad it would only be an icon
        .tabSearch(viewModel.tabSearchBarViewModel, placement: router.isSplit ? .navigationBarDrawer(displayMode: .always) : .automatic) { router.push(.results(of: $0)) }
        .toolbar { ToolbarItem(placement: .topBarLeading) { SettingsButton() } }
    }

    /// What the tab is for, until something was searched for
    private var introduction: some View {
        ContentUnavailableView {
            Label(L.s("ios_search_title"), systemImage: "magnifyingglass")
        } description: {
            Text(L.s("ios_search_description"))
        } actions: {
            createButton
        }
    }

    /// The searches made last, to make again, and a button that forgets them
    private var recents: some View {
        let queries = RecentSearches.list(recentSearches)
        return List {
            Section {
                ForEach(queries, id: \.self) { query in
                    Button { router.push(.results(of: SearchDefinition(query: query))) } label: { ActionRowLabel(query, systemImage: "clock") }
                }
                .onDelete { deleted in
                    var left = queries
                    left.remove(atOffsets: deleted)
                    recentSearches = left.joined(separator: "\n")
                }
            } header: {
                HStack {
                    Text(L.s("ios_recent_searches"))
                    Spacer()
                    Button(L.s("generic_action_clear")) { recentSearches = "" }
                        .font(.subheadline)
                        .accessibilityLabel(L.s("ios_recent_searches_clear"))
                }
                .textCase(nil)
            }
            Section { createButton }
        }
        .readableWidth(listMaxWidth)
    }

    private var createButton: some View {
        Button(L.s("menu_action_create_tab")) { router.push(.createTab(importUri: nil)) }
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
    @AppStorage(RecentSearches.key) private var recentSearches = ""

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
        .onChange(of: state.loadingState, initial: true) { _, loading in if loading == .success { rememberSearch() } }
        .onChange(of: state.results.map(\.id)) { loadMoreIfAtEnd() }
        .onChange(of: state.localResults.map(\.id)) { loadMoreIfAtEnd() }
    }

    /// Adds what was searched for to the Search tab's list, unless the user doesn't want a history kept
    private func rememberSearch() {
        let query = state.query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard purpose == .search, state.saved == nil, !state.isLocal, state.keepPlayHistory, !query.isEmpty else { return }
        recentSearches = RecentSearches.adding(query, to: recentSearches)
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
                .listRowInsets(EdgeInsets())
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
                Button(L.s("saved_search_update")) { viewModel.updateSaved() }.buttonStyle(.tintProminent)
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
                    Label(L.s("ios_search_failed_title"), systemImage: "wifi.exclamationmark")
                } description: {
                    Text(error)
                } actions: {
                    Button(L.s("generic_action_try_again")) { viewModel.onRetry() }
                }
            } else if state.loadingState == .loading {
                ProgressView()
            } else {
                ContentUnavailableView {
                    Label(L.s("ios_no_results_title"), systemImage: "magnifyingglass")
                } description: {
                    Text(L.s("ios_no_results_message"))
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
                .contentShape(.hoverEffect, Capsule())
                .hoverEffect()
                // the capsule is smaller than what a finger needs, so the room above and below it takes taps too
                .frame(minHeight: 44)
                .contentShape(.interaction, Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isOn ? .isSelected : [])
    }
}

/// Every version of one song, one kind of tab at a time (`SongVersionScreen.kt`)
struct SongVersionScreen: View {
    let viewModel: any SongVersionViewModeling
    @Environment(Router.self) private var router

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    private var state: SongVersionUiState { viewModel.state }

    var body: some View {
        List {
            if state.typeCounts.count > 1, let selected = state.selectedType {
                // more names with their counts than this are cut off in segments on a phone, as are large letters
                if state.typeCounts.count > 3 || dynamicTypeSize.isAccessibilitySize {
                    typePicker(selected).pickerStyle(.menu)
                } else {
                    typePicker(selected).pickerStyle(.segmented).listRowSeparator(.hidden)
                }
            }
            ForEach(state.versions) { version in
                NavigationLink(value: Route.tab(tabId: version.tabId)) {
                    VersionRow(version: version, hasNewResponse: state.newResponseTabIds.contains(version.tabId)).tabMenu(version)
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
                        Label(L.s("ios_search_failed_title"), systemImage: "wifi.exclamationmark")
                    } description: {
                        Text(error)
                    } actions: {
                        Button(L.s("generic_action_try_again")) { viewModel.onRetry() }
                    }
                } else if state.loadingState == .success {
                    ContentUnavailableView(L.s("ios_no_results_title"), systemImage: "magnifyingglass", description: Text(L.s("ios_no_results_message")))
                } else {
                    ProgressView()
                }
            }
        }
        .navigationTitle(state.songName)
        .navigationBarTitleDisplayMode(.inline)
        .tabSearch(viewModel.tabSearchBarViewModel) { router.push(.results(of: $0)) }
    }

    /// Which kind of tab is listed, each with how many the song has
    private func typePicker(_ selected: TabType) -> some View {
        Picker(L.s("ios_tab_type"), selection: Binding(get: { selected }, set: { viewModel.onTypeSelected(type: $0) })) {
            ForEach(TabType.allCases.filter { state.typeCounts[$0] != nil }, id: \.self) { type in
                Text(L.s("song_versions_type_tab", type.label, state.typeCounts[type] ?? 0)).tag(type)
            }
        }
    }
}

/// One version of a song: its number and part, what sets it apart, and its rating (`SongVersionListItem`). The screen's title has the song's name.
private struct VersionRow: View {
    let version: Tab
    /// Moderators answered about it, and the user hasn't seen that yet
    let hasNewResponse: Bool
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    /// "Version 2 · Intro", with the instrument of chords that aren't for guitar, which are numbered separately; their kind already says ukulele
    private var title: String {
        [version.tabType == .ukulele ? L.s("tab_version_number", version.version) : version.versionMenuTitle, version.part].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    /// Whichever of its capo, key and difficulty it has
    private var details: String {
        [version.capo > 0 ? L.s("song_version_capo", version.capo) : "", version.tonalityName, version.difficultyLabel]
            .filter { !$0.isEmpty }.joined(separator: " · ")
    }

    var body: some View {
        // at the accessibility sizes there's no room for the stars beside the text
        let layout = dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 12))
        layout {
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.headline)
                if !details.isEmpty { Text(details).font(.subheadline).foregroundStyle(.secondary) }
                if !version.versionDescription.isEmpty {
                    Text(version.versionDescription).font(.caption).foregroundStyle(.secondary).lineLimit(2)
                }
                if let status = version.reviewStatus { status.labelStyle(CompactLabelStyle()).font(.caption).foregroundStyle(.secondary) }
            }
            if !dynamicTypeSize.isAccessibilitySize { Spacer(minLength: 8) }
            if hasNewResponse { NewReviewResponseIcon() }
            RatingStars(rating: version.rating, votes: version.votes)
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}
