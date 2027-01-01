import SharedStubs
import SwiftUI

extension ReviewOutcome {
    /// What moderators decided, e.g. "Your fix was approved" (`ReviewOutcomeLabel.kt`)
    var title: String {
        switch self {
        case .tabApproved: L.s("title_tab_approved")
        case .tabDeclined: L.s("label_tab_not_approved")
        case .fixApproved: L.s("title_fix_approved")
        case .fixDeclined: L.s("title_fix_not_approved")
        }
    }

    /// What it means for the user: the moderators' `reason` for declining, or what an approval changed
    func message(reason: String) -> String {
        switch self {
        case .tabApproved: L.s("message_tab_approved")
        case .fixApproved: L.s("message_fix_approved")
        case .tabDeclined, .fixDeclined: reason.isEmpty ? L.s("message_declined_without_reason") : reason
        }
    }
}

extension SharedStubs.Tab {
    /// Says that the tab is private, under review or declined; nil for any other tab (`TabStatusChip.kt`)
    var reviewStatus: Label<Text, Image>? {
        switch status {
        case Self.statusPrivate: Label(L.s("label_private_tab"), systemImage: "lock")
        case Self.statusPending: Label(L.s("label_tab_under_review"), systemImage: "hourglass")
        case Self.statusRejected: Label(L.s("label_tab_not_approved"), systemImage: "info.circle")
        default: nil
        }
    }
}

/// The icon on a tab in a list that moderators answered about, until the user has seen the answer
struct NewReviewResponseIcon: View {
    static let systemImage = "envelope.badge"

    var body: some View {
        Image(systemName: Self.systemImage)
            .foregroundStyle(.tint)
            .accessibilityLabel(L.s("label_new_review_response"))
    }
}

/// What moderators answered about the tab or the user's fix to it, with what the user can do next (`ReviewResponseCard.kt`)
struct ReviewResponseCard: View {
    let card: ReviewCardUiState
    /// The tab is being made private
    let isBusy: Bool
    let viewModel: any TabViewModeling
    /// Opens the declined tab or fix in the editor
    let onResubmit: () -> Void
    /// The tab is shown with the declined fix, which the card then says
    var showsOwnFix = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(card.outcome.title, systemImage: card.outcome.isApproved ? "checkmark.circle.fill" : "info.circle.fill")
                .font(.headline)
            Text(card.outcome.message(reason: card.reason))
                .font(.subheadline)
                .fixedSize(horizontal: false, vertical: true)
            if showsOwnFix {
                Text(L.s("message_own_fix_declined"))
                    .font(.subheadline)
                    .fixedSize(horizontal: false, vertical: true)
            }
            // one above the other at text sizes where they don't fit side by side
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) { actions }
                VStack(alignment: .leading, spacing: 8) { actions }
            }
            .disabled(isBusy)
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(card.outcome.isApproved ? Color.green.opacity(0.15) : Color.accentColor.opacity(0.15), in: RoundedRectangle(cornerRadius: 12))
        .onChange(of: card, initial: true) { viewModel.onReviewCardShown() }
    }

    @ViewBuilder
    private var actions: some View {
        if card.outcome.isApproved {
            Button(L.s("generic_action_close")) { viewModel.onDismissReviewCard() }
                .buttonStyle(.bordered)
        } else {
            Button(L.s("action_edit_and_resubmit"), action: onResubmit)
                .buttonStyle(.tintProminent)
            if card.outcome == .tabDeclined {
                Button(L.s("action_keep_tab_private")) { viewModel.onCancelReview() }
                    .buttonStyle(.bordered)
            } else {
                DiscardFixButton { viewModel.onDiscardDeclinedFix() }
            }
        }
    }
}

/// Discards a declined fix, after asking in a question that points at the button
private struct DiscardFixButton: View {
    let onDiscard: () -> Void
    @State private var isConfirming = false

    var body: some View {
        Button(L.s("action_discard_fix")) { isConfirming = true }
            .buttonStyle(.bordered)
            .confirmationDialog(L.s("title_discard_fix"), isPresented: $isConfirming, titleVisibility: .visible) {
                Button(L.s("action_discard_fix"), role: .destructive, action: onDiscard)
            } message: {
                Text(L.s("message_discard_fix"))
            }
    }
}

/// What moderators answered about each of the user's tabs and fixes, each opening its tab (`ReviewResponsesScreen.kt`)
struct ReviewResponsesScreen: View {
    let viewModel: any ReviewResponsesViewModeling
    @Environment(Router.self) private var router

    private var state: ReviewResponsesUiState { viewModel.state }

    var body: some View {
        List(state.responses) { response in
            // a button rather than a link, which would open the tab inside the settings
            Button { router.push(.tab(tabId: response.tabId)) } label: {
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(response.outcome.title).font(.caption).foregroundStyle(Color.secondary)
                        Text("\(response.songName) · \(response.artistName)").font(.headline).foregroundStyle(Color.primary)
                        Text(response.outcome.message(reason: response.reason)).font(.subheadline).foregroundStyle(Color.secondary)
                    }
                    Spacer(minLength: 8)
                    if !response.isRead { NewReviewResponseIcon() }
                }
                .accessibilityElement(children: .combine)
            }
        }
        .overlay {
            if state.responses.isEmpty && !state.isLoading {
                ContentUnavailableView(L.s("message_no_review_responses"), systemImage: "envelope.open")
            }
        }
        .navigationTitle(L.s("title_review_responses"))
        .navigationBarTitleDisplayMode(.inline)
    }
}
