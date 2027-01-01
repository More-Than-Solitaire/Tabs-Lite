import SharedStubs
import SwiftUI

/// What's above the song: its details, its place in review, and transposing it
struct TabDetails: View {
    let tab: SharedStubs.Tab
    let viewModel: any TabViewModeling
    /// Whether the share sheet can be opened
    let canShare: Bool
    @Binding var sheets: TabScreenSheets
    /// Whether the song's name is on the screen, rather than scrolled away
    @Binding var titleShown: Bool
    @Environment(Router.self) private var router

    private var state: TabUiState { viewModel.state }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            TabHeader(
                state: state,
                tab: tab,
                viewModel: viewModel,
                onArtist: { router.push(.artistSongs(artistId: tab.artistId, artistName: tab.artistName)) },
                onVersion: { router.swapToTab(tabId: $0.tabId) },
                onDraft: { router.openDraft($0) },
                onEditNote: { sheets.note = true },
                onEditTags: { sheets.tags = true },
                titleShown: $titleShown
            )
            if let card = state.reviewCard {
                ReviewResponseCard(
                    card: card,
                    isBusy: state.isChangingStatus,
                    viewModel: viewModel,
                    onResubmit: {
                        router.push(.createTabContent(songId: tab.songId, tabId: nil, editTabId: tab.tabId, importUri: nil, editOwn: card.outcome == .tabDeclined))
                    },
                    showsOwnFix: state.ownFix == .declined
                )
            } else if state.isOwnTab, tab.status == SharedStubs.Tab.statusRejected, let status = tab.reviewStatus {
                status.font(.footnote.weight(.medium)).foregroundStyle(.secondary)
            }
            if state.ownFix == .pending {
                Label(L.s(state.isReviewSlow ? "message_own_fix_slow_review" : "message_own_fix_pending"), systemImage: "info.circle")
                    .font(.footnote).foregroundStyle(.secondary)
            } else if state.isReviewSlow {
                Label(L.s("message_own_tab_slow_review"), systemImage: "info.circle").font(.footnote).foregroundStyle(.secondary)
            }
            TabStatusRow(tab: tab, state: state, viewModel: viewModel)
            if state.offersPrivateSharing && tab.isSharedWithOthers {
                // how many people a private tab is shared with, besides its author (TabStatusRow.kt)
                Button { sheets.share = true } label: {
                    Label(L.plural("label_shared_with_count", tab.readers.count - 1), systemImage: "person.2.fill")
                        .font(.footnote.weight(.medium))
                }
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
                .disabled(!canShare)
            }
            if state.showsChords {
                TransposeBar(state: state, viewModel: viewModel) { viewModel.onSimplifyOpened(); sheets.simplify = true }
            }
            Divider()
        }
    }
}
