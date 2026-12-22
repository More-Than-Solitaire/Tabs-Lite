import SharedStubs
import SwiftUI

/// The search field with suggestions (`TabsSearchBar.kt`): downloaded songs open straight away, suggested
/// searches fill the field, and submitting opens search results
struct TabSearchModifier: ViewModifier {
    let viewModel: any TabSearchBarViewModeling
    let placement: SearchFieldPlacement
    let onSearch: (String) -> Void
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
                ForEach(viewModel.suggestions.tabs) { suggestion in
                    Button {
                        if let entryId = suggestion.entryId {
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
                            Image(systemName: suggestion.entryId == nil ? "music.note" : "heart")
                        }
                    }
                }
                ForEach(viewModel.suggestions.searches, id: \.self) { search in
                    Label(search, systemImage: "magnifyingglass")
                        .searchCompletion(search)
                }
            }
            .onSubmit(of: .search) {
                let query = viewModel.query.trimmingCharacters(in: .whitespaces)
                if !query.isEmpty { onSearch(query) }
            }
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
        onSearch: @escaping (String) -> Void
    ) -> some View {
        modifier(TabSearchModifier(viewModel: viewModel, placement: placement, onSearch: onSearch))
    }
}
