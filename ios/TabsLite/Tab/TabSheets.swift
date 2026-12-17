import SharedStubs
import SwiftUI

/// The tab's details above its content (`TabSummary.kt`, `TabDescription.kt`, `TabRating.kt`, `TabNote.kt`)
struct TabHeader: View {
    let state: TabUiState
    let tab: Tab
    let viewModel: any TabViewModeling
    let onArtist: () -> Void
    let onVersion: (Tab) -> Void
    let onSignIn: () -> Void
    let onEditNote: () -> Void
    @State private var descriptionExpanded = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(tab.songName)
                .font(.largeTitle.bold())
                .accessibilityAddTraits(.isHeader)
            Button(action: onArtist) {
                Text(tab.artistName).font(.title3)
            }
            .buttonStyle(.plain)
            .hoverEffect()
            .foregroundStyle(.tint)

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 16) { details }
                VStack(alignment: .leading, spacing: 4) { details }
            }
            .font(.subheadline)
            .foregroundStyle(.secondary)

            if !tab.versionDescription.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    Text(tab.versionDescription)
                        .font(.callout)
                        .lineLimit(descriptionExpanded ? nil : 3)
                    if tab.versionDescription.count > 160 || tab.versionDescription.contains("\n") {
                        Button(descriptionExpanded ? L.s("action_collapse_tab_description") : L.s("action_expand_tab_description")) {
                            withAnimation { descriptionExpanded.toggle() }
                        }
                        .font(.footnote)
                    }
                }
            }

            HStack(spacing: 12) {
                if state.songVersions.count > 1 {
                    Menu {
                        ForEach(state.songVersions) { version in
                            Button { onVersion(version) } label: {
                                Text(Self.versionLabel(version))
                            }
                            .disabled(version.tabId == tab.tabId)
                        }
                    } label: {
                        Label(L.s("tab_version_abbreviation", String(tab.version)), systemImage: "square.stack")
                    }
                    .menuStyle(.button)
                    .buttonStyle(.bordered)
                }
                RatingStars(rating: tab.rating, votes: tab.votes)
            }

            // there's no rating or note without accounts
            if state.showRating { ratingRow }
            if state.showNote { noteRow }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// A version in the versions menu: its type, number and rating
    private static func versionLabel(_ version: Tab) -> String {
        let type = version.tabType?.label ?? version.type
        let number = L.s("tab_version_number", version.version)
        let rating = version.rating.formatted(.number.precision(.fractionLength(1)))
        return "\(type) · \(number) · ★ \(rating)"
    }

    @ViewBuilder private var details: some View {
        if let type = tab.tabType { TabTypeLabel(type: type) }
        // left out when they aren't known
        if !tab.difficulty.isEmpty { Text(L.s("tab_difficulty", tab.difficultyLabel)) }
        if !tab.tuning.isEmpty { Text(L.s("tab_tuning", tab.tuning)) }
        Text(L.s("tab_capo", L.capo(tab.capo)))
        if !tab.tonalityName.isEmpty { Text(L.s("tab_key", tab.tonalityName)) }
        Text(L.s("tab_author", tab.contributorUserName))
    }

    @ViewBuilder private var ratingRow: some View {
        if state.canRate {
            HStack {
                Text(L.s("tab_your_rating")).font(.subheadline)
                RatingPicker(myRating: state.myRating) { viewModel.onRate(stars: $0) }
            }
        } else {
            Button(L.s("tab_sign_in_to_rate"), action: onSignIn).font(.subheadline)
        }
    }

    @ViewBuilder private var noteRow: some View {
        if state.canEditNote && state.noteState == .loading {
            Label(L.s("tab_note_loading"), systemImage: "note.text").font(.subheadline).foregroundStyle(.secondary)
        } else if state.canEditNote && state.noteState == .failed {
            // not "no note": one may be there, which a new note would replace
            HStack {
                Label(L.s("tab_note_load_failed"), systemImage: "exclamationmark.triangle").font(.subheadline)
                Spacer()
                Button(L.s("generic_action_try_again")) { viewModel.onRetryNote() }.font(.subheadline)
            }
        } else if let note = state.myNote {
            Button(action: onEditNote) {
                VStack(alignment: .leading, spacing: 4) {
                    Label(L.s("tab_note_title"), systemImage: "note.text").font(.caption.bold())
                    Text(note).font(.callout).multilineTextAlignment(.leading)
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(.yellow.opacity(0.18), in: RoundedRectangle(cornerRadius: 10))
            }
            .buttonStyle(.plain)
            .hoverEffect()
            .accessibilityHint(L.s("tab_edit_note"))
        } else if state.canEditNote {
            Button(action: onEditNote) { Label(L.s("tab_add_note"), systemImage: "note.text.badge.plus") }
                .font(.subheadline)
        } else {
            Button(L.s("tab_sign_in_to_add_note"), action: onSignIn).font(.subheadline)
        }
    }
}

/// Transpose and simplify, above the content (`TabTransposeSection.kt`)
struct TransposeBar: View {
    let state: TabUiState
    let viewModel: any TabViewModeling
    let onSimplify: () -> Void

    var body: some View {
        HStack {
            Stepper {
                Text(L.s("tab_transpose", state.transpose)).monospacedDigit()
            } onIncrement: {
                viewModel.onTransposeUpClick()
            } onDecrement: {
                viewModel.onTransposeDownClick()
            }
            .contextMenu {
                Button(L.s("generic_action_clear")) { viewModel.onTransposeResetClick() }
            }
            .accessibilityValue(String(state.transpose))
            Spacer(minLength: 16)
            Button(action: onSimplify) {
                Label(L.s("tab_simplify"), systemImage: state.chords.simplify.active ? "wand.and.stars.inverse" : "wand.and.stars")
            }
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
                        } minimumValueLabel: {
                            Text(L.s("simplify_beginner")).font(.caption)
                        } maximumValueLabel: {
                            Text(L.s("simplify_advanced")).font(.caption)
                        }
                        .accessibilityValue(L.s("simplify_level_\(simplify.level)"))
                    }
                }

                // anyone can open the options; without Pro they're disabled and show what the slider's level
                // keeps, which is what applies, with a button to get Pro. An edition without Pro hides them.
                if simplify.showCustomize { customizeSection }
            }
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

    /// Customizing what each level keeps (Pro)
    private var customizeSection: some View {
        Section {
            Toggle(isOn: Binding(get: { simplify.customize }, set: { viewModel.onSimplifyCustomizeToggled(customize: $0) })) {
                HStack { Text(L.s("simplify_customize")); ProBadge(isPlus: simplify.isPlus) }
            }
            if simplify.customize {
                let customization = simplify.isPlus ? simplify.customization : ChordCustomization()
                // the chord names stay enabled, so anyone can long-press one to read about it
                ForEach(ChordQuality.allCases.filter { $0 != .major }, id: \.self) { quality in
                    HStack {
                        ChordQualityLabel(quality: quality, notation: simplify.notation)
                            .onLongPressGesture { infoQuality = quality }
                            .accessibilityAction(named: L.s("simplify_quality_info_action")) { infoQuality = quality }
                        Spacer()
                        Toggle("", isOn: Binding(
                            get: { customization.keeps(quality, level: simplify.level) },
                            set: { viewModel.onSimplifyQualityToggled(quality: quality, keep: $0) }
                        ))
                        .labelsHidden()
                        .disabled(!simplify.isPlus)
                    }
                }
                Group {
                    Toggle(isOn: Binding(get: { customization.keepBass ?? (simplify.level >= 3) }, set: { viewModel.onSimplifyKeepBassToggled(keep: $0) })) { Text(L.styled("simplify_keep_bass")) }
                    Toggle(L.s("simplify_keep_repeats"), isOn: Binding(get: { customization.keepsRepeats(level: simplify.level) }, set: { viewModel.onSimplifyKeepRepeatsToggled(keep: $0) }))
                }
                .disabled(!simplify.isPlus)
                if !simplify.isPlus {
                    Text(L.s("simplify_plus_needed")).font(.subheadline)
                    Button(L.s("plus_action_get"), action: onGetPro)
                }
            }
        } footer: {
            if simplify.customize {
                Text(L.s("simplify_customize_description"))
            }
        }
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
    @FocusState private var focused: Bool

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
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_save")) {
                        onSave(text)
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.medium])
    }
}
