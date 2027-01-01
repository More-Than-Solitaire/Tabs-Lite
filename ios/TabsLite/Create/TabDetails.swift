import SharedStubs
import SwiftUI

/// What opens the details sheet: a text field to start in, or `all` for none
enum TabDetail: Identifiable {
    case all, description, summary
    var id: Self { self }
}

/// The tab's details as a row of chips above the editor, those still to be set marked (`TabDetailChips`). Each opens a
/// menu to change it, or a sheet if it's text.
struct TabDetailChips: View {
    let state: CreateTabUiState
    let viewModel: any CreateTabViewModeling
    let onPickSong: () -> Void
    let onOpen: (TabDetail) -> Void
    @State private var showingDifficulties = false

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                songChip
                summaryChip
                typeChip
                difficultyChip
                tuningChip
                capoChip
                descriptionChip
            }
            .buttonStyle(.bordered)
            .buttonBorderShape(.capsule)
            .lineLimit(1)
            .padding(.horizontal)
            .padding(.vertical, 8)
        }
        .difficultyInfo(isPresented: $showingDifficulties)
    }

    @ViewBuilder
    private var songChip: some View {
        if state.canChangeSong {
            Button(action: onPickSong) {
                if state.songName.isEmpty {
                    DetailChipLabel(text: L.s("action_pick_song"), needsAttention: true)
                } else {
                    DetailChipLabel(text: state.songName, systemImage: "music.note").frame(maxWidth: 180)
                }
            }
        }
    }

    @ViewBuilder
    private var summaryChip: some View {
        if state.mode == .suggestFix {
            Button { onOpen(.summary) } label: {
                DetailChipLabel(text: L.s(state.summary.isBlank ? "action_add_edit_summary" : "label_edit_summary"), systemImage: "square.and.pencil")
            }
        }
    }

    @ViewBuilder
    private var typeChip: some View {
        if state.canChangeType {
            Menu {
                Picker(L.s("label_create_tab_type"), selection: Binding(get: { state.kind }, set: { viewModel.kindUpdated(kind: $0) })) {
                    ForEach(NewTabKind.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                .pickerStyle(.inline)
            } label: {
                DetailChipLabel(text: state.kind.label)
            }
            .accessibilityLabel(L.s("tab_type_detail", state.kind.label))
        }
    }

    private var difficultyChip: some View {
        Menu {
            Picker(L.s("label_create_tab_difficulty"), selection: Binding(get: { state.difficulty }, set: { viewModel.difficultyUpdated(difficulty: $0) })) {
                // a picker needs a tag for what it shows
                ForEach(TabDifficulty.allCases.filter { $0 != .notSet || state.difficulty == .notSet }, id: \.self) { Text($0.label).tag($0) }
            }
            .pickerStyle(.inline)
            Button(L.s("action_difficulty_info"), systemImage: "info.circle") { showingDifficulties = true }
        } label: {
            DetailChipLabel(text: state.difficulty.label, needsAttention: state.difficulty == .notSet)
        }
        .accessibilityLabel(L.s("tab_difficulty", state.difficulty.label))
    }

    @ViewBuilder
    private var tuningChip: some View {
        if !state.tunings.isEmpty {
            let tuning = state.tuning?.label ?? L.s("action_set_tuning")
            Menu {
                Picker(L.s("label_create_tab_tuning"), selection: Binding(get: { state.tuning }, set: { if let tuning = $0 { viewModel.tuningUpdated(tuning: tuning) } })) {
                    if state.tuning == nil { Text(tuning).tag(TabTuning?.none) }
                    ForEach(state.tunings, id: \.self) { Text($0.label).tag(TabTuning?.some($0)) }
                }
                .pickerStyle(.inline)
            } label: {
                DetailChipLabel(text: tuning, needsAttention: state.tuning == nil)
            }
            .accessibilityLabel(L.s("tab_tuning", tuning))
        }
    }

    private var capoChip: some View {
        Menu {
            Picker(L.s("label_create_tab_capo"), selection: Binding(get: { state.capo }, set: { viewModel.capoUpdated(capo: $0) })) {
                ForEach(CreateTabUiState.capoRange, id: \.self) { Text(L.capo($0)).tag($0) }
            }
            .pickerStyle(.inline)
        } label: {
            DetailChipLabel(text: L.s("tab_capo", L.capo(state.capo)))
        }
    }

    private var descriptionChip: some View {
        Button { onOpen(.description) } label: {
            if state.versionDescription.isBlank {
                DetailChipLabel(text: L.s("action_add_description"), systemImage: "text.alignleft", needsAttention: state.mode == .newVersion)
            } else {
                DetailChipLabel(text: L.s("label_create_tab_version_description"), systemImage: "text.alignleft")
            }
        }
    }
}

/// What a detail's chip says, with a warning in place of its icon while the detail has to be set
private struct DetailChipLabel: View {
    let text: String
    var systemImage: String?
    var needsAttention = false

    var body: some View {
        HStack(spacing: 6) {
            if needsAttention {
                Image(systemName: "exclamationmark.circle.fill").foregroundStyle(.orange)
            } else if let systemImage {
                Image(systemName: systemImage)
            }
            Text(text).foregroundStyle(Color.primary)
        }
        .font(.subheadline)
    }
}

/// The tab's details in one form (but for its song), for writing its description and for fixing what the review found
struct TabDetailsSheet: View {
    let state: CreateTabUiState
    let viewModel: any CreateTabViewModeling
    let detail: TabDetail
    // what the text fields show is kept here, so typing shows at once; taken from the state again when the ViewModel
    // fills them in (a new `detailsRevision`)
    @State private var versionDescription: String
    @State private var summary: String
    @State private var showingDifficulties = false
    @FocusState private var focus: TabDetail?
    @Environment(\.dismiss) private var dismiss

    init(state: CreateTabUiState, viewModel: any CreateTabViewModeling, detail: TabDetail) {
        self.state = state
        self.viewModel = viewModel
        self.detail = detail
        _versionDescription = State(initialValue: state.versionDescription)
        _summary = State(initialValue: state.summary)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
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
                }
                if state.mode == .suggestFix {
                    Section(L.s("label_edit_summary")) {
                        TextField(L.s("label_edit_summary"), text: $summary, prompt: Text(L.s("hint_edit_summary")), axis: .vertical)
                            .lineLimit(1...6)
                            .focused($focus, equals: .summary)
                    }
                }
                Section(L.s("label_create_tab_version_description")) {
                    TextField(L.s("label_create_tab_version_description"), text: $versionDescription, prompt: Text(L.s("hint_create_tab_version_description")), axis: .vertical)
                        .lineLimit(3...8)
                        .focused($focus, equals: .description)
                }
            }
            .navigationTitle(L.s("ios_tab_details"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
            }
        }
        // a field below the fold of a half-open sheet isn't loaded yet, so it couldn't take the keyboard
        .presentationDetents(detail == .all ? [.medium, .large] : [.large])
        .difficultyInfo(isPresented: $showingDifficulties)
        .onAppear { if detail != .all { focus = detail } }
        .onChange(of: state.detailsRevision) {
            versionDescription = state.versionDescription
            summary = state.summary
        }
        // every change goes to the ViewModel, as on Android: `state` comes back a moment later, so comparing with it
        // would skip an edit that undoes one it hasn't shown yet. Taking the state's text in sends it back unchanged.
        .onChange(of: versionDescription) { _, text in viewModel.versionDescriptionUpdated(versionDescription: text) }
        .onChange(of: summary) { _, text in viewModel.summaryUpdated(summary: text) }
    }
}

private extension View {
    /// An alert that says what each difficulty means
    func difficultyInfo(isPresented: Binding<Bool>) -> some View {
        alert(L.s("label_create_tab_difficulty"), isPresented: isPresented) {
            Button(L.s("generic_action_close"), role: .cancel) {}
        } message: {
            Text(TabDifficulty.allCases.filter { $0 != .notSet }.map { "\($0.label): \($0.details)" }.joined(separator: "\n\n"))
        }
    }
}

private extension String {
    /// Whether there's nothing but white space
    var isBlank: Bool { allSatisfy(\.isWhitespace) }
}
