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

/// Writing a tab, a new version of one, or a fix to one (`CreateTabContentScreen.kt`): the visual editor
/// (`DocumentEditorView`, with the fret pad for tablature) or the markup editor, and a preview
struct CreateTabContentScreen: View {
    let viewModel: any CreateTabViewModeling
    /// Whether the review sheet opens with the screen
    var openReview = false
    @Environment(Router.self) private var router
    @State private var showingPreview = false
    @State private var pickingChord = false
    @State private var reviewing = false
    /// The user left the review sheet to sign in, so it opens again once they have
    @State private var reviewAfterSignIn = false
    /// Asked when leaving with changes (`CreateTabContentScreen.kt`'s `DiscardChangesDialog`)
    @State private var askToDiscard = false
    @State private var pickingSong = false
    @State private var showingGuide = false
    /// So the review sheet only opens by itself once, not on coming back from another screen
    @State private var openedReview = false
    /// The problem the review sheet's Fix was tapped for, fixed once the review sheet has closed
    @State private var fixAfterReview: SubmitProblem?
    @State private var detailsExpanded = true
    // what the details' text fields show is kept here, so typing shows at once; taken from the state again when
    // the ViewModel fills them in (a new `detailsRevision`)
    @State private var versionDescription = ""
    @State private var summary = ""
    @FocusState private var detailsFocus: DetailsField?

    private enum DetailsField: Hashable { case versionDescription, summary }

    private var state: CreateTabUiState { viewModel.state }

    /// Whether something about this tab or draft shows above the editor, which the guide's card leaves the room to
    private var hasNotice: Bool { state.hasPendingFix || state.replacesEarlierFix || state.isSavedDraft || state.declinedReason != nil }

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
            if state.isSavedDraft && state.submissionStatus != .success {
                HStack {
                    Label(L.s("message_saved_draft"), systemImage: "info.circle")
                    Spacer()
                    Button(L.s("action_discard_tab_changes")) { askToDiscard = true }
                }
                .font(.footnote)
                .padding(.horizontal)
                .padding(.vertical, 6)
            }
            if let reason = state.declinedReason {
                Label(reason.isEmpty ? L.s("label_tab_not_approved") : L.s("message_declined_reason", reason), systemImage: "info.circle")
                    .font(.footnote)
                    .padding(.horizontal)
                    .padding(.vertical, 6)
            }
            // hidden with the details while writing, which needs the room, and while another notice shows
            if state.showTabGuideCard && detailsExpanded && !showingPreview && !hasNotice {
                TabGuideCard(onOpenGuide: { showingGuide = true }, onDismiss: { withAnimation { viewModel.dismissTabGuideCard() } })
                    .padding(.horizontal)
                    .padding(.vertical, 6)
            }
            if detailsExpanded { details }
            Picker(L.s("label_create_tab_content"), selection: paneBinding) {
                Text(L.s("label_editor_mode_visual")).tag(Pane.visual)
                Text(L.s("label_editor_mode_markup")).tag(Pane.markup)
                Text(L.s("generic_action_preview")).tag(Pane.preview)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .padding(.vertical, 8)

            if showingPreview {
                ScrollView {
                    TabContentView(blocks: state.preview, fontSize: 14, fontStyle: state.fontStyle, notation: .english, onChordClick: { _ in })
                        .padding()
                }
            } else if state.editorMode == .visual {
                DocumentEditorView(state: state, actions: viewModel)
            } else {
                MarkupTextView(
                    text: state.content,
                    selection: state.selectionStart..<max(state.selectionEnd, state.selectionStart),
                    revision: state.contentRevision,
                    onChange: { text, range in viewModel.contentUpdated(content: text, selectionStart: range.lowerBound, selectionEnd: range.upperBound) }
                )
                .accessibilityLabel(L.s("label_create_tab_content"))
                .overlay(alignment: .topLeading) {
                    if state.content.isEmpty {
                        Text(L.s("label_create_tab_content"))
                            .font(.body.monospaced())
                            .foregroundStyle(.tertiary)
                            .padding(17)
                            .allowsHitTesting(false)
                    }
                }
                insertBar
            }
        }
        .userMessage(state.userMessage, onShown: viewModel.onUserMessageShown) { viewModel.onUserMessageAction(action: $0) }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        // with unsaved changes the back button asks first (also turning off the swipe back, which would skip the question)
        .navigationBarBackButtonHidden(state.hasUnsavedChanges)
        .confirmationDialog(L.s("title_discard_tab_changes"), isPresented: $askToDiscard, titleVisibility: .visible) {
            Button(L.s("action_discard_tab_changes"), role: .destructive) {
                viewModel.discardDraft()
                router.pop()
            }
            Button(L.s("action_keep_editing"), role: .cancel) {}
        } message: {
            Text(L.s("message_discard_tab_changes"))
        }
        .toolbar {
            if state.hasUnsavedChanges {
                ToolbarItem(placement: .topBarLeading) {
                    Button { askToDiscard = true } label: { Image(systemName: "chevron.backward") }
                        .accessibilityLabel(L.s("generic_action_close"))
                }
            }
            ToolbarItem(placement: .topBarLeading) {
                Button { withAnimation { detailsExpanded.toggle() } } label: {
                    Label(L.s("ios_tab_details"), systemImage: detailsExpanded ? "chevron.up.circle" : "info.circle")
                }
            }
            ToolbarItem(placement: .confirmationAction) {
                Button(state.mode == .editOwn && !state.isResubmission ? L.s("action_review_and_save") : L.s("action_review_and_submit")) { reviewing = true }
            }
        }
        .sheet(isPresented: $pickingChord) {
            ChordPickerSheet(title: L.s("title_add_chord"), usedChords: EditorContent.fromMarkup(state.content).usedChords) { viewModel.insertChord(chord: $0) }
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
        .onChange(of: state.isSignedIn) { _, signedIn in
            if signedIn && reviewAfterSignIn { router.closeAccount() }
        }
        .onChange(of: state.detailsRevision) { takeDetailsFromState() }
        // every change goes to the ViewModel, as on Android: `state` comes back a moment later, so comparing with it
        // would skip an edit that undoes one it hasn't shown yet. Taking the state's text in sends it back unchanged.
        .onChange(of: versionDescription) { _, text in viewModel.versionDescriptionUpdated(versionDescription: text) }
        .onChange(of: summary) { _, text in viewModel.summaryUpdated(summary: text) }
        .onChange(of: state.submissionStatus) {
            // the user's own tab shows the changes as soon as they're saved (`CreateTabContentScreen.kt`)
            if state.submissionStatus == .success && state.mode == .editOwn {
                reviewing = false
                router.pop()
            }
        }
        .onChange(of: state.editor.fretPadOpen) {
            if state.editor.fretPadOpen { withAnimation { detailsExpanded = false } }
        }
        .task {
            // CI screenshots: open the fret pad on the first staff of tablature
            if LaunchArguments.current.openFretPad, let staff = state.editor.content.sections.firstIndex(where: { $0.kind == .staff }) {
                viewModel.staffCellTapped(sectionIndex: staff, line: 0, column: 4)
            }
            if LaunchArguments.current.sheet == .songPicker && state.canChangeSong { pickingSong = true }
            if LaunchArguments.current.sheet == .tabGuide { showingGuide = true }
        }
        .onAppear {
            guard openReview, !openedReview else { return }
            openedReview = true
            reviewing = true
        }
        .onChange(of: state.newVersionOf) { _, version in
            guard let version else { return }
            reviewing = false
            router.replaceTop(with: .createTabContent(songId: version.songId, tabId: version.tabId, editTabId: nil, importUri: nil, review: true))
        }
        .sheet(isPresented: $showingGuide) { TabGuideView() }
        .sheet(isPresented: Binding(get: { state.askForTuning }, set: { if !$0 { viewModel.tuningSheetClosed() } })) {
            TuningChoiceSheet(tunings: state.tunings, selected: state.tuning) { viewModel.tuningUpdated(tuning: $0) }
        }
        .sheet(isPresented: $pickingSong) {
            SongPickerSheet(state: state, viewModel: viewModel)
        }
        .sheet(isPresented: $reviewing, onDismiss: {
            if let problem = fixAfterReview {
                fixAfterReview = nil
                fix(problem)
            }
        }) {
            ReviewSheet(state: state, viewModel: viewModel, onOpenTab: { tabId in
                reviewing = false
                router.replaceTop(with: .tab(tabId: tabId))
            }, onSignIn: {
                reviewing = false
                signIn()
            }, onFix: { problem in
                fixAfterReview = problem
                reviewing = false
            })
        }
    }

    /// Sign in to submit, keeping what's written even if the app is closed meanwhile (e.g. while in the email app)
    private func signIn() {
        viewModel.keepDraftForSignIn()
        reviewAfterSignIn = true
        router.push(.account)
    }

    /// Show where to fix `problem` (`SubmitProblem.detail()`): the song picker, or the field in the details
    private func fix(_ problem: SubmitProblem) {
        switch problem {
        case .noSong:
            if state.canChangeSong { pickingSong = true }
        case .noDifficulty, .noTuning, .tuningDoesNotFitType, .capoOutOfRange:
            withAnimation { detailsExpanded = true }
        case .descriptionTooLong:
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

    /// The segmented control: the editor mode (kept by the ViewModel) or the preview (kept here, as on Android)
    private enum Pane: Hashable { case visual, markup, preview }

    private var paneBinding: Binding<Pane> {
        Binding(
            get: { showingPreview ? .preview : state.editorMode == .visual ? .visual : .markup },
            set: { pane in
                UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                if state.editor.fretPadOpen { viewModel.closeFretPad() }
                showingPreview = pane == .preview
                if pane != .preview { viewModel.editorModeUpdated(mode: pane == .visual ? .visual : .markup) }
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
                    if state.kind.isTabs {
                        Picker(L.s("label_create_tab_instrument"), selection: Binding(get: { state.kind }, set: { viewModel.kindUpdated(kind: $0) })) {
                            ForEach(NewTabKind.allCases.filter(\.isTabs), id: \.self) { Text($0.instrumentLabel).tag($0) }
                        }
                    }
                }
                Picker(L.s("label_create_tab_difficulty"), selection: Binding(get: { state.difficulty }, set: { viewModel.difficultyUpdated(difficulty: $0) })) {
                    ForEach(TabDifficulty.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                // drums have no tuning
                if !state.tunings.isEmpty {
                    Picker(L.s("label_create_tab_tuning"), selection: Binding(get: { state.tuning }, set: { if let t = $0 { viewModel.tuningUpdated(tuning: t) } })) {
                        if state.tuning == nil { Text(L.s("action_set_tuning")).tag(TabTuning?.none) }
                        // a tuning that doesn't fit the type stays listed while it's chosen, so the picker shows it
                        if let tuning = state.tuning, !state.tunings.contains(tuning) { Text(tuning.label).tag(TabTuning?.some(tuning)) }
                        ForEach(state.tunings, id: \.self) { Text($0.label).tag(TabTuning?.some($0)) }
                    }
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

    /// The markup editor inserts a chord's markup at the cursor (`MarkupEditor`); sections and tablature are the
    /// visual editor's
    private var insertBar: some View {
        HStack {
            Button { pickingChord = true } label: { Label(L.s("action_insert_chord"), systemImage: "plus.circle") }
                .buttonStyle(.bordered)
            Spacer()
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
        .background(.bar)
    }
}

/// Pick a chord (`ChordPickerDialog.kt`): the chords already in the tab, common chords, or any name typed in
struct ChordPickerSheet: View {
    let title: String
    var initialChord = ""
    var usedChords: [String] = []
    let onPick: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("label_create_tab_chord"), text: $name)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .onSubmit(pick)
                }
                if !usedChords.isEmpty {
                    Section {
                        FlowLayout(spacing: 8, lineSpacing: 8) {
                            ForEach(usedChords, id: \.self) { chord in
                                Button(chord) {
                                    name = chord
                                    pick()
                                }
                                .buttonStyle(.bordered)
                                .font(.callout.monospaced().bold())
                            }
                        }
                    }
                }
                Section {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 6)) {
                        ForEach(CommonChords.kinds, id: \.self) { kind in
                            ForEach(CommonChords.roots, id: \.self) { root in
                                Button(root + kind) {
                                    name = root + kind
                                    pick()
                                }
                                .buttonStyle(.bordered)
                                .font(.callout.monospaced())
                            }
                        }
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done"), action: pick).disabled(sanitizeChordName(name).isEmpty) }
            }
        }
        .presentationDetents([.medium, .large])
        .onAppear { name = initialChord }
    }

    private func pick() {
        // braces would break the chord's markup (`{ch:A}}`), as Android's ChordPickerDialog keeps out
        let chord = sanitizeChordName(name)
        guard !chord.isEmpty else { return }
        onPick(chord)
        dismiss()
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

/// What's left to fix before submitting, whether a new tab is kept private, the rights notice, and submitting
/// (`CreateTabReviewSheet.kt`)
private struct ReviewSheet: View {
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
                        Label(isFix ? L.s("message_fix_submitted_title") : L.s("message_tab_creation_success_title"), systemImage: "checkmark.seal.fill")
                            .font(.headline)
                            .foregroundStyle(.green)
                        Text(isFix ? L.s("message_fix_submitted_description") : state.keepPrivate ? L.s("message_private_tab_creation_success_description") : L.s("message_tab_creation_success_description"))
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
                                Text(L.s("message_new_song_added_with_tab")).font(.footnote).foregroundStyle(.secondary)
                            }
                        }
                    }
                    Section {
                        if state.problems.isEmpty {
                            Label(L.s("message_review_ready"), systemImage: "checkmark.circle").foregroundStyle(.green)
                        }
                        ForEach(state.problems, id: \.self) { problem in
                            if problem.canBeFixed {
                                LabeledContent {
                                    Button(L.s("action_fix_problem")) { onFix(problem) }
                                } label: {
                                    Label(L.s(problem.messageKey), systemImage: "exclamationmark.circle").foregroundStyle(.orange)
                                }
                            } else {
                                Label(L.s(problem.messageKey), systemImage: "exclamationmark.circle").foregroundStyle(.orange)
                            }
                        }
                    }
                    if state.mode == .newTab || state.mode == .newVersion {
                        Section {
                            Toggle(isOn: Binding(get: { state.keepPrivate }, set: { viewModel.keepPrivateUpdated(keepPrivate: $0) })) {
                                Label {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(L.s("label_keep_private"))
                                        Text(state.keepPrivate ? L.s("description_keep_private_on") : L.s("description_keep_private_off"))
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
                                Text(L.s("message_big_fix")).font(.subheadline).foregroundStyle(.secondary)
                            }
                            Button(L.s("action_make_new_version")) { viewModel.makeNewVersion() }.disabled(submitting)
                        }
                    }
                    Section {
                        Text(L.s("create_tab_rights_notice")).font(.footnote)
                        Link(L.s("create_tab_copyright_policy"), destination: URL(string: "https://tabslite.com/dmca")!).font(.footnote)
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
            .navigationTitle(L.s(submits ? "title_review_tab" : "title_review_tab_to_save"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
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
        switch state.mode {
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
        case .noSong, .noDifficulty, .noTuning, .tuningDoesNotFitType, .capoOutOfRange, .descriptionTooLong, .summaryTooLong: true
        case .songNotLoaded, .noContent, .nothingChanged, .tabNotLoaded: false
        }
    }
}

/// Picking the song a new tab is for (`SongPickerSheet.kt`): songs found as the user types, and a new song they can
/// describe instead, which is only added once the tab is submitted
struct SongPickerSheet: View {
    let state: CreateTabUiState
    let viewModel: any CreateTabViewModeling
    @Environment(\.dismiss) private var dismiss
    // what the fields show is kept here, so typing shows at once; taken from the state again when the ViewModel
    // fills them in (a new `revision`)
    @State private var query = ""
    @State private var newSongName = ""
    @State private var newSongArtist = ""
    @State private var addingNewSong = false
    @FocusState private var focus: Field?

    private enum Field: Hashable { case query, newSongName, newSongArtist }

    private var picker: SongPickerState { state.songPicker }
    private var trimmedQuery: String { query.trimmingCharacters(in: .whitespaces) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(L.s("label_search_songs"), text: $query)
                        .textInputAutocapitalization(.words)
                        .autocorrectionDisabled()
                        .submitLabel(.search)
                        .focused($focus, equals: .query)
                        .onChange(of: query) { _, text in viewModel.songQueryUpdated(query: text) }
                } header: {
                    Text(L.s("hint_song_picker")).textCase(nil)
                } footer: {
                    switch picker.searchState {
                    case .loading: ProgressView().frame(maxWidth: .infinity)
                    case .error: if let error = L.error(picker.searchState) { Text(error) }
                    case .success: if picker.results.isEmpty { Text(L.s("message_song_picker_no_results")) }
                    case .notStarted: EmptyView()
                    }
                }

                // above the results, so it's in reach however many songs were found
                if addingNewSong {
                    newSongForm
                } else {
                    Section {
                        Button {
                            addingNewSong = true
                            // start the new song from what was searched for
                            if newSongName.trimmingCharacters(in: .whitespaces).isEmpty { newSongName = trimmedQuery }
                            reportNewSong(genre: picker.newSongGenre)
                            focus = newSongName.isEmpty ? .newSongName : .newSongArtist
                        } label: {
                            Label(trimmedQuery.isEmpty ? L.s("action_add_new_song") : L.s("action_add_named_new_song", trimmedQuery), systemImage: "plus.circle")
                        }
                    }
                }

                if !picker.results.isEmpty {
                    Section {
                        ForEach(picker.results) { song in
                            Button {
                                viewModel.songPicked(song: song)
                                dismiss()
                            } label: {
                                LabeledContent {
                                    if !state.songIsNew && song.songName == state.songName && song.artistName == state.artistName {
                                        Image(systemName: "checkmark").foregroundStyle(.tint).accessibilityLabel(L.s("label_picked_song"))
                                    }
                                } label: {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(song.songName).foregroundStyle(Color.primary)
                                        Text(song.artistName).font(.subheadline).foregroundStyle(Color.secondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle(L.s("title_song_picker"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        .presentationDetents([.large])
        .onAppear {
            takeFieldsFromState()
            addingNewSong = state.songIsNew
            if state.songName.isEmpty { focus = .query }
        }
        .onChange(of: picker.revision) { takeFieldsFromState() }
    }

    /// Describing a song that isn't on Tabs Lite yet: its name, artist and genre
    private var newSongForm: some View {
        Section {
            TextField(L.s("label_create_tab_song_name"), text: $newSongName)
                .textInputAutocapitalization(.words)
                .focused($focus, equals: .newSongName)
                .onChange(of: newSongName) { reportNewSong(genre: picker.newSongGenre) }
            VStack(alignment: .leading, spacing: 4) {
                TextField(L.s("label_create_tab_artist_name"), text: $newSongArtist)
                    .textInputAutocapitalization(.words)
                    .focused($focus, equals: .newSongArtist)
                    .onChange(of: newSongArtist) { reportNewSong(genre: picker.newSongGenre) }
                switch picker.artistMatch {
                case .checking: Text(L.s("message_artist_checking")).font(.footnote).foregroundStyle(.secondary)
                case .existing: Label(L.s("message_artist_existing"), systemImage: "checkmark.circle").font(.footnote).foregroundStyle(.secondary)
                case .new: Label(L.s("message_artist_new"), systemImage: "plus.circle").font(.footnote).foregroundStyle(.secondary)
                case .unknown: EmptyView()
                }
            }
            Picker(L.s("label_song_genre"), selection: Binding(get: { picker.newSongGenre }, set: { reportNewSong(genre: $0) })) {
                // a picker needs a tag for what it shows, but not having a genre can't be picked
                if picker.newSongGenre == .other { Text(L.s("label_song_genre_not_set")).tag(SongGenre.other) }
                ForEach(SongGenre.allCases.filter { $0 != .other }, id: \.self) { Text($0.label).tag($0) }
            }
            Button(L.s("action_use_new_song")) {
                viewModel.newSongPicked()
                dismiss()
            }
            .disabled(!picker.canPickNewSong)
        } header: {
            Text(L.s("title_new_song"))
        }
    }

    private func reportNewSong(genre: SongGenre) {
        viewModel.newSongUpdated(songName: newSongName, artistName: newSongArtist, genre: genre)
    }

    private func takeFieldsFromState() {
        query = picker.query
        newSongName = picker.newSongName
        newSongArtist = picker.newSongArtist
    }
}

/// A monospaced text editor that reports its selection, so chords and sections go in at the cursor. SwiftUI's
/// `TextEditor` only exposes the selection from iOS 18.
///
/// The view keeps what it shows itself, so typing shows at once: it takes `text` and `selection` only when
/// `revision` goes up (`CreateTabUiState.contentRevision`, when the ViewModel changed the content itself), since
/// what it reported comes back from the ViewModel a moment later, by which time more may have been typed.
struct MarkupTextView: UIViewRepresentable {
    let text: String
    /// UTF-16 offsets, as `CreateTabUiState.selectionStart` / `selectionEnd` are
    let selection: Range<Int>
    let revision: Int
    let onChange: (_ text: String, _ selection: Range<Int>) -> Void

    func makeUIView(context: Context) -> ContentTextView {
        let view = ContentTextView()
        view.font = UIFontMetrics(forTextStyle: .body).scaledFont(for: .monospacedSystemFont(ofSize: 15, weight: .regular))
        view.adjustsFontForContentSizeCategory = true
        view.autocapitalizationType = .none
        view.autocorrectionType = .no
        view.smartQuotesType = .no
        view.smartDashesType = .no
        view.alwaysBounceVertical = true
        view.textContainerInset = UIEdgeInsets(top: 12, left: 12, bottom: 12, right: 12)
        view.delegate = context.coordinator
        return view
    }

    func updateUIView(_ view: ContentTextView, context: Context) {
        let coordinator = context.coordinator
        coordinator.onChange = onChange
        // the same revision: the view already shows the newest text; and while the keyboard is composing, it has it
        guard coordinator.shownRevision != revision, view.markedTextRange == nil else { return }
        coordinator.shownRevision = revision
        coordinator.isUpdating = true
        defer { coordinator.isUpdating = false }
        if view.text != text {
            view.text = text
            // the undo stack's ranges are in the old text
            view.undoManager?.removeAllActions()
        }
        let length = (text as NSString).length
        let start = min(selection.lowerBound, length)
        let range = NSRange(location: start, length: min(selection.upperBound, length) - start)
        if view.selectedRange != range { view.selectedRange = range }
    }

    func makeCoordinator() -> Coordinator { Coordinator(onChange: onChange) }

    final class Coordinator: NSObject, UITextViewDelegate {
        var onChange: (_ text: String, _ selection: Range<Int>) -> Void
        var isUpdating = false
        /// The revision the view last took the text of, nil until it has
        var shownRevision: Int?
        init(onChange: @escaping (_ text: String, _ selection: Range<Int>) -> Void) { self.onChange = onChange }

        func textViewDidChange(_ textView: UITextView) { report(textView) }
        func textViewDidChangeSelection(_ textView: UITextView) { report(textView) }

        private func report(_ textView: UITextView) {
            guard !isUpdating else { return }
            let range = textView.selectedRange
            onChange(textView.text, range.location..<(range.location + range.length))
        }
    }
}

#Preview("New tab") {
    NavigationStack { CreateTabContentScreen(viewModel: FakeCreateTabViewModel(songId: nil, songQuery: "amazing")) }.environment(Router())
}

#Preview("New version") {
    NavigationStack { CreateTabContentScreen(viewModel: FakeCreateTabViewModel(songId: "song-amazing-grace", tabId: "sample-amazing-grace")) }.environment(Router())
}
