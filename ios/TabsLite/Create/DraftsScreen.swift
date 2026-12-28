import SharedStubs
import SwiftUI

extension DraftKind {
    /// What a draft of this kind will be, e.g. "New version" (`DraftDetails.kt`)
    var label: String {
        switch self {
        case .newTab: L.s("draft_kind_new_tab")
        case .newVersion: L.s("title_new_version")
        case .fix: L.s("draft_kind_fix")
        case .ownTab: L.s("draft_kind_own_tab")
        }
    }
}

extension DraftSummary {
    /// The icon of drafts, in lists and on the buttons that open them
    static let systemImage = "pencil.and.list.clipboard"

    /// How long ago the draft was last edited (e.g. "yesterday"), or nil if that isn't known
    var editedAgo: String? {
        guard let editedAt else { return nil }
        // seconds would count up while the list is open
        return Date().timeIntervalSince(editedAt) < 60 ? L.s("time_just_now") : editedAt.formatted(.relative(presentation: .named))
    }

    /// The song and artist, or what stands for them while there are none
    var title: String {
        if !songName.isEmpty { return [songName, artistName].filter { !$0.isEmpty }.joined(separator: " · ") }
        if songId == nil { return L.s("draft_no_song") }
        // its name hadn't loaded when it was saved
        return firstLine.isEmpty ? kind.label : firstLine
    }
}

/// The user's unfinished tabs on this device, last edited first, each opening the editor where they left off (`DraftsScreen.kt`)
struct DraftsScreen: View {
    let viewModel: any DraftsViewModeling
    @Environment(Router.self) private var router

    private var state: DraftsUiState { viewModel.state }

    var body: some View {
        List(state.drafts) { draft in
            HStack(spacing: 12) {
                // a button rather than a link, which would open the editor inside the settings
                Button { router.openDraft(draft) } label: { details(draft) }
                    .buttonStyle(.plain)
                Button(role: .destructive) { delete(draft) } label: { Image(systemName: "trash") }
                    .buttonStyle(.borderless)
                    .accessibilityLabel(L.s("action_delete_draft", draft.title))
            }
            .swipeActions {
                Button(L.s("generic_action_delete"), systemImage: "trash", role: .destructive) { delete(draft) }
            }
        }
        .overlay {
            if state.drafts.isEmpty && !state.isLoading {
                ContentUnavailableView(L.s("message_no_drafts"), systemImage: DraftSummary.systemImage)
            }
        }
        .navigationTitle(L.s("title_drafts"))
        .navigationBarTitleDisplayMode(.inline)
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown) { viewModel.onUserMessageAction(action: $0) }
    }

    private func delete(_ draft: DraftSummary) {
        withAnimation { viewModel.delete(editor: draft.editor) }
    }

    private func details(_ draft: DraftSummary) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(draft.title).font(.headline)
            if draft.songId == nil && draft.songName.isEmpty && !draft.firstLine.isEmpty {
                Text(draft.firstLine).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
            }
            Text([draft.kind.label, draft.editedAgo].compactMap { $0 }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
    }
}
