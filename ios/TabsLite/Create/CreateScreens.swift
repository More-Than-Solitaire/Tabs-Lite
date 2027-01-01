import SharedStubs
import SwiftUI

/// Writing a tab, a new version of one, or a fix to one (`CreateTabContentScreen.kt`): the visual editor
/// (`DocumentEditorView`, with the fret pad for tablature), and a preview
struct CreateTabContentScreen: View {
    let viewModel: any CreateTabViewModeling
    /// Whether the review sheet opens with the screen
    var openReview = false
    @Environment(Router.self) private var router
    @State private var showingPreview = false
    @State private var reviewing = false
    /// The user left the review sheet to sign in, so it opens again once they have
    @State private var reviewAfterSignIn = false
    /// Asked when leaving with changes (`CreateTabDialogs.kt`'s `SaveDraftDialog`)
    @State private var askToSaveDraft = false
    /// Asked before deleting the draft that's open
    @State private var askToDiscard = false
    /// Asked before the tab as it is now replaces what's written
    @State private var askToLoadLatest = false
    @State private var pickingSong = false
    @State private var showingGuide = false
    /// So the review sheet only opens by itself once, not on coming back from another screen
    @State private var openedReview = false
    /// What to do once the review sheet has closed (`closeReview`)
    @State private var afterReview: (() -> Void)?
    @State private var detailsExpanded = true
    @State private var showingDifficulties = false
    // what the details' text fields show is kept here, so typing shows at once; taken from the state again when
    // the ViewModel fills them in (a new `detailsRevision`)
    @State private var versionDescription = ""
    @State private var summary = ""
    @FocusState private var detailsFocus: DetailsField?

    private enum DetailsField: Hashable { case versionDescription, summary }

    private var state: CreateTabUiState { viewModel.state }

    /// Whether something about this tab or draft shows above the editor, which the guide's and the fix's cards leave the room to
    private var hasNotice: Bool { state.hasPendingFix || state.replacesEarlierFix || state.isSavedDraft || state.tabChangedSinceDraft || state.declinedReason != nil }

    /// The section of the tab's first staff of tablature, or nil if it has none or is still loading
    private var loadedStaff: Int? {
        state.tabLoad == .done ? state.editor.content.sections.firstIndex { $0.kind == .staff } : nil
    }

    var body: some View {
        VStack(spacing: 0) {
            if !state.isSignedIn {
                SignInToSubmitCard { signIn() }.padding(.horizontal)
            }
            if state.hasPendingFix {
                Label(L.s("message_pending_fix"), systemImage: "info.circle")
                    .font(.footnote)
                    .padding(.horizontal)
                    .padding(.vertical, 6)
            }
            if state.replacesEarlierFix {
                Label(L.s("message_replaces_earlier_fix"), systemImage: "info.circle")
                    .font(.footnote)
                    .padding(.horizontal)
                    .padding(.vertical, 6)
            }
            draftNotice
            if let reason = state.declinedReason {
                Label(reason.isEmpty ? L.s("label_tab_not_approved") : L.s("message_declined_reason", reason), systemImage: "info.circle")
                    .font(.footnote)
                    .padding(.horizontal)
                    .padding(.vertical, 6)
            }
            // hidden with the details while writing, which needs the room, and while another notice shows
            if let limit = state.fixLimit, detailsExpanded && !showingPreview && !hasNotice {
                FixReminderCard(limit: limit) { viewModel.makeNewVersion(openReview: false) }
                    .padding(.horizontal)
                    .padding(.vertical, 6)
            }
            // only while nothing is written, for someone who came to go on with one
            if state.draftsToOffer > 0 && detailsExpanded && !showingPreview {
                Button { router.push(.drafts) } label: {
                    HStack {
                        Label(L.plural("message_you_have_drafts", state.draftsToOffer), systemImage: DraftSummary.systemImage)
                        Spacer()
                        Image(systemName: "chevron.forward").font(.footnote).foregroundStyle(.secondary)
                    }
                    .contentShape(Rectangle())
                }
                .font(.subheadline)
                .padding(.horizontal)
                .padding(.vertical, 6)
                .accessibilityIdentifier("create-drafts")
            }
            if state.showTabGuideCard && detailsExpanded && !showingPreview && !hasNotice {
                TabGuideCard(onOpenGuide: { showingGuide = true }, onDismiss: { withAnimation { viewModel.dismissTabGuideCard() } })
                    .padding(.horizontal)
                    .padding(.vertical, 6)
            }
            if detailsExpanded { details }
            Picker(L.s("label_create_tab_content"), selection: previewBinding) {
                Text(L.s("action_edit_tab_content")).tag(false)
                Text(L.s("generic_action_preview")).tag(true)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .padding(.vertical, 8)

            if showingPreview {
                ScrollView {
                    TabContentView(blocks: state.preview, fontSize: 14, fontStyle: state.fontStyle, notation: .english, onChordClick: { _, _ in })
                        .padding()
                }
            } else {
                switch state.tabLoad {
                case .done: DocumentEditorView(state: state, actions: viewModel)
                case .loading: ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                case .failed:
                    ContentUnavailableView {
                        Label(L.s("message_tab_to_change_not_loaded"), systemImage: "exclamationmark.triangle")
                    } actions: {
                        Button(L.s("generic_action_try_again")) { viewModel.retryTabLoad() }
                    }
                }
            }
        }
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown) { viewModel.onUserMessageAction(action: $0) }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        // opened from the drafts or a link over another editor, it's left with Cancel too, which the swipe back would go around
        .navigationBarBackButtonHidden()
        .toolbar {
            // not `.cancellationAction`, which iOS puts after the details button
            ToolbarItem(placement: .topBarLeading) {
                Button(L.s("generic_action_cancel")) { leave() }
                    // here, as iPads (and iPhones since iOS 26) point at what asks
                    .confirmationDialog(L.s("title_save_tab_draft"), isPresented: $askToSaveDraft, titleVisibility: .visible) {
                        Button(L.s("action_save_tab_draft")) { viewModel.saveDraft() }
                        Button(L.s("action_discard_tab_changes"), role: .destructive) { discardAndLeave() }
                        Button(L.s("action_keep_editing"), role: .cancel) {}
                    } message: {
                        Text(L.s("ios_save_draft_message"))
                    }
            }
            ToolbarItem(placement: .topBarLeading) {
                Button { withAnimation { detailsExpanded.toggle() } } label: {
                    Label(L.s("ios_tab_details"), systemImage: detailsExpanded ? "chevron.up.circle" : "info.circle")
                }
            }
            ToolbarItem(placement: .confirmationAction) {
                Button(state.mode == .editOwn && !state.isResubmission && !state.publishes ? L.s("action_review_and_save") : L.s("action_review_and_submit")) { reviewing = true }
            }
        }
        // the keyboard and the fret pad need the room while writing the content, but not while typing in the details
        // (whose fields would go with them)
        .onReceive(NotificationCenter.default.publisher(for: UITextView.textDidBeginEditingNotification)) { note in
            if note.object is ContentTextInput { withAnimation { detailsExpanded = false } }
        }
        .onAppear {
            takeDetailsFromState()
            // here rather than on signing in, when the account screen still covers this one and no sheet can open
            if reviewAfterSignIn && state.isSignedIn { reviewing = true }
            reviewAfterSignIn = false
        }
        .onChange(of: state.detailsRevision) { takeDetailsFromState() }
        // every change goes to the ViewModel, as on Android: `state` comes back a moment later, so comparing with it
        // would skip an edit that undoes one it hasn't shown yet. Taking the state's text in sends it back unchanged.
        .onChange(of: versionDescription) { _, text in viewModel.versionDescriptionUpdated(versionDescription: text) }
        .onChange(of: summary) { _, text in viewModel.summaryUpdated(summary: text) }
        .onChange(of: state.submissionStatus) {
            // the user's own tab shows the changes as soon as they're saved (`CreateTabContentScreen.kt`)
            if state.submissionStatus == .success && state.mode == .editOwn { closeReview { router.pop() } }
        }
        .onChange(of: state.draftSaved) { if state.draftSaved { router.pop() } }
        .modifier(EditorErrorAlert(state: state, reviewing: reviewing))
        .modifier(BackgroundDraft(viewModel: viewModel))
        .onChange(of: state.editor.fretPadOpen) {
            if state.editor.fretPadOpen { withAnimation { detailsExpanded = false } }
        }
        .task {
            if LaunchArguments.current.sheet == .tabGuide { showingGuide = true }
        }
        .onChange(of: state.canChangeSong, initial: true) {
            if LaunchArguments.current.sheet == .songPicker && state.canChangeSong { pickingSong = true }
        }
        // CI screenshots: open the fret pad on the first staff of tablature, once the tab has loaded
        .onChange(of: loadedStaff, initial: true) { _, staff in
            if LaunchArguments.current.openFretPad, let staff { viewModel.staffCellTapped(sectionIndex: staff, line: 0, column: 4) }
        }
        .onAppear {
            guard openReview, !openedReview else { return }
            openedReview = true
            reviewing = true
        }
        .onChange(of: state.newVersionOf) { _, version in
            guard let version else { return }
            closeReview {
                router.replaceTop(with: .createTabContent(songId: version.songId, tabId: version.tabId, editTabId: nil, importUri: nil, review: version.openReview, draft: version.draft))
            }
        }
        // Esc asks first too, after closing the fret pad
        .onEscape(when: state.hasUnsavedChanges && !state.editor.fretPadOpen) { leave() }
        // no button on screen saves without closing, but ⌘S does everywhere
        .background {
            Button(L.s("action_save_tab_draft")) { viewModel.saveDraftInPlace() }
                .keyboardShortcut("s", modifiers: .command)
                .opacity(0)
                .accessibilityHidden(true)
        }
        .sheet(isPresented: $showingGuide) { TabGuideView() }
        .sheet(isPresented: Binding(get: { state.askForTuning }, set: { if !$0 { viewModel.tuningSheetClosed() } })) {
            TuningChoiceSheet(tunings: state.tunings, selected: state.tuning) { viewModel.tuningUpdated(tuning: $0) }
        }
        .sheet(isPresented: $pickingSong) {
            SongPickerSheet(state: state, viewModel: viewModel)
        }
        .sheet(isPresented: $reviewing, onDismiss: {
            let next = afterReview
            afterReview = nil
            next?()
        }) {
            ReviewSheet(state: state, viewModel: viewModel, onOpenTab: { tabId in
                closeReview { router.replaceTop(with: .tab(tabId: tabId)) }
            }, onSignIn: {
                closeReview { signIn() }
            }, onFix: { problem in
                closeReview { fix(problem) }
            })
        }
    }

    /// Says that a saved draft is open, or that its tab has changed since, which says it's a draft too
    @ViewBuilder
    private var draftNotice: some View {
        if state.submissionStatus != .success && (state.tabChangedSinceDraft || state.isSavedDraft) {
            HStack {
                Label(L.s(state.tabChangedSinceDraft ? "message_tab_changed_since_draft" : "message_saved_draft"), systemImage: "info.circle")
                Spacer()
                if state.tabChangedSinceDraft {
                    Button(L.s("action_load_latest_version")) { askToLoadLatest = true }
                        .confirmationDialog(L.s("title_discard_tab_changes"), isPresented: $askToLoadLatest, titleVisibility: .visible) {
                            Button(L.s("action_discard_tab_changes"), role: .destructive) { viewModel.loadLatestVersion() }
                            Button(L.s("action_keep_editing"), role: .cancel) {}
                        } message: {
                            Text(L.s("message_discard_tab_changes"))
                        }
                } else {
                    Button(L.s("action_discard_tab_changes")) { askToDiscard = true }
                        .confirmationDialog(L.s("title_discard_tab_changes"), isPresented: $askToDiscard, titleVisibility: .visible) {
                            Button(L.s("action_discard_tab_changes"), role: .destructive) { discardAndLeave() }
                            Button(L.s("action_keep_editing"), role: .cancel) {}
                        } message: {
                            Text(L.s("message_discard_tab_changes"))
                        }
                }
            }
            .font(.footnote)
            .padding(.horizontal)
            .padding(.vertical, 6)
        }
    }

    /// Closes the editor, after asking if that would lose changes
    private func leave() {
        if state.hasUnsavedChanges { askToSaveDraft = true } else { router.pop() }
    }

    /// Closes the editor without what's written, or the draft it was saved in
    private func discardAndLeave() {
        viewModel.discardDraft()
        router.pop()
    }

    /// Closes the review sheet if it's open, then does `next`, which may close the editor under it or open something over it
    private func closeReview(then next: @escaping () -> Void) {
        if reviewing {
            afterReview = next
            reviewing = false
        } else {
            next()
        }
    }

    /// Sign in to submit, keeping what's written even if the app is closed meanwhile (e.g. while in the email app)
    private func signIn() {
        viewModel.keepDraftForSignIn()
        reviewAfterSignIn = true
        router.push(.signIn)
    }

    /// Show where to fix `problem` (`SubmitProblem.detail()`): the song picker, or the field in the details
    private func fix(_ problem: SubmitProblem) {
        switch problem {
        case .noSong:
            if state.canChangeSong { pickingSong = true }
        case .noDifficulty, .noTuning, .tuningDoesNotFitType, .capoOutOfRange:
            withAnimation { detailsExpanded = true }
        case .noDescription, .descriptionTooLong:
            withAnimation { detailsExpanded = true }
            detailsFocus = .versionDescription
        case .summaryTooLong:
            withAnimation { detailsExpanded = true }
            detailsFocus = .summary
        case .songNotLoaded, .noContent, .nothingChanged, .tabNotLoaded:
            break
        }
    }

    private func takeDetailsFromState() {
        versionDescription = state.versionDescription
        summary = state.summary
    }

    /// The segmented control: the editor or the preview (Android's preview button)
    private var previewBinding: Binding<Bool> {
        Binding(
            get: { showingPreview },
            set: { showPreview in
                UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                if state.editor.fretPadOpen { viewModel.closeFretPad() }
                showingPreview = showPreview
            }
        )
    }

    private var title: String {
        switch state.mode {
        case .newTab: L.s("title_create_tab")
        case .newVersion: L.s("title_new_version")
        case .suggestFix: L.s("action_suggest_fix")
        case .editOwn: L.s("action_edit_own_tab")
        }
    }

    private var details: some View {
        Form {
            Section {
                if state.canChangeSong {
                    songRow
                } else {
                    LabeledContent(L.s("label_create_tab_song_name"), value: state.songName)
                    LabeledContent(L.s("label_create_tab_artist_name"), value: state.artistName)
                }
                if state.canChangeType {
                    Picker(L.s("label_create_tab_type"), selection: Binding(get: { state.kind.isTabs }, set: { viewModel.kindUpdated(kind: $0 ? .guitarTabs : .chords) })) {
                        Text(L.s("tab_type_chords")).tag(false)
                        Text(L.s("tab_type_tabs")).tag(true)
                    }
                }
                TablatureInstrumentPickers(
                    kind: Binding(get: { state.kind }, set: { viewModel.kindUpdated(kind: $0) }),
                    tuning: Binding(get: { state.tuning }, set: { if let tuning = $0 { viewModel.tuningUpdated(tuning: tuning) } }),
                    tunings: state.tunings,
                    canChangeInstrument: state.canChangeType && state.kind.isTabs
                )
                HStack {
                    Picker(L.s("label_create_tab_difficulty"), selection: Binding(get: { state.difficulty }, set: { viewModel.difficultyUpdated(difficulty: $0) })) {
                        ForEach(TabDifficulty.allCases, id: \.self) { Text($0.label).tag($0) }
                    }
                    Button { showingDifficulties = true } label: { Image(systemName: "info.circle") }
                        // or the whole row would be the button
                        .buttonStyle(.borderless)
                        .accessibilityLabel(L.s("action_difficulty_info"))
                }
                Stepper(value: Binding(get: { state.capo }, set: { viewModel.capoUpdated(capo: $0) }), in: CreateTabUiState.capoRange) {
                    LabeledContent(L.s("label_create_tab_capo"), value: L.capo(state.capo))
                }
                TextField(L.s("label_create_tab_version_description"), text: $versionDescription, prompt: Text(L.s("hint_create_tab_version_description")), axis: .vertical)
                    .lineLimit(1...4)
                    .focused($detailsFocus, equals: .versionDescription)
                if state.mode == .suggestFix {
                    TextField(L.s("label_edit_summary"), text: $summary, prompt: Text(L.s("hint_edit_summary")))
                        .focused($detailsFocus, equals: .summary)
                }
            }
        }
        .frame(maxHeight: Self.detailsHeight)
        .alert(L.s("label_create_tab_difficulty"), isPresented: $showingDifficulties) {
            Button(L.s("generic_action_close"), role: .cancel) {}
        } message: {
            Text(TabDifficulty.allCases.filter { $0 != .notSet }.map { "\($0.label): \($0.details)" }.joined(separator: "\n\n"))
        }
    }

    /// Enough for every field of a tab's details with a one-line description. iOS 26's rows are taller.
    private static var detailsHeight: CGFloat {
        if #available(iOS 26.0, *) { 375 } else { 330 }
    }

    /// The song a new tab is for, which opens the song picker (the song chip in `TabDetailChips`)
    private var songRow: some View {
        Button { pickingSong = true } label: {
            if state.songName.isEmpty {
                Label(L.s("action_pick_song"), systemImage: "music.note")
                    .foregroundStyle(.orange)
            } else {
                LabeledContent {
                    Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                } label: {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(state.songName).foregroundStyle(.primary)
                            Text(state.artistName).font(.subheadline).foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "music.note")
                    }
                }
            }
        }
    }
}

/// Says why the tab or a file couldn't be filled in, or what was sent after the review was closed failed (`SubmitErrorDialog`)
private struct EditorErrorAlert: ViewModifier {
    let state: CreateTabUiState
    /// Whether the review sheet is open, which shows the error itself
    let reviewing: Bool
    @State private var message = ""
    @State private var isPresented = false

    func body(content: Content) -> some View {
        content
            .onChange(of: state.submissionStatus, initial: true) {
                // a tab to change that didn't load says so in place of the editor
                guard !reviewing, state.tabLoad != .failed, let error = L.error(state.submissionStatus) else { return }
                message = error
                isPresented = true
            }
            .alert(message, isPresented: $isPresented) {
                Button(L.s("generic_action_close"), role: .cancel) {}
            }
    }
}

/// Saves what's written as the app goes to the background, where iOS may end it without another word
private struct BackgroundDraft: ViewModifier {
    let viewModel: any CreateTabViewModeling
    @Environment(\.scenePhase) private var scenePhase

    func body(content: Content) -> some View {
        content.onChange(of: scenePhase) { _, phase in
            if phase == .background { viewModel.keepDraftInBackground() }
        }
    }
}

/// Asked for before inserting tablature, whose staff lines are named after the strings
private struct TuningChoiceSheet: View {
    let tunings: [TabTuning]
    let selected: TabTuning?
    let onPick: (TabTuning) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List(tunings, id: \.self) { tuning in
                Button {
                    onPick(tuning)
                    dismiss()
                } label: {
                    LabeledContent(tuning.label, value: tuning.notes)
                }
                .foregroundStyle(.primary)
            }
            .navigationTitle(L.s("hint_create_tab_tuning"))
            .navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.medium])
    }
}

#if DEBUG
#Preview("New tab") {
    NavigationStack { CreateTabContentScreen(viewModel: SampleViewModelFactory.shared.editor(songId: nil, songQuery: "amazing")) }.environment(Router())
}

#Preview("New version") {
    NavigationStack { CreateTabContentScreen(viewModel: SampleViewModelFactory.shared.editor(songId: "song-amazing-grace", tabId: "sample-amazing-grace")) }.environment(Router())
}
#endif
