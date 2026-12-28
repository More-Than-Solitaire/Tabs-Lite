import SharedStubs
import SwiftUI

/// The tab's settings, in a panel at the end of the screen with the tab beside it to see what they change
/// (`TvTabSettingsPanel` on Android TV): the key, text size, speed, chords, font and the song's other versions
struct TVTabSettings: View {
    let viewModel: any TabViewModeling
    /// Opens another version of the song, the artist's songs, or the account
    let onOpen: (TVRoute) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var reporting = false
    /// Whether the keys to choose from are listed, so they aren't in the way of the remote until asked for
    @State private var showingKeys = false
    /// The sections of versions the user opened or closed; the others are open only if they're the first, the kind of the tab shown
    @State private var changedVersionGroups: [NewTabKind: Bool] = [:]

    private var state: TabUiState { viewModel.state }

    /// How far one press moves the speed, on its slider of 0 to 1
    private static let speedStep = 0.1
    private static let zoomStep = 1.1

    var body: some View {
        HStack(spacing: 0) {
            Spacer()
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    steppers
                    if state.hasChords { chordSettings }
                    Toggle(L.s("tab_use_monospace"), isOn: Binding(
                        get: { state.fontStyle == .mono },
                        set: { viewModel.onFontStyleChange(style: $0 ? .mono : .modern) }
                    ))
                    if state.showRating { rating }
                    if let tab = state.tab, !tab.artistId.isEmpty {
                        Button {
                            dismiss()
                            onOpen(.artist(artistId: tab.artistId, name: tab.artistName))
                        } label: {
                            Label(L.s("tab_tv_artist_tabs", tab.artistName), systemImage: "person").lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                    Button {
                        viewModel.onReload()
                        dismiss()
                    } label: {
                        Label(L.s("generic_action_reload"), systemImage: "arrow.clockwise").frame(maxWidth: .infinity, alignment: .leading)
                    }
                    Button { reporting = true } label: {
                        Label(L.s("tab_action_report_problem"), systemImage: "flag").frame(maxWidth: .infinity, alignment: .leading)
                    }
                    versions
                }
                .padding(60)
            }
            .frame(width: 800)
            .background(.regularMaterial)
        }
        .ignoresSafeArea()
        .presentationBackground(.clear)
        .onPlayPauseCommand { viewModel.onAutoscrollButtonClick() }
        .onAppear { viewModel.onVersionsOpened() }
        .sheet(isPresented: $reporting) {
            TVFeedbackForm(heading: L.s("feedback_title_tab")) { viewModel.sendFeedback(message: $0, email: $1) }
        }
    }

    @ViewBuilder private var steppers: some View {
        if state.hasChords {
            TVStepper(
                label: L.s("tab_remote_transpose_label"), value: state.transpose > 0 ? "+\(state.transpose)" : "\(state.transpose)",
                lessLabel: L.s("tab_remote_transpose_down"), moreLabel: L.s("tab_remote_transpose_up"),
                onLess: { viewModel.onTransposeDownClick() }, onMore: { viewModel.onTransposeUpClick() }
            )
            if let picker = KeyPickerState(state), !picker.choices.isEmpty { easierKeys(picker) }
        }
        TVStepper(
            label: L.s("tab_remote_text_size"), value: "\(Int(state.fontSizeSp.rounded()))",
            lessLabel: L.s("tab_remote_text_smaller"), moreLabel: L.s("tab_remote_text_bigger"),
            onLess: { zoom(1 / Self.zoomStep) }, onMore: { zoom(Self.zoomStep) }
        )
        TVStepper(
            label: L.s("tab_remote_speed_label"), value: "\(Int((state.autoscroll.sliderPosition * 10).rounded()))",
            lessLabel: L.s("tab_remote_speed_slower"), moreLabel: L.s("tab_remote_speed_faster"),
            onLess: { changeSpeed(by: -Self.speedStep) }, onMore: { changeSpeed(by: Self.speedStep) }
        )
    }

    @ViewBuilder private func easierKeys(_ picker: KeyPickerState) -> some View {
        Button { showingKeys.toggle() } label: {
            HStack {
                Text(L.s("tab_easier_keys"))
                Spacer()
                Image(systemName: showingKeys ? "chevron.up" : "chevron.down")
            }
        }
        if showingKeys {
            ForEach(picker.choices, id: \.self) { choice in
                Button { viewModel.onKeyChosen(steps: choice.transpose) } label: { KeyChoiceLabel(picker: picker, choice: choice) }
                    .accessibilityAddTraits(choice.isSameKey(as: picker.keys.current) ? .isSelected : [])
            }
        }
    }

    @ViewBuilder private var chordSettings: some View {
        Divider()
        let simplify = state.chords.simplify
        TVOptionMenu(
            label: L.s("tab_simplify"),
            options: Array((0...SimplifyChordsUiState.originalLevel).reversed()),
            selected: simplify.level,
            name: { L.s("simplify_level_\($0)") },
            onSelect: { viewModel.onSimplifyLevelChange(level: $0) }
        )
        if simplify.showCustomize { customize(simplify) }
        TVChordSettings(viewModel: viewModel, from: .menu, onGetPro: getPro)
        Divider()
    }

    /// Which kinds of chord simplifying keeps, a Pro feature: without Pro, a button to get it
    @ViewBuilder private func customize(_ simplify: SimplifyChordsUiState) -> some View {
        if simplify.isPlus {
            Toggle(L.s("simplify_customize"), isOn: Binding(get: { simplify.customize }, set: { viewModel.onSimplifyCustomizeToggled(customize: $0) }))
            if simplify.customize {
                // major chords are always kept
                ForEach(ChordQuality.allCases.filter { $0 != .major }, id: \.self) { quality in
                    Toggle(simplify.notation.display("C" + quality.suffix), isOn: Binding(
                        get: { simplify.customization.keeps(quality, level: simplify.level) },
                        set: { viewModel.onSimplifyQualityToggled(quality: quality, keep: $0) }
                    ))
                }
                Toggle(isOn: Binding(get: { simplify.customization.keepBass ?? (simplify.level >= 3) }, set: { viewModel.onSimplifyKeepBassToggled(keep: $0) })) {
                    Text(L.styled("simplify_keep_bass"))
                }
                Toggle(L.s("simplify_keep_repeats"), isOn: Binding(
                    get: { simplify.customization.keepsRepeats(level: simplify.level) },
                    set: { viewModel.onSimplifyKeepRepeatsToggled(keep: $0) }
                ))
            }
        } else {
            Button(action: getPro) {
                HStack {
                    Text(L.s("simplify_customize"))
                    Spacer()
                    Label(L.s("plus_badge"), systemImage: "lock.fill").foregroundStyle(.secondary)
                }
            }
        }
    }

    private func getPro() {
        dismiss()
        onOpen(.account)
    }

    /// The user's stars, or a button to sign in, which rating needs
    @ViewBuilder private var rating: some View {
        if state.canRate {
            Text(L.s("tab_your_rating"))
            HStack(spacing: 12) {
                ForEach(1...5, id: \.self) { stars in
                    Button { viewModel.onRate(stars: stars) } label: { Image(systemName: stars <= state.myRating ?? 0 ? "star.fill" : "star") }
                        .accessibilityLabel(L.plural("tab_rate_stars", stars))
                }
            }
            .focusSection()
        } else {
            Button {
                dismiss()
                onOpen(.account)
            } label: {
                Label(L.s("tab_sign_in_to_rate"), systemImage: "star").frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    @ViewBuilder private var versions: some View {
        // last, since a popular song has dozens
        if state.versionGroups.contains(where: { $0.versions.contains { $0.tabId != state.tab?.tabId } }) {
            Text(L.s("tab_tv_versions")).font(.headline).foregroundStyle(.secondary).padding(.top, 20)
            ForEach(state.versionGroups) { group in
                let isExpanded = changedVersionGroups[group.kind] ?? (group.kind == state.versionGroups.first?.kind)
                Button { changedVersionGroups[group.kind] = !isExpanded } label: {
                    HStack {
                        Text(L.s("song_versions_type_tab", group.kind.label, group.versions.count)).font(.headline)
                        Spacer()
                        Image(systemName: isExpanded ? "chevron.up" : "chevron.down")
                    }
                }
                if isExpanded { ForEach(group.versions, id: \.tabId) { versionButton($0) } }
            }
        }
    }

    private func versionButton(_ version: Tab) -> some View {
        let isCurrent = version.tabId == state.tab?.tabId
        return Button {
            dismiss()
            if !isCurrent { onOpen(.tab(tabId: version.tabId)) }
        } label: {
            HStack {
                if isCurrent { Image(systemName: "checkmark") }
                Text(version.versionMenuTitle)
                Spacer()
                Text(version.ratingSummary).foregroundStyle(.secondary)
            }
        }
        .accessibilityAddTraits(isCurrent ? .isSelected : [])
    }

    private func zoom(_ factor: Double) {
        viewModel.onZoom(zoomFactor: factor)
        viewModel.onZoomFinished()
    }

    private func changeSpeed(by step: Double) {
        viewModel.onAutoscrollSliderValueChange(newValue: min(max(state.autoscroll.sliderPosition + step, 0), 1))
        viewModel.onAutoscrollSliderValueChangeFinished()
    }
}

/// The instrument, tuning, flats and names of the chords. Picking a Pro instrument or tuning without Pro says so and offers `onGetPro`;
/// an edition without Pro has none here.
struct TVChordSettings: View {
    let viewModel: any TabViewModeling
    let from: UseFlatsToggleLocation
    let onGetPro: () -> Void
    /// What was just picked that needs Pro (the key of a string), or nil
    @State private var proNeeded: String?

    private var chords: TabChordsUiState { viewModel.state.chords }

    var body: some View {
        TVOptionMenu(
            label: L.s("ios_tuner_instrument"), options: chords.instrumentOptions, selected: chords.instrument, name: { proLabel($0.label, isPro: $0.isPlus) },
            onSelect: { if $0.isPlus && !chords.isPlus { proNeeded = "message_instrument_pro_needed" } else { viewModel.onInstrumentSelected(instrument: $0) } }
        )
        .proNeededAlert($proNeeded, onGetPro: onGetPro)
        if let tuning = chords.tuning, chords.tuningOptions.count > 1 {
            TVOptionMenu(
                label: L.s("ios_tv_tuning"), options: chords.tuningOptions, selected: tuning, name: { proLabel($0.label, isPro: $0.isPlus) },
                onSelect: { if $0.isAvailable(isPlus: chords.isPlus) { viewModel.onTuningSelected(tuning: $0) } else { proNeeded = "message_tuning_pro_needed" } }
            )
        }
        TVOptionMenu(
            label: L.s("chord_notation_title"), options: ChordNotation.allCases, selected: chords.chordNotation, name: \.label,
            onSelect: { viewModel.onChordNotationChange(notation: $0) }
        )
        Toggle(L.s("tab_use_flats"), isOn: Binding(get: { chords.useFlats }, set: { viewModel.onUseFlatsToggled(useFlats: $0, from: from) }))
    }

    /// Says that a choice needs Pro, until the user has it
    private func proLabel(_ label: String, isPro: Bool) -> String { isPro && !chords.isPlus ? label + " · " + L.s("plus_badge") : label }
}

/// Every shape of a chord, with the instrument and tuning they're for
struct TVChordDetails: View {
    let viewModel: any TabViewModeling
    let onGetPro: () -> Void

    private var chords: TabChordsUiState { viewModel.state.chords }
    private let columns = Array(repeating: GridItem(.flexible(), spacing: 40, alignment: .top), count: 4)

    var body: some View {
        ZStack {
            if let details = viewModel.state.chordDetails {
                ScrollView {
                    VStack(alignment: .leading, spacing: 40) {
                        Text(chords.chordNotation.display(details.simplerChord ?? details.chord)).font(.title2)
                        HStack(alignment: .top, spacing: 60) {
                            VStack(alignment: .leading, spacing: 20) { TVChordSettings(viewModel: viewModel, from: .chordSheet, onGetPro: onGetPro) }
                                .frame(width: 600)
                                .focusSection()
                            shapes(details)
                                .frame(maxWidth: .infinity, alignment: .topLeading)
                                .focusSection()
                        }
                    }
                    .padding(80)
                }
            }
        }
        // the tab behind it would show through
        .presentationBackground(.regularMaterial)
    }

    @ViewBuilder private func shapes(_ details: ChordDetailsUiState) -> some View {
        if let error = L.error(details.loadingState) {
            Text(error).foregroundStyle(.secondary)
        } else if details.loadingState != .success {
            ProgressView()
        } else {
            VStack(alignment: .leading, spacing: 40) {
                if let note = chords.missingNote(details) { Text(note).foregroundStyle(.secondary) }
                // focusable, so the remote can scroll through them
                if chords.instrument == .piano {
                    ForEach(details.pianoVoicings, id: \.self) { voicing in
                        PianoKeyboardView(voicing: voicing).frame(width: 500).padding(20).focusable()
                    }
                } else {
                    LazyVGrid(columns: columns, spacing: 40) {
                        ForEach(details.variations) { variation in
                            ChordDiagramView(variation: variation, stringLabels: chords.tuning?.stringLabels, labelSize: 22)
                                .padding(12)
                                .focusable()
                        }
                    }
                }
            }
        }
    }
}

/// A setting changed a step at a time: its name, then − value +
private struct TVStepper: View {
    let label: String
    let value: String
    let lessLabel: String
    let moreLabel: String
    let onLess: () -> Void
    let onMore: () -> Void

    var body: some View {
        HStack(spacing: 20) {
            Text(label)
            Spacer()
            Button(action: onLess) { Image(systemName: "minus") }.accessibilityLabel(lessLabel)
            Text(value).monospacedDigit().frame(minWidth: 70)
            Button(action: onMore) { Image(systemName: "plus") }.accessibilityLabel(moreLabel)
        }
        .focusSection()
    }
}

/// A row that names a setting and its choice, and opens a menu of the choices
struct TVOptionMenu<Option: Hashable>: View {
    let label: String
    let options: [Option]
    let selected: Option
    let name: (Option) -> String
    let onSelect: (Option) -> Void

    var body: some View {
        Menu {
            ForEach(options, id: \.self) { option in
                Button { onSelect(option) } label: {
                    if option == selected { Label(name(option), systemImage: "checkmark") } else { Text(name(option)) }
                }
            }
        } label: {
            HStack {
                Text(label)
                Spacer()
                Text(name(selected)).foregroundStyle(.secondary).lineLimit(1)
            }
        }
        .accessibilityLabel("\(label), \(name(selected))")
    }
}
