import SharedStubs
import SwiftUI

/// Says that the tab is private, or the user's own under review or only on this device, and explains it when tapped, with
/// the button that moves the user's own tab on (`TabStatusRow.kt`); nothing for any other tab. `ReviewResponseCard` says a
/// tab was declined.
struct TabStatusRow: View {
    let tab: SharedStubs.Tab
    let state: TabUiState
    let viewModel: any TabViewModeling
    @State private var showingInfo = false
    @State private var confirmingSubmit = false

    // anyone can see a pending tab, so only its author is told it's waiting for review
    private var isPending: Bool { state.isOwnTab && tab.status == SharedStubs.Tab.statusPending }
    private var isGone: Bool { state.isOwnTab && tab.status == SharedStubs.Tab.statusGone }

    var body: some View {
        if tab.isPrivate || isPending || isGone {
            // one above the other at text sizes where they don't fit side by side
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) { parts }
                VStack(alignment: .leading, spacing: 8) { parts }
            }
            .buttonBorderShape(.capsule)
            .controlSize(.small)
            .alert(infoTitle, isPresented: $showingInfo) {
                Button(L.s("generic_action_ok"), role: .cancel) {}
            } message: {
                Text(infoMessage)
            }
            .alert(L.s(state.isAdmin ? "title_publish_tab" : "title_submit_for_review"), isPresented: $confirmingSubmit) {
                Button(submitLabel) {
                    if state.isAdmin { viewModel.onPublish() } else { viewModel.onSubmitForReview() }
                }
                Button(L.s("generic_action_cancel"), role: .cancel) {}
            } message: {
                Text(L.s(state.isAdmin ? "message_publish_tab" : "message_submit_for_review"))
            }
        }
    }

    @ViewBuilder
    private var parts: some View {
        Button { showingInfo = true } label: {
            if isGone {
                Label(L.s("label_tab_gone"), systemImage: "info.circle")
            } else {
                tab.reviewStatus
            }
        }
        .buttonStyle(.bordered)
        .tint(Color.secondary)
        .accessibilityIdentifier("tab-status")
        if state.isOwnTab && !isGone {
            if state.isChangingStatus {
                ProgressView()
            } else {
                if tab.isPrivate || state.isAdmin {
                    Button(submitLabel) { confirmingSubmit = true }
                        .buttonStyle(.bordered)
                        .accessibilityIdentifier("tab-submit")
                }
                if isPending {
                    Button(L.s("action_cancel_review")) { viewModel.onCancelReview() }
                        .buttonStyle(.bordered)
                }
            }
        }
    }

    /// An admin's own tab is published without review
    private var submitLabel: String { L.s(state.isAdmin ? "action_publish" : "action_submit_for_review") }

    private var infoTitle: String {
        if isGone { return L.s("label_tab_gone") }
        return L.s(tab.isPrivate ? "title_private_tab_info" : "title_tab_under_review_info")
    }

    private var infoMessage: String {
        if isGone { return L.s("message_tab_gone_info") }
        if isPending { return L.s("message_tab_under_review_info") }
        if state.isOwnTab { return L.s("message_private_tab_info_own") }
        return L.s(state.isSeenAsAdmin ? "message_private_tab_info_admin" : "message_private_tab_info_shared")
    }
}

extension View {
    /// Asks before `onDelete` deletes the user's own tab for good, and calls `onDeleted` once it's gone, to close the screen
    func deletesOwnTab(isPresented: Binding<Bool>, isDeleted: Bool, onDelete: @escaping () -> Void, onDeleted: @escaping () -> Void) -> some View {
        alert(L.s("title_delete_tab"), isPresented: isPresented) {
            Button(L.s("action_delete_tab"), role: .destructive, action: onDelete)
            Button(L.s("generic_action_cancel"), role: .cancel) {}
        } message: {
            Text(L.s("message_delete_tab"))
        }
        .onChange(of: isDeleted) { _, deleted in if deleted { onDeleted() } }
    }
}

#if DEBUG
#Preview("Private tab") {
    let viewModel = SampleViewModelFactory.shared.tab(tabId: SampleData.myPrivateTabId)
    let state = {
        var state = TabUiState()
        state.tab = SampleData.tab(SampleData.myPrivateTabId)
        state.isOwnTab = true
        return state
    }()
    if let tab = state.tab { TabStatusRow(tab: tab, state: state, viewModel: viewModel).padding() }
}
#endif
