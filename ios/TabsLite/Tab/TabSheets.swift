import SharedStubs
import SwiftUI

/// The tab's details above its content (`TabSummary.kt`, `TabDescription.kt`, `TabNote.kt`): what a
/// player needs before starting, in a few lines so the music is on the first screen, with the rest under Details
struct TabHeader: View {
    let state: TabUiState
    let tab: Tab
    let viewModel: any TabViewModeling
    let onArtist: () -> Void
    let onVersion: (Tab) -> Void
    let onDraft: (DraftSummary) -> Void
    let onEditNote: () -> Void
    let onEditTags: () -> Void
    /// Whether the song's name is on the screen, rather than scrolled away
    @Binding var titleShown: Bool
    @State private var showingDetails = false
    @State private var showingVersions = false
    @State private var showingKeys = false
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    /// An iPhone in landscape, which has room for very few lines
    private var isShort: Bool { verticalSizeClass == .compact }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if isShort {
                HStack(alignment: .firstTextBaseline, spacing: 10) { title; artist }
                HStack(spacing: 12) { facts; summary }
            } else {
                VStack(alignment: .leading, spacing: 2) { title; artist }
                facts
            }
            if !tab.versionDescription.isEmpty {
                Text(tab.versionDescription)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(showingDetails ? nil : 1)
            }
            if !isShort { summary }
            if showingDetails { details }
            tagAndNoteChips
            note
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var title: some View {
        Text(tab.songName)
            .font(isShort ? .title2.bold() : .title.bold())
            .accessibilityAddTraits(.isHeader)
            .onGeometryChange(for: Bool.self) { $0.frame(in: .scrollView).maxY > 0 } action: { titleShown = $0 }
    }

    /// The user's tags on the song, each of which opens them to change, then buttons to add one and to write a note
    private var tagAndNoteChips: some View {
        FlowLayout(spacing: 6, lineSpacing: 6) {
            ForEach(state.tagChecklist.onAll) { tag in
                chip(action: onEditTags) { TagLabel(name: tag.name, color: tag.color) }
                    .accessibilityHint(L.s("action_edit_tags"))
            }
            chip(action: onEditTags) { AddChipLabel(text: L.s("action_add_tag_chip"), systemImage: "plus") }
                .accessibilityLabel(L.s("action_add_tag"))
            if state.noteState == .loaded && state.myNote == nil {
                chip(action: onEditNote) { AddChipLabel(text: L.s("tab_add_note_chip"), systemImage: "note.text") }
                    .accessibilityLabel(L.s("tab_add_note"))
            }
        }
        .font(.footnote)
        .padding(.vertical, 2)
    }

    private func chip(action: @escaping () -> Void, @ViewBuilder label: () -> some View) -> some View {
        Button(action: action) {
            // easier to tap than the chip is tall, without pushing the tab down
            label().contentShape(Rectangle().inset(by: -8))
        }
        .buttonStyle(.plain)
        .hoverEffect()
    }

    private var artist: some View {
        Button(action: onArtist) { Text(tab.artistName) }
            .buttonStyle(.plain)
            .hoverEffect()
            .foregroundStyle(.tint)
    }

    /// The kind of tab, and what sets how it's played: its key, and a capo or tuning that isn't the usual one
    private var facts: some View {
        FlowLayout(spacing: 10) {
            if let type = tab.tabType { TabTypeLabel(type: type) }
            if let picker = KeyPickerState(state) {
                key(picker)
            } else {
                if !tab.tonalityName.isEmpty { Text(L.s("tab_key", tab.tonalityName)) }
                if tab.capo > 0 { Text(L.s("tab_capo", L.capo(tab.capo))) }
            }
            if !hasUsualTuning { Text(L.s("tab_tuning", tab.tuning)) }
            if !tab.difficulty.isEmpty { Text(tab.difficultyLabel) }
        }
        .font(.subheadline)
        .foregroundStyle(.secondary)
    }

    /// The key and capo, which open the easier keys if there are any
    @ViewBuilder private func key(_ picker: KeyPickerState) -> some View {
        let summary = picker.summary
        if picker.choices.isEmpty {
            if !summary.isEmpty { Text(summary) }
        } else {
            Button { showingKeys = true } label: {
                HStack(spacing: 4) {
                    // a tab that says neither its key nor a capo
                    Text(summary.isEmpty ? L.s("tab_choose_key") : summary).multilineTextAlignment(.leading)
                    Image(systemName: "chevron.down").imageScale(.small).accessibilityHidden(true)
                }
                .foregroundStyle(.tint)
                // easier to tap than the text is tall, without pushing the tab down
                .contentShape(Rectangle().inset(by: -10))
            }
            .buttonStyle(.plain)
            .hoverEffect()
            .accessibilityHint(L.s("tab_choose_key"))
            .accessibilityIdentifier("tab-key")
            // a menu can't show the chords of each key
            .popover(isPresented: $showingKeys) {
                KeyList(picker: picker) { choice in
                    showingKeys = false
                    viewModel.onKeyChosen(steps: choice.transpose)
                }
                // it would take the gray of the facts around it, as if its keys couldn't be picked. `.primary` would be that gray too.
                .foregroundStyle(Color.primary)
            }
            .onAppear { if LaunchArguments.current.sheet == .keys { showingKeys = true } }
        }
    }

    /// Whether the tab says nothing about its tuning, or is in a guitar's standard one
    private var hasUsualTuning: Bool { tab.tuning.isEmpty || tab.tuning == "E A D G B E" }

    /// The version menu, the rating, and the button that shows the details, on two lines when large text needs them
    private var summary: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 12) {
                versionMenu
                RatingStars(rating: tab.rating, votes: tab.votes)
                if !isShort { Spacer(minLength: 0) }
                if hasDetails { detailsButton }
            }
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 12) {
                    versionMenu
                    if hasDetails { detailsButton }
                }
                RatingStars(rating: tab.rating, votes: tab.votes)
            }
        }
        .fixedSize(horizontal: isShort, vertical: false)
    }

    @ViewBuilder private var versionMenu: some View {
        if state.versionGroups.reduce(0, { $0 + $1.versions.count }) > 1 || !state.drafts.isEmpty {
            Button { showingVersions = true } label: {
                Label(L.s("tab_version_number", tab.version), systemImage: "square.stack")
            }
            .buttonStyle(.bordered)
            .controlSize(.small)
            .fixedSize()
            .accessibilityIdentifier("tab-versions")
            // a menu can't have sections that open and close
            .popover(isPresented: $showingVersions) {
                VersionList(
                    groups: state.versionGroups,
                    currentId: tab.tabId,
                    marks: state.versionMarks,
                    onPick: { version in
                        showingVersions = false
                        if version.tabId != tab.tabId { onVersion(version) }
                    },
                    drafts: state.drafts,
                    onDraft: { draft in
                        showingVersions = false
                        onDraft(draft)
                    }
                )
                .onAppear { viewModel.onVersionsOpened() }
            }
            .onAppear { if LaunchArguments.current.sheet == .versions { showingVersions = true } }
        }
    }

    /// Whether the details have anything in them, or the description may have more than its first line
    private var hasDetails: Bool {
        !tab.contributorUserName.isEmpty || !tab.versionDescription.isEmpty || (hasUsualTuning && !tab.tuning.isEmpty)
    }

    private var detailsButton: some View {
        Button { withAnimation { showingDetails.toggle() } } label: {
            HStack(spacing: 4) {
                Text(L.s("ios_tab_info"))
                Image(systemName: showingDetails ? "chevron.up" : "chevron.down").imageScale(.small)
            }
            .fixedSize()
        }
        .font(.subheadline)
        .hoverEffect()
        .accessibilityAddTraits(showingDetails ? .isSelected : [])
        .accessibilityIdentifier("tab-details")
    }

    /// Who wrote the tab, and the usual tuning the facts leave out
    private var details: some View {
        VStack(alignment: .leading, spacing: 10) {
            if hasUsualTuning && !tab.tuning.isEmpty { Text(L.s("tab_tuning", tab.tuning)).foregroundStyle(.secondary) }
            if !tab.contributorUserName.isEmpty { Text(L.s("tab_author", tab.contributorUserName)).foregroundStyle(.secondary) }
        }
        .font(.subheadline)
        .padding(.vertical, 4)
    }

    /// The user's own note, which is always shown since it's there to be seen while playing
    @ViewBuilder private var note: some View {
        if state.noteState == .loading {
            Label(L.s("tab_note_loading"), systemImage: "note.text").font(.subheadline).foregroundStyle(.secondary)
        } else if state.noteState == .failed {
            // not "no note": one may be there, which a new note would replace
            HStack {
                Label(L.s("tab_note_load_failed"), systemImage: "exclamationmark.triangle").font(.subheadline)
                Spacer()
                Button(L.s("generic_action_try_again")) { viewModel.onRetryNote() }.font(.subheadline)
            }
        } else if let note = state.myNote {
            Button(action: onEditNote) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Image(systemName: "note.text").accessibilityLabel(L.s("tab_note_title"))
                    Text(note).multilineTextAlignment(.leading)
                }
                .font(.subheadline)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(.yellow.opacity(0.18), in: RoundedRectangle(cornerRadius: 10))
            }
            .buttonStyle(.plain)
            .hoverEffect()
            .accessibilityHint(L.s("tab_edit_note"))
        }
        if let leftover = state.leftoverNote {
            // signed in, but this one couldn't be added to the account's note; selectable, to copy it from
            VStack(alignment: .leading, spacing: 4) {
                Text(L.s("tab_note_on_device")).font(.subheadline.bold())
                Text(L.s("tab_note_on_device_description")).font(.footnote).foregroundStyle(.secondary)
                Text(leftover).font(.subheadline).textSelection(.enabled)
                Button(L.s("generic_action_delete"), role: .destructive) { viewModel.onDeleteLeftoverNote() }.font(.subheadline)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

/// A chip that adds something, the size of a tag's
private struct AddChipLabel: View {
    let text: String
    let systemImage: String

    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: systemImage).imageScale(.small)
            Text(text).lineLimit(1)
        }
        .foregroundStyle(.secondary)
        .padding(.horizontal, 8)
        .padding(.vertical, 2)
        .overlay { Capsule().strokeBorder(Color(.separator)) }
    }
}

/// The user's rating of the tab, at its end (`TabRating.kt`); signed out, tapping a star asks to sign in first
struct TabRating: View {
    /// Nil if the user hasn't rated it
    let myRating: Int?
    let onRate: (Int) -> Void

    var body: some View {
        HStack(spacing: 12) {
            Text(L.s("tab_your_rating"))
            RatingPicker(myRating: myRating, onRate: onRate)
        }
        .font(.subheadline)
    }
}

/// Transpose and simplify, above the content (`TabTransposeControls.kt`)
struct TransposeBar: View {
    let state: TabUiState
    let viewModel: any TabViewModeling
    let onSimplify: () -> Void

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        if dynamicTypeSize.isAccessibilitySize {
            stacked
        } else {
            ViewThatFits(in: .horizontal) {
                HStack {
                    transposition
                    Spacer(minLength: 16)
                    simplifyButton
                }
                stacked
            }
        }
    }

    private var stacked: some View {
        VStack(alignment: .leading, spacing: 8) { transposition; simplifyButton }
    }

    /// The buttons come first, so they stay under the finger as the number and the cross beside them come and go
    private var transposition: some View {
        HStack(spacing: 8) {
            stepper
            // the buttons say it to VoiceOver
            Text(L.s("tab_transpose", state.transpose)).monospacedDigit().accessibilityHidden(true)
            if state.transpose != 0 {
                Button { viewModel.onTransposeResetClick() } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(.secondary)
                        .contentShape(Rectangle().inset(by: -10))
                }
                .buttonStyle(.plain)
                .hoverEffect()
                .accessibilityLabel(L.s("tab_transpose_reset"))
            }
        }
    }

    private var stepper: some View {
        Stepper {
            Text(L.s("tab_remote_transpose_label"))
        } onIncrement: {
            viewModel.onTransposeUpClick()
        } onDecrement: {
            viewModel.onTransposeDownClick()
        }
        .labelsHidden()
        .fixedSize()
        .accessibilityValue(String(state.transpose))
    }

    /// Filled in and naming the level while chords are simplified
    @ViewBuilder private var simplifyButton: some View {
        let simplify = state.chords.simplify
        if simplify.active {
            let level = L.s(simplify.isCustom ? "simplify_custom" : "simplify_short_\(simplify.level)")
            Button(action: onSimplify) { Label(level, systemImage: "wand.and.stars.inverse") }
                .buttonStyle(.tintProminent)
                .accessibilityLabel(L.s("simplify_title") + ", " + level)
        } else {
            Button(action: onSimplify) { Label(L.s("tab_simplify"), systemImage: "wand.and.stars") }
                .buttonStyle(.bordered)
        }
    }
}

/// Simplify the chords (`SimplifyChordsSheet.kt`): a level slider, and Pro customization of what each level keeps
struct SimplifyChordsSheet: View {
    let simplify: SimplifyChordsUiState
    let viewModel: any TabViewModeling
    let onGetPro: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var infoQuality: ChordQuality?
    /// Whether an option was tapped without Pro (the key of what's said about it), or nil
    @State private var proNeeded: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(simplify.isCustom ? L.s("simplify_level_custom", L.s("simplify_level_\(simplify.level)")) : L.s("simplify_level_\(simplify.level)")).font(.headline)
                        Text(L.styled("simplify_level_\(simplify.level)_description")).font(.footnote).foregroundStyle(.secondary)
                        Slider(
                            value: Binding(get: { Double(simplify.level) }, set: { viewModel.onSimplifyLevelChange(level: Int($0.rounded())) }),
                            in: 0...Double(SimplifyChordsUiState.originalLevel),
                            step: 1
                        ) {
                            Text(L.s("simplify_title"))
                        }
                        .accessibilityValue(L.s("simplify_level_\(simplify.level)"))
                        SimplifyLevelLabels(simplify: simplify) { viewModel.onSimplifyLevelChange(level: $0) }
                    }
                }

                // anyone can open the options; without Pro they show what the slider's level keeps, which is what
                // applies, and changing one says it needs Pro. An edition without Pro hides them.
                if simplify.showCustomize { customizeSection }
            }
            .proNeededAlert($proNeeded, onGetPro: onGetPro)
            .navigationTitle(L.s("simplify_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
        .alert(
            infoQuality.map { simplify.notation.display("C" + $0.suffix) } ?? "",
            isPresented: Binding(get: { infoQuality != nil }, set: { if !$0 { infoQuality = nil } }),
            presenting: infoQuality
        ) { _ in
            Button(L.s("generic_action_done")) {}
        } message: { quality in
            Text(L.s(quality.nameKey) + "\n\n" + L.s(quality.nameKey + "_description") + "\n\n" + L.s(quality.commonness.key))
        }
    }

    /// Makes `change`, or without Pro says it's needed
    private func ifPro(_ change: () -> Void) {
        if simplify.isPlus { change() } else { proNeeded = "simplify_plus_needed" }
    }

    /// Customizing what each level keeps (Pro)
    private var customizeSection: some View {
        Section {
            Toggle(isOn: Binding(get: { simplify.customize }, set: { viewModel.onSimplifyCustomizeToggled(customize: $0) })) {
                HStack { Text(L.s("simplify_customize")); ProBadge(isPlus: simplify.isPlus) }
            }
            if simplify.customize {
                // the chord names stay enabled, so anyone can long-press one to read about it
                ForEach(ChordQuality.allCases.filter { $0 != .major }, id: \.self) { quality in
                    HStack {
                        ChordQualityLabel(quality: quality, notation: simplify.notation)
                            .onLongPressGesture { infoQuality = quality }
                            .accessibilityAction(named: L.s("simplify_quality_info_action")) { infoQuality = quality }
                        Spacer()
                        Toggle("", isOn: Binding(
                            get: { simplify.kept.contains(quality) },
                            set: { keep in ifPro { viewModel.onSimplifyQualityToggled(quality: quality, keep: keep) } }
                        ))
                        .labelsHidden()
                    }
                }
                Toggle(isOn: Binding(get: { simplify.keepsBass }, set: { keep in ifPro { viewModel.onSimplifyKeepBassToggled(keep: keep) } })) { Text(L.styled("simplify_keep_bass")) }
                Toggle(L.s("simplify_keep_repeats"), isOn: Binding(get: { simplify.keepsRepeats }, set: { keep in ifPro { viewModel.onSimplifyKeepRepeatsToggled(keep: keep) } }))
            }
        } footer: {
            if simplify.customize {
                Text(L.s("simplify_customize_description"))
            }
        }
    }
}

/// A label under each stop of the simplify slider, which moves it there: the chord it adds, which is short and needs no
/// translation, and "All" for the last. If they don't fit (large text), only the first and last are shown.
private struct SimplifyLevelLabels: View {
    let simplify: SimplifyChordsUiState
    let onLevelClick: (Int) -> Void
    /// All as wide, so the space between them is the slider's between its stops
    @ScaledMetric(relativeTo: .subheadline) private var labelWidth = 48.0

    /// The chord each level but the last adds to the one before it
    private static let examples = ["A", "Am", "A7", "D/F#"]
    /// How far the slider's first and last stops are from its ends: half its thumb
    private static let thumbInset = 14.0

    var body: some View {
        ViewThatFits(in: .horizontal) {
            row(Array(0...SimplifyChordsUiState.originalLevel))
            row([0, SimplifyChordsUiState.originalLevel])
        }
        // the first and last labels are centered under the slider's ends, so they reach past them
        .padding(.horizontal, Self.thumbInset - labelWidth / 2)
    }

    private func row(_ levels: [Int]) -> some View {
        HStack(spacing: 0) {
            ForEach(levels, id: \.self) { level in
                if level != levels.first { Spacer(minLength: 0) }
                Button { onLevelClick(level) } label: {
                    Text(label(level))
                        .font(.subheadline.weight(level == simplify.level ? .bold : .regular))
                        .foregroundStyle(level == simplify.level ? Color.accentColor : Color.secondary)
                        .fixedSize()
                        .frame(minWidth: labelWidth, minHeight: 32)
                        .contentShape(Rectangle())
                }
                // several buttons in a form's row are only tapped one at a time with a style of their own
                .buttonStyle(.plain)
                .accessibilityLabel(L.s("simplify_level_\(level)"))
                .accessibilityAddTraits(level == simplify.level ? .isSelected : [])
            }
        }
    }

    private func label(_ level: Int) -> String {
        guard level < Self.examples.count else { return L.s("simplify_stop_original") }
        return (level > 0 ? "+ " : "") + simplify.notation.display(Self.examples[level])
    }
}

/// A kind of chord on C (`SimplifyChordsSheet.kt`'s chips), with the part that makes it this kind (its suffix) in bold
struct ChordQualityLabel: View {
    let quality: ChordQuality
    let notation: ChordNotation

    var body: some View {
        let root = notation.display("C")
        let chord = notation.display("C" + quality.suffix)
        var label = AttributedString(root)
        var suffix = AttributedString(String(chord.dropFirst(root.count)))
        suffix.inlinePresentationIntent = .stronglyEmphasized
        label.append(suffix)
        return Text(label).font(.body.monospaced())
    }
}

extension ChordQuality {
    /// The `chord_quality_*` string with its name; its explanation is the same key + `_description`
    var nameKey: String {
        switch self {
        case .major: "chord_quality_major"
        case .minor: "chord_quality_minor"
        case .dom7: "chord_quality_dom7"
        case .min7: "chord_quality_min7"
        case .maj7: "chord_quality_maj7"
        case .sus4: "chord_quality_sus4"
        case .sus2: "chord_quality_sus2"
        case .dim: "chord_quality_dim"
        case .aug: "chord_quality_aug"
        case .power: "chord_quality_power"
        case .six: "chord_quality_six"
        case .minorSix: "chord_quality_minor_six"
        case .add9: "chord_quality_add9"
        case .sevenSus4: "chord_quality_seven_sus4"
        case .minMaj7: "chord_quality_min_maj7"
        case .dim7: "chord_quality_dim7"
        case .halfDim: "chord_quality_half_dim"
        }
    }
}

extension ChordCommonness {
    var key: String {
        switch self {
        case .veryCommon: "chord_commonness_very_common"
        case .common: "chord_commonness_common"
        case .uncommon: "chord_commonness_uncommon"
        case .rare: "chord_commonness_rare"
        }
    }
}

/// Write or change the user's private note on a tab
struct NoteSheet: View {
    let initial: String
    let onSave: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var text: String
    /// Asking whether to throw away what was written
    @State private var confirmingDiscard = false
    @FocusState private var focused: Bool

    private var hasChanges: Bool { text != initial }

    init(initial: String, onSave: @escaping (String) -> Void) {
        self.initial = initial
        self.onSave = onSave
        _text = State(initialValue: initial)
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField(L.s("tab_note_hint"), text: $text, axis: .vertical).lineLimit(3...12)
                    .focused($focused)
            }
            .onAppear { focused = true }
            .navigationTitle(L.s("tab_note_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_close")) { if hasChanges { confirmingDiscard = true } else { dismiss() } }
                        .confirmationDialog(L.s("title_discard_tab_changes"), isPresented: $confirmingDiscard, titleVisibility: .visible) {
                            Button(L.s("action_discard_tab_changes"), role: .destructive) { dismiss() }
                            Button(L.s("action_keep_editing"), role: .cancel) {}
                        }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_save")) {
                        onSave(text)
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.medium])
        // a swipe down would throw away what was written
        .interactiveDismissDisabled(hasChanges)
    }
}
