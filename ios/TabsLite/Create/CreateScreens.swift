import SharedStubs
import SwiftUI

/// Tells a signed-out user they need to sign in to submit (`SignInToSubmitCard.kt`)
struct SignInToSubmitCard: View {
    let onSignIn: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(L.s("message_sign_in_to_submit"), systemImage: "person.crop.circle.badge.exclamationmark")
            Button(L.s("action_sign_in_to_submit"), action: onSignIn).buttonStyle(.borderedProminent)
        }
        .padding(.vertical, 4)
    }
}

/// Writing a tab, a new version of one, or a fix to one (`CreateTabContentScreen.kt`): the visual editor
/// (`DocumentEditorView`, with the fret pad for tablature) or the markup editor, and a preview
struct CreateTabContentScreen: View {
    let viewModel: any CreateTabViewModeling
    @Environment(Router.self) private var router
    @State private var showingPreview = false
    @State private var pickingChord = false
    @State private var reviewing = false
    @State private var pickingSong = false
    /// The review sheet's Fix for a missing song: the song picker opens once the review sheet has closed
    @State private var pickSongAfterReview = false
    @State private var detailsExpanded = true

    private var state: CreateTabUiState { viewModel.state }

    var body: some View {
        VStack(spacing: 0) {
            if !state.isSignedIn {
                SignInToSubmitCard { router.push(.account) }.padding(.horizontal)
            }
            if state.hasPendingFix {
                Label(L.s("message_pending_fix"), systemImage: "info.circle")
                    .font(.footnote)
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
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button { withAnimation { detailsExpanded.toggle() } } label: {
                    Label(L.s("ios_tab_details"), systemImage: detailsExpanded ? "chevron.up.circle" : "info.circle")
                }
            }
            ToolbarItem(placement: .confirmationAction) {
                Button(L.s("action_review_and_submit")) { reviewing = true }
            }
        }
        .sheet(isPresented: $pickingChord) {
            ChordPickerSheet(title: L.s("title_add_chord"), usedChords: EditorContent.fromMarkup(state.content).usedChords) { viewModel.insertChord(chord: $0) }
        }
        // the keyboard and the fret pad need the room while writing
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in
            withAnimation { detailsExpanded = false }
        }
        .onChange(of: state.editor.fretPadOpen) {
            if state.editor.fretPadOpen { withAnimation { detailsExpanded = false } }
        }
        .task {
            // CI screenshots: open the fret pad on the first staff of tablature
            if LaunchOptions.openFretPad, let staff = state.editor.content.sections.firstIndex(where: { $0.kind == .staff }) {
                viewModel.staffCellTapped(sectionIndex: staff, line: 0, column: 4)
            }
            if ScreenshotOptions.sheet == .songPicker && state.canChangeSong { pickingSong = true }
        }
        .sheet(isPresented: Binding(get: { state.askForTuning }, set: { if !$0 { viewModel.tuningSheetClosed() } })) {
            TuningChoiceSheet(selected: state.tuning) { viewModel.tuningUpdated(tuning: $0) }
        }
        .sheet(isPresented: $pickingSong) {
            SongPickerSheet(state: state, viewModel: viewModel)
        }
        .sheet(isPresented: $reviewing, onDismiss: {
            if pickSongAfterReview {
                pickSongAfterReview = false
                pickingSong = true
            }
        }) {
            ReviewSheet(state: state, viewModel: viewModel, onOpenTab: { tabId in
                reviewing = false
                router.replaceTop(with: .tab(tabId: tabId))
            }, onSignIn: {
                reviewing = false
                router.push(.account)
            }, onPickSong: {
                pickSongAfterReview = true
                reviewing = false
            })
        }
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
                Picker(L.s("label_create_tab_difficulty"), selection: Binding(get: { state.difficulty }, set: { viewModel.difficultyUpdated(difficulty: $0) })) {
                    ForEach(TabDifficulty.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                Picker(L.s("label_create_tab_tuning"), selection: Binding(get: { state.tuning }, set: { if let t = $0 { viewModel.tuningUpdated(tuning: t) } })) {
                    if state.tuning == nil { Text(L.s("action_set_tuning")).tag(TabTuning?.none) }
                    ForEach(TabTuning.allCases, id: \.self) { Text($0.label).tag(TabTuning?.some($0)) }
                }
                Stepper(value: Binding(get: { state.capo }, set: { viewModel.capoUpdated(capo: $0) }), in: 0...24) {
                    LabeledContent(L.s("label_create_tab_capo"), value: L.capo(state.capo))
                }
                TextField(L.s("label_create_tab_version_description"), text: Binding(get: { state.versionDescription }, set: { viewModel.versionDescriptionUpdated(versionDescription: $0) }), prompt: Text(L.s("hint_create_tab_version_description")), axis: .vertical)
                    .lineLimit(1...4)
                if state.mode == .suggestFix {
                    TextField(L.s("label_edit_summary"), text: Binding(get: { state.summary }, set: { viewModel.summaryUpdated(summary: $0) }), prompt: Text(L.s("hint_edit_summary")))
                }
            }
        }
        .frame(maxHeight: 330)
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
    private static let roots = ["C", "D", "E", "F", "G", "A", "B"]
    private static let kinds = ["", "m", "7", "m7", "maj7", "sus4"]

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
                        ForEach(Self.kinds, id: \.self) { kind in
                            ForEach(Self.roots, id: \.self) { root in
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
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done"), action: pick).disabled(name.trimmingCharacters(in: .whitespaces).isEmpty) }
            }
        }
        .presentationDetents([.medium, .large])
        .onAppear { name = initialChord }
    }

    private func pick() {
        let chord = name.trimmingCharacters(in: .whitespaces)
        guard !chord.isEmpty else { return }
        onPick(chord)
        dismiss()
    }
}

/// Asked for before inserting tablature, whose staff lines are named after the strings
private struct TuningChoiceSheet: View {
    let selected: TabTuning?
    let onPick: (TabTuning) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List(TabTuning.allCases, id: \.self) { tuning in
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

/// What's left to fix before submitting, the rights notice, and submitting (`CreateTabReviewSheet.kt`)
private struct ReviewSheet: View {
    let state: CreateTabUiState
    let viewModel: any CreateTabViewModeling
    let onOpenTab: (String) -> Void
    let onSignIn: () -> Void
    /// Open the song picker, to fix `SubmitProblem.noSong`
    let onPickSong: () -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                if state.submissionStatus == .success {
                    Section {
                        Label(state.mode == .suggestFix ? L.s("message_fix_submitted_title") : L.s("message_tab_creation_success_title"), systemImage: "checkmark.seal.fill")
                            .font(.headline)
                            .foregroundStyle(.green)
                        Text(state.mode == .suggestFix ? L.s("message_fix_submitted_description") : L.s("message_tab_creation_success_description"))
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
                            if problem == .noSong {
                                LabeledContent {
                                    Button(L.s("action_fix_problem"), action: onPickSong)
                                } label: {
                                    Label(L.s(problem.messageKey), systemImage: "exclamationmark.circle").foregroundStyle(.orange)
                                }
                            } else {
                                Label(L.s(problem.messageKey), systemImage: "exclamationmark.circle").foregroundStyle(.orange)
                            }
                        }
                    }
                    Section {
                        Text(L.s("create_tab_rights_notice")).font(.footnote)
                        Link(L.s("create_tab_copyright_policy"), destination: URL(string: "https://tabslite.com/dmca")!).font(.footnote)
                    }
                    if let error = L.error(state.submissionStatus) {
                        Section { Text(error).foregroundStyle(.red) }
                    }
                    Section {
                        if state.isSignedIn {
                            Button {
                                viewModel.submitTab()
                            } label: {
                                HStack {
                                    Text(state.mode == .suggestFix ? L.s("action_submit_fix") : L.s("action_create_tab"))
                                    if state.submissionStatus == .loading { Spacer(); ProgressView() }
                                }
                            }
                            .disabled(!state.canSubmit || state.submissionStatus == .loading)
                        } else {
                            Button(L.s("action_sign_in_to_submit"), action: onSignIn)
                        }
                    }
                }
            }
            .navigationTitle(L.s("title_review_tab"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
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
                    default: EmptyView()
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
                                        Text(song.songName).foregroundStyle(.primary)
                                        Text(song.artistName).font(.subheadline).foregroundStyle(.secondary)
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

    /// Describing a song that isn't on Tabs Lite yet: its name, artist and (optionally) genre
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
            Picker(L.s("label_song_genre_optional"), selection: Binding(get: { picker.newSongGenre }, set: { reportNewSong(genre: $0) })) {
                // "not set" first, then the genres in order
                Text(L.s("label_song_genre_not_set")).tag(SongGenre.other)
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
struct MarkupTextView: UIViewRepresentable {
    let text: String
    /// UTF-16 offsets, as `CreateTabUiState.selectionStart` / `selectionEnd` are
    let selection: Range<Int>
    let onChange: (_ text: String, _ selection: Range<Int>) -> Void

    func makeUIView(context: Context) -> UITextView {
        let view = UITextView()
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

    func updateUIView(_ view: UITextView, context: Context) {
        context.coordinator.onChange = onChange
        context.coordinator.isUpdating = true
        defer { context.coordinator.isUpdating = false }
        if view.text != text {
            view.text = text
        }
        let length = (text as NSString).length
        let range = NSRange(location: min(selection.lowerBound, length), length: min(selection.count, max(length - selection.lowerBound, 0)))
        if view.selectedRange != range { view.selectedRange = range }
    }

    func makeCoordinator() -> Coordinator { Coordinator(onChange: onChange) }

    final class Coordinator: NSObject, UITextViewDelegate {
        var onChange: (_ text: String, _ selection: Range<Int>) -> Void
        var isUpdating = false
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
