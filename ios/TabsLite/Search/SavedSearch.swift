import SharedStubs
import SwiftUI

extension Recent {
    /// The name of the filter
    var label: String {
        switch self {
        case .opened: L.s("filter_recent_opened")
        case .played: L.s("filter_recent_played")
        }
    }

    /// The songs it finds
    fileprivate var description: String {
        switch self {
        case .opened: L.s("search_opened_songs")
        case .played: L.s("search_played_songs")
        }
    }
}

extension L {
    /// What "Recently played" is called until the user renames it, and `name` otherwise
    static func savedSearchName(_ name: String?) -> String { name ?? s("saved_search_recently_played") }

    /// What a saved search looks for in a few words, like "oasis · Chords"
    static func searchDescription(_ details: SavedSearchDetails) -> String {
        let definition = details.definition
        var parts: [String] = []
        let query = definition.query.trimmingCharacters(in: .whitespaces)
        if !query.isEmpty { parts.append(query) }
        if let recent = definition.recent { parts.append(recent.description) }
        parts += details.tagNames
        parts += TabType.allCases.filter { definition.kinds?.contains($0) == true }.map(\.label)
        return parts.joined(separator: " · ")
    }

    /// When a song was opened or played: how long ago, or its date after a week
    static func recentTime(_ date: Date, _ recent: Recent) -> String {
        let now = Date()
        // never "in 0 seconds" or "3 seconds ago"
        let shown = min(date, now.addingTimeInterval(-60))
        let time = now.timeIntervalSince(shown) < 7 * 24 * 3600
            ? shown.formatted(.relative(presentation: .numeric))
            : shown.formatted(date: .abbreviated, time: .omitted)
        return s(recent == .played ? "song_played_at" : "song_opened_at", time)
    }
}

extension L {
    /// When a favorite was last played, or that there's no record of it and when it was added (in ms since the epoch)
    static func lastPlayed(_ playedAt: Date?, addedAt: Int64) -> String {
        if let playedAt { return s("song_last_played", longAgo(playedAt)) }
        // a favorite from before the app stored when it was added
        guard addedAt > 0 else { return s("song_no_plays") }
        return s("song_no_plays_added", longAgo(Date(timeIntervalSince1970: Double(addedAt) / 1000)))
    }

    /// How many times a favorite was played, as far as the play history goes back, or that there's no record of it
    static func timesPlayed(_ count: Int) -> String {
        count > 0 ? plural("song_times_played", count) : s("song_no_plays")
    }

    /// How long ago `date` was, as "2 hours ago" or "3 months ago", and never "in 0 seconds"
    private static func longAgo(_ date: Date) -> String {
        min(date, Date().addingTimeInterval(-60)).formatted(.relative(presentation: .numeric))
    }
}

/// A saved search in the list of playlists, with what it looks for under its name (`SavedSearchListItem`)
struct SavedSearchRow: View {
    let details: SavedSearchDetails

    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text(L.savedSearchName(details.name)).font(.headline)
                Text(L.searchDescription(details)).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
            }
            Spacer(minLength: 8)
            Image(systemName: "text.magnifyingglass")
                .foregroundStyle(.tint)
                .accessibilityLabel(L.s("saved_search_label"))
        }
        .accessibilityElement(children: .combine)
    }
}

/// Saving a search, and the menu, questions and explanation of a saved one (`SavedSearchHeader` and its dialogs)
struct SavedSearchModifier: ViewModifier {
    let viewModel: any SearchViewModeling
    /// Whether to ask what to call the search that's shown, to save it
    @Binding var isNaming: Bool
    @Environment(Router.self) private var router
    @State private var name = ""
    @State private var isRenaming = false
    @State private var isDeleting = false
    @State private var isExplaining = false
    @State private var isClearing = false
    @State private var isSendingFeedback = false

    private var state: SearchUiState { viewModel.state }

    func body(content: Content) -> some View {
        content
            .toolbar {
                if let saved = state.saved {
                    ToolbarItem(placement: .topBarTrailing) { menu(saved) }
                }
            }
            .alert(L.s("search_save_title"), isPresented: $isNaming) { nameField(confirm: L.s("generic_action_save")) { viewModel.save(name: $0) } }
            .alert(L.s("saved_search_rename_title"), isPresented: $isRenaming) { nameField(confirm: L.s("action_rename")) { viewModel.renameSaved(name: $0) } }
            .onChange(of: isNaming) { _, naming in if naming { name = suggestedName } }
            .modifier(SavedSearchDialogs(viewModel: viewModel, isDeleting: $isDeleting, isExplaining: $isExplaining, isClearing: $isClearing))
            .sheet(isPresented: $isSendingFeedback) {
                FeedbackSheet(title: L.s("feedback_title")) { viewModel.sendFeedback(message: $0, email: $1) }
            }
            .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown)
            .onChange(of: state.isDeleted, initial: true) { _, deleted in if deleted { router.pop() } }
    }

    private func menu(_ saved: SavedSearchUiState) -> some View {
        Menu {
            Button(L.s("action_rename"), systemImage: "pencil") {
                name = L.savedSearchName(saved.name)
                isRenaming = true
            }
            if state.recent != nil {
                Toggle(L.s("play_history_title"), isOn: Binding(get: { state.keepPlayHistory }, set: { keep in
                    viewModel.setKeepPlayHistory(keep: keep)
                    // turning it off asks whether to forget what's remembered too
                    if !keep { isClearing = true }
                }))
                Button(L.s("play_history_clear"), systemImage: "clock.arrow.circlepath") { isClearing = true }
            }
            Button(L.s("saved_searches_about"), systemImage: "questionmark.circle") { isExplaining = true }
            Button(L.s("menu_action_send_feedback"), systemImage: "envelope") { isSendingFeedback = true }
            Button(L.s("generic_action_delete"), systemImage: "trash", role: .destructive) { isDeleting = true }
        } label: {
            Label(L.s("playlist_menu_more"), systemImage: "ellipsis.circle")
        }
    }

    /// The field for a search's name, with the alert's buttons; `onConfirm` only gets a name with something in it
    @ViewBuilder private func nameField(confirm: String, onConfirm: @escaping (String) -> Void) -> some View {
        TextField(L.s("saved_search_name"), text: Binding(get: { name }, set: { name = String($0.prefix(SavedSearchDetails.maxNameLength)) }))
        Button(L.s("generic_action_cancel"), role: .cancel) {}
        Button(confirm) { onConfirm(name) }.disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
    }

    /// What was typed, or else what the filters look for
    private var suggestedName: String {
        let details = SavedSearchDetails(
            id: 0, name: nil, definition: SearchDefinition(query: state.query, recent: state.recent), tagNames: state.tags.map(\.name)
        )
        return String(L.searchDescription(details).prefix(SavedSearchDetails.maxNameLength))
    }
}

/// The questions before deleting a saved search or the play history, and what saved searches are
private struct SavedSearchDialogs: ViewModifier {
    let viewModel: any SearchViewModeling
    @Binding var isDeleting: Bool
    @Binding var isExplaining: Bool
    @Binding var isClearing: Bool

    func body(content: Content) -> some View {
        content
            .alert(L.s("saved_search_delete_confirm_title"), isPresented: $isDeleting) {
                Button(L.s("generic_action_delete"), role: .destructive) { viewModel.deleteSaved() }
                Button(L.s("generic_action_cancel"), role: .cancel) {}
            } message: {
                Text(L.s("saved_search_delete_confirm_message"))
            }
            .alert(L.s("play_history_clear_confirm_title"), isPresented: $isClearing) {
                Button(L.s("generic_action_clear"), role: .destructive) { viewModel.clearPlayHistory() }
                Button(L.s("play_history_keep"), role: .cancel) {}
            } message: {
                Text(L.s("play_history_clear_confirm_message"))
            }
            .alert(L.s("saved_searches_title"), isPresented: Binding(
                get: { isExplaining || viewModel.state.explainSavedSearches },
                set: { shown in
                    guard !shown else { return }
                    isExplaining = false
                    viewModel.onSavedSearchesExplained()
                }
            )) {
                Button(L.s("generic_action_ok")) {}
            } message: {
                Text(L.s("saved_searches_explanation"))
            }
    }
}
