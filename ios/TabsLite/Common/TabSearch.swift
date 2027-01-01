import SharedStubs
import SwiftUI

/// The search field with suggestions (`TabsSearchBar.kt`): downloaded songs open straight away, suggested
/// searches fill the field, and submitting opens search results
struct TabSearchModifier: ViewModifier {
    let viewModel: any TabSearchBarViewModeling
    let placement: SearchFieldPlacement
    let onSearch: (SearchDefinition) -> Void
    @State private var managingTags = false
    @Environment(Router.self) private var router
    /// Whether the search field is active (focused), so ⌘F can activate it
    @State private var searching = false
    /// Whether this screen is the one showing: the other tabs' screens stay alive and mustn't take ⌘F
    @State private var showing = false

    func body(content: Content) -> some View {
        content
            .searchable(
                text: Binding(get: { viewModel.query }, set: { viewModel.onQueryChange(newQuery: $0) }),
                isPresented: $searching,
                placement: placement,
                prompt: L.s("ios_search_prompt")
            )
            .onAppear {
                showing = true
                takeSearchRequest()
            }
            .onDisappear { showing = false }
            .onChange(of: searching) { _, open in if open { viewModel.onOpened() } }
            .onChange(of: router.searchRequested) { _, _ in takeSearchRequest() }
            .searchSuggestions {
                filterRow
                if definition.isLocal {
                    // the keyboard's search key does nothing in an empty field
                    Button(L.s("app_action_description_search"), systemImage: "magnifyingglass", action: search)
                }
                ForEach(viewModel.suggestions.tabs) { suggestion in
                    Button {
                        // from one of the user's playlists it opens with the playlist's other songs, as on Android
                        if let entryId = suggestion.entryId, suggestion.isInUserPlaylist {
                            router.push(.playlistEntry(entryId: entryId))
                        } else {
                            router.push(.tab(tabId: suggestion.tab.tabId))
                        }
                    } label: {
                        Label {
                            VStack(alignment: .leading) {
                                Text(suggestion.tab.songName).foregroundStyle(Color.primary)
                                Text(suggestion.tab.artistName).font(.caption).foregroundStyle(Color.secondary)
                            }
                        } icon: {
                            Image(systemName: icon(of: suggestion))
                        }
                    }
                }
                ForEach(viewModel.suggestions.searches, id: \.self) { search in
                    Label(search.label, systemImage: "magnifyingglass")
                        .searchCompletion(search.query)
                }
            }
            .onSubmit(of: .search, search)
            .manageTagsSheet(isPresented: $managingTags)
    }

    /// The icon of where a suggested song is saved, the same as that tab's in the tab bar
    private func icon(of suggestion: TabSuggestion) -> String {
        switch suggestion.playlistId {
        case Playlist.favoritesPlaylistId: "heart"
        case Playlist.topTabsPlaylistId: "flame"
        default: suggestion.isInUserPlaylist ? "music.note.list" : "music.note"
        }
    }

    /// What searching now would look for
    private var definition: SearchDefinition {
        SearchDefinition(query: viewModel.query.trimmingCharacters(in: .whitespaces), tagIds: viewModel.tags.picked, recent: viewModel.recent)
    }

    private func search() {
        let definition = definition
        if !definition.isEmpty { onSearch(definition) }
    }

    /// The user's tags, the play history, the kinds of tab to look for, and buttons that type search syntax. Under the field rather than above the keyboard, which
    /// `searchable` has no place for.
    private var filterRow: some View {
        FilterRow(onTextButton: { button in
            viewModel.onTextButtonUsed(button: button)
            if FocusedTextField.type(button) { return }
            let end = viewModel.query.utf16.count
            viewModel.onQueryChange(newQuery: button.type(in: viewModel.query, selection: end..<end).text)
        }) {
            if !viewModel.tags.tags.isEmpty {
                FilterMenu(title: L.s("title_tags"), isActive: !viewModel.tags.picked.isEmpty) {
                    ForEach(viewModel.tags.tags) { item in
                        Toggle(isOn: Binding(get: { item.picked }, set: { _ in viewModel.onTagToggled(tagId: item.id) })) {
                            TagMenuLabel(title: L.s("filter_value_with_count", item.tag.name, item.songCount), color: item.tag.color)
                        }
                    }
                    ManageTagsButton { managingTags = true }
                }
            }
            if viewModel.hasPlayHistory || viewModel.recent != nil {
                FilterMenu(title: L.s("filter_recent"), isActive: viewModel.recent != nil) {
                    ForEach(Recent.allCases, id: \.self) { recent in
                        Toggle(recent.label, isOn: Binding(get: { viewModel.recent == recent }, set: { _ in viewModel.onRecentToggled(recent: recent) }))
                    }
                }
            }
            // a tag was put on one version, and one was played, so every kind of tab is found
            if !definition.isLocal {
                FilterMenu(title: L.s("filter_kind"), isActive: viewModel.kinds != TabType.defaultSearchTypes) {
                    ForEach(TabType.allCases, id: \.self) { kind in
                        Toggle(kind.label, isOn: Binding(get: { viewModel.kinds.contains(kind) }, set: { _ in viewModel.onKindToggled(kind: kind) }))
                    }
                }
            }
        }
        .listRowInsets(EdgeInsets())
    }

    private func takeSearchRequest() {
        guard showing, router.searchRequested else { return }
        router.searchRequested = false
        searching = true
    }
}

extension View {
    /// `placement`: always shown under the title, unless the screen is the Search tab's, where the system puts it
    func tabSearch(
        _ viewModel: any TabSearchBarViewModeling,
        placement: SearchFieldPlacement = .navigationBarDrawer(displayMode: .always),
        onSearch: @escaping (SearchDefinition) -> Void
    ) -> some View {
        modifier(TabSearchModifier(viewModel: viewModel, placement: placement, onSearch: onSearch))
    }
}
