import SharedStubs
import SwiftUI

/// Tells a signed-out user they need to sign in to submit (`SignInToSubmitCard.kt`)
struct SignInToSubmitCard: View {
    let onSignIn: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(L.s("message_sign_in_to_submit"), systemImage: "person.crop.circle.badge.exclamationmark").font(.footnote)
            Button(action: onSignIn) {
                Text(L.s("action_sign_in_to_submit")).frame(maxWidth: .infinity)
            }
            .buttonStyle(.tintProminent)
            .controlSize(.large)
        }
    }
}

/// What's left to fix before submitting, the tab's details, whether a new tab is kept private, the rights notice, and submitting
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
    /// It was submitted, which the sheet then says
    private var isDone: Bool { state.submissionStatus == .success && state.mode != .editOwn }
    private var submitting: Bool { submitTapped || state.submissionStatus == .loading }

    var body: some View {
        NavigationStack {
            Form {
                if isDone {
                    Section {
                        statusLabel(successTitleKey, systemImage: "checkmark.seal.fill", color: .green)
                            .font(.headline)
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
                            statusLabel("message_review_ready", systemImage: "checkmark.circle", color: .green)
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
                    details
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
                }
            }
            .safeAreaInset(edge: .bottom) { if !isDone { submitBar } }
            .navigationTitle(L.s(state.publishes ? "title_review_tab_to_publish" : submits ? "title_review_tab" : "title_review_tab_to_save"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        // tall enough to show what submitting agrees to
        .presentationDetents([.large])
    }

    /// What the tab will say about itself
    private var details: some View {
        Section {
            LabeledContent(L.s("label_create_tab_type"), value: state.canChangeType ? state.kind.label : state.type.kindLabel(instrument: state.instrumentId))
            if state.difficulty != .notSet { LabeledContent(L.s("label_create_tab_difficulty"), value: state.difficulty.label) }
            if let tuning = state.tuning { LabeledContent(L.s("label_create_tab_tuning"), value: "\(tuning.label) (\(tuning.notes))") }
            LabeledContent(L.s("label_create_tab_capo"), value: L.capo(state.capo))
            if !state.versionDescription.isEmpty {
                Text(state.versionDescription).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
            }
        }
    }

    /// Submitting, or signing in first, always in reach under the review
    private var submitBar: some View {
        Group {
            if state.isSignedIn {
                Button(action: submit) {
                    HStack(spacing: 8) {
                        if submitting { ProgressView() }
                        Text(submitLabel)
                    }
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.tintProminent)
                .controlSize(.large)
                .disabled(!state.canSubmit || submitting || state.submissionStatus == .success)
            } else {
                SignInToSubmitCard(onSignIn: onSignIn)
            }
        }
        .padding()
        .frame(maxWidth: formMaxWidth)
        .frame(maxWidth: .infinity)
        // on a translucent bar, a disabled button's label could hardly be seen
        .background(Color(.systemGroupedBackground))
    }

    /// The message with this key after an icon in `color`, in which text would be hard to read
    private func statusLabel(_ key: String, systemImage: String, color: Color) -> some View {
        Label { Text(L.s(key)) } icon: { Image(systemName: systemImage).foregroundStyle(color) }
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
        statusLabel(problem.messageKey, systemImage: "exclamationmark.circle", color: .orange)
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
