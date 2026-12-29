import SharedStubs
import SwiftUI

/// Tells a signed-out user they need to sign in to submit (`SignInToSubmitCard.kt`)
struct SignInToSubmitCard: View {
    let onSignIn: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(L.s("message_sign_in_to_submit"), systemImage: "person.crop.circle.badge.exclamationmark")
            Button(L.s("action_sign_in_to_submit"), action: onSignIn).buttonStyle(.tintProminent)
        }
        .padding(.vertical, 4)
    }
}

/// What's left to fix before submitting, whether a new tab is kept private, the rights notice, and submitting
/// (`CreateTabReviewSheet.kt`)
struct ReviewSheet: View {
    let state: CreateTabUiState
    let viewModel: any CreateTabViewModeling
    let onOpenTab: (String) -> Void
    let onSignIn: () -> Void
    /// Show where to fix a problem (the song picker or a detail), once this sheet has closed
    let onFix: (SubmitProblem) -> Void
    @Environment(\.dismiss) private var dismiss
    /// Set on tapping submit, until the state shows it's submitting, so a double tap can't submit twice
    @State private var submitTapped = false

    private var isFix: Bool { state.mode == .suggestFix }
    private var submitting: Bool { submitTapped || state.submissionStatus == .loading }

    var body: some View {
        NavigationStack {
            Form {
                if state.submissionStatus == .success && state.mode != .editOwn {
                    Section {
                        Label(L.s(successTitleKey), systemImage: "checkmark.seal.fill")
                            .font(.headline)
                            .foregroundStyle(.green)
                        Text(L.s(successMessageKey))
                        if let tabId = state.createdTabId {
                            Button(L.s("action_navigate_to_new_tab")) { onOpenTab(tabId) }
                        }
                    }
                } else {
                    if !state.songName.isEmpty {
                        Section {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(state.songName).font(.headline)
                                Text(state.artistName).font(.subheadline).foregroundStyle(.secondary)
                            }
                            if state.songIsNew {
                                Text(L.s(state.publishes ? "message_new_song_published_with_tab" : "message_new_song_added_with_tab")).font(.footnote).foregroundStyle(.secondary)
                            }
                        }
                    }
                    Section {
                        if state.problems.isEmpty {
                            Label(L.s("message_review_ready"), systemImage: "checkmark.circle").foregroundStyle(.green)
                        }
                        ForEach(state.problems, id: \.self) { problem in
                            if problem.canBeFixed {
                                problemRow(problem, action: "action_fix_problem") { onFix(problem) }
                            } else if state.songLoadFailed && problem == .songNotLoaded {
                                problemRow(problem, action: "generic_action_try_again") { viewModel.retrySongDetails() }
                            } else {
                                problemLabel(problem)
                            }
                        }
                    }
                    if state.mode == .newTab || state.mode == .newVersion {
                        Section {
                            Toggle(isOn: Binding(get: { state.keepPrivate }, set: { viewModel.keepPrivateUpdated(keepPrivate: $0) })) {
                                Label {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(L.s("label_keep_private"))
                                        Text(L.s(keepPrivateKey))
                                            .font(.footnote)
                                            .foregroundStyle(.secondary)
                                    }
                                } icon: {
                                    Image(systemName: "lock")
                                }
                            }
                            .disabled(submitting || !state.canChangePrivacy)
                        }
                    }
                    if state.isBigFix {
                        Section {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(L.s("title_big_fix")).font(.headline)
                                Text(L.s(state.publishes ? "message_big_fix_publish" : "message_big_fix")).font(.subheadline).foregroundStyle(.secondary)
                            }
                            Button(L.s("action_make_new_version")) { viewModel.makeNewVersion(openReview: true) }.disabled(submitting)
                        }
                    }
                    Section {
                        Text(L.s("create_tab_rights_notice")).font(.footnote)
                        Link(L.s("create_tab_copyright_policy"), destination: URL(string: "https://tabslite.com/dmca")!).font(.footnote)
                        Text(L.s("terms_agree_submit")).font(.footnote)
                        Link(L.s("terms_of_use"), destination: URL(string: "https://tabslite.com/terms")!).font(.footnote)
                    }
                    if let error = L.error(state.submissionStatus) {
                        Section { Text(error).foregroundStyle(.red) }
                    }
                    if state.replacesEarlierFix {
                        Section { Label(L.s("message_replaces_earlier_fix"), systemImage: "info.circle").font(.footnote) }
                    }
                    Section {
                        if state.isSignedIn {
                            Button(action: submit) {
                                HStack {
                                    Text(submitLabel)
                                    if submitting { Spacer(); ProgressView() }
                                }
                            }
                            .disabled(!state.canSubmit || submitting || state.submissionStatus == .success)
                        } else {
                            Button(L.s("action_sign_in_to_submit"), action: onSignIn)
                        }
                    }
                }
            }
            .navigationTitle(L.s(state.publishes ? "title_review_tab_to_publish" : submits ? "title_review_tab" : "title_review_tab_to_save"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }

    /// What's wrong, with a button to do something about it
    private func problemRow(_ problem: SubmitProblem, action: String, perform: @escaping () -> Void) -> some View {
        LabeledContent {
            Button(L.s(action), action: perform)
        } label: {
            problemLabel(problem)
        }
    }

    private func problemLabel(_ problem: SubmitProblem) -> some View {
        Label(L.s(problem.messageKey), systemImage: "exclamationmark.circle").foregroundStyle(.orange)
    }

    private var successTitleKey: String {
        if state.wasPublished { return isFix ? "message_fix_published_title" : "message_tab_published_title" }
        return isFix ? "message_fix_submitted_title" : "message_tab_creation_success_title"
    }

    private var successMessageKey: String {
        if state.wasPublished { return isFix ? "message_fix_published_description" : "message_publish_tab" }
        // an admin's fix that couldn't be published at once
        if isFix { return state.publishes ? "message_fix_not_published" : "message_fix_submitted_description" }
        return state.keepPrivate ? "message_private_tab_creation_success_description" : "message_tab_creation_success_description"
    }

    /// What the Keep private switch does, which for an admin is publishing the tab when it's off
    private var keepPrivateKey: String {
        if state.isAdmin { return state.keepPrivate ? "description_keep_private_on_publish" : "message_publish_tab" }
        return state.keepPrivate ? "description_keep_private_on" : "description_keep_private_off"
    }

    /// Whether moderators review what's sent, rather than it being saved for the user
    private var submits: Bool {
        switch state.mode {
        case .suggestFix: true
        case .editOwn: state.isResubmission
        case .newTab, .newVersion: !state.keepPrivate
        }
    }

    private var submitLabel: String {
        if state.publishes { return L.s(isFix ? "action_publish_fix" : "action_publish") }
        return switch state.mode {
        case .suggestFix: L.s("action_submit_fix")
        case .editOwn: state.isResubmission ? L.s("action_submit_for_review") : L.s("action_save_changes")
        case .newTab, .newVersion: state.keepPrivate ? L.s("action_save_private_tab") : L.s("action_submit_for_review")
        }
    }

    private func submit() {
        guard !submitting else { return }
        submitTapped = true
        viewModel.submitTab()
        // the state shows it's submitting (or has failed) by then; the ViewModel ignores a second submit meanwhile too
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(500))
            submitTapped = false
        }
    }
}

private extension SubmitProblem {
    /// Whether the review sheet offers to show where to fix it (`SubmitProblem.detail()` isn't null)
    var canBeFixed: Bool {
        switch self {
        case .noSong, .noDifficulty, .noTuning, .tuningDoesNotFitType, .capoOutOfRange, .noDescription, .descriptionTooLong, .summaryTooLong: true
        case .songNotLoaded, .noContent, .nothingChanged, .tabNotLoaded: false
        }
    }
}
