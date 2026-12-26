import SharedStubs
import SwiftUI

/// The chord sheet (`ChordModalBottomSheet.kt`): every shape of the tapped chord, a page each, with the
/// instrument and tuning to show them for
struct ChordSheet: View {
    let details: ChordDetailsUiState
    let chords: TabChordsUiState
    /// Whether the tab behind the sheet is landscape, whose chords are pinned or not apart from portrait
    let landscape: Bool
    let viewModel: any TabViewModeling
    /// Close the sheet and open the Tabs Lite Pro screen, to get Pro for an instrument or tuning that needs it
    let onGetPro: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var showsMissingNote = false
    /// What was just picked that needs Pro (the key of a string), or nil
    @State private var proNeeded: String?

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                if let simplified = details.simplified { chordSwitch(simplified) }
                content
            }
            .padding()
            .frame(maxHeight: .infinity, alignment: .top)
            .navigationTitle(shownChord)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    ChordSettingsMenu(chords: chords, landscape: landscape, viewModel: viewModel, from: .chordSheet) { proNeeded = $0 }
                }
                if !details.variations.isEmpty, let missingNote {
                    ToolbarItem(placement: .principal) {
                        HStack(spacing: 4) {
                            Text(shownChord).font(.headline)
                            Button { showsMissingNote = true } label: { Image(systemName: "info.circle") }
                                .accessibilityLabel(L.s("chord_missing_info_description"))
                                .popover(isPresented: $showsMissingNote) {
                                    Text(missingNote)
                                        .font(.subheadline)
                                        .fixedSize(horizontal: false, vertical: true)
                                        .padding()
                                        .frame(width: 280)
                                        .presentationCompactAdaptation(.popover)
                                }
                        }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_done")) { dismiss() }
                }
            }
        }
        .proNeededAlert($proNeeded, onGetPro: onGetPro)
        .presentationDetents([.medium, .large])
    }

    /// Switches between the simpler chord shown in the tab and the one the tab has
    private func chordSwitch(_ simplified: SimplifiedChordUiState) -> some View {
        Picker(L.s("simplify_title"), selection: Binding(
            get: { simplified.showsOriginal },
            set: { viewModel.onChordDetailsOriginalChange(showOriginal: $0) }
        )) {
            Text(chords.chordNotation.display(simplified.simpler) + " · " + L.s("chord_shown_simplified")).tag(false)
            Text(chords.chordNotation.display(simplified.original) + " · " + L.s("chord_shown_original")).tag(true)
        }
        .pickerStyle(.segmented)
    }

    /// The chord the diagrams are of: a simpler one when there are no shapes for the one tapped
    private var shownChord: String { chords.chordNotation.display(details.simplerChord ?? details.chord) }

    /// What to say when there are no shapes for the chord (`missingChordNote`), or nil when its own are shown
    private var missingNote: String? {
        let chord = chords.chordNotation.display(details.chord)
        let missing: String
        if let simpler = details.simplerChord {
            missing = L.s("chord_missing_simpler_shown", chord, chords.chordNotation.display(simpler))
        } else if details.variations.isEmpty {
            missing = L.s("chord_missing", chord)
        } else {
            return nil
        }
        return details.missingReported ? missing + " " + L.s("chord_missing_reported") : missing
    }

    @ViewBuilder private var content: some View {
        switch details.loadingState {
        case .loading, .notStarted:
            ProgressView().frame(maxWidth: .infinity, minHeight: 200)
        case .error:
            ContentUnavailableView(L.error(details.loadingState) ?? L.s("error"), systemImage: "questionmark.square.dashed")
        case .success:
            if chords.instrument == .piano {
                TabView {
                    ForEach(details.pianoVoicings, id: \.self) { voicing in
                        VStack(spacing: 8) {
                            PianoKeyboardView(voicing: voicing).padding(.horizontal)
                            Text(voicing.inversion == 0 ? L.s("piano_root_position") : L.s("piano_inversion", voicing.inversion))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .always))
                .indexViewStyle(.page(backgroundDisplayMode: .always))
            } else {
                // with nothing to draw there's room to say why; otherwise it's behind the info button
                if details.variations.isEmpty, let missingNote {
                    Text(missingNote)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                }
                TabView {
                    ForEach(details.variations) { variation in
                        ChordDiagramView(variation: variation, stringLabels: chords.tuning?.stringLabels)
                            .padding(.horizontal, 48)
                            .padding(.bottom, 36)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .always))
                .indexViewStyle(.page(backgroundDisplayMode: .always))
            }
        }
    }
}

/// The instrument, tuning, flats and notation for chords (`ChordSettingsMenu.kt`, `InstrumentSelector.kt`).
/// Tabs Lite Pro instruments and tunings are marked Pro, and picking one without Pro calls `onProNeeded` instead;
/// an edition without Pro leaves them out (`instrumentOptions`, `tuningOptions`).
struct ChordSettingsMenu: View {
    let chords: TabChordsUiState
    /// Whether the tab is landscape, whose chords are pinned or not apart from portrait
    let landscape: Bool
    let viewModel: any TabViewModeling
    let from: UseFlatsToggleLocation
    /// Given the key of the string that says what needs Pro. The screen shows it, as a menu can't show an alert.
    let onProNeeded: (String) -> Void

    var body: some View {
        Menu {
            InstrumentTuningPickers(
                instruments: chords.instrumentOptions.map { InstrumentPickerOption(value: $0, label: $0.label, isPro: $0.isPlus) },
                instrument: Binding(get: { chords.instrument }, set: { instrument in
                    if instrument.isPlus && !chords.isPlus { onProNeeded("message_instrument_pro_needed") } else { viewModel.onInstrumentSelected(instrument: instrument) }
                }),
                tunings: chords.tuningOptions.map { InstrumentPickerOption(value: $0, label: $0.label, isPro: $0.isPlus) },
                tuning: Binding(get: { chords.tuning ?? chords.tuningOptions.first }, set: { tuning in
                    guard let tuning else { return }
                    if tuning.isAvailable(isPlus: chords.isPlus) { viewModel.onTuningSelected(tuning: tuning) } else { onProNeeded("message_tuning_pro_needed") }
                }),
                isPlus: chords.isPlus
            )
            Toggle(L.s("tab_use_flats"), isOn: Binding(get: { chords.useFlats }, set: { viewModel.onUseFlatsToggled(useFlats: $0, from: from) }))
            Toggle(L.s("ios_pin_chords"), isOn: Binding(
                get: { chords.isPinned(landscape: landscape) },
                set: { viewModel.onChordsPinnedToggled(pinChords: $0, landscape: landscape) }
            ))
            Picker(L.s("chord_notation_title"), selection: Binding(get: { chords.chordNotation }, set: { viewModel.onChordNotationChange(notation: $0) })) {
                ForEach(ChordNotation.allCases, id: \.self) { Text($0.label).tag($0) }
            }
            .pickerStyle(.menu)
        } label: {
            Label(L.s("chord_settings_action"), systemImage: "guitars")
        }
    }
}

/// The tab's chords pinned in a strip, for playing without tapping each one (`PinnedChords.kt`)
struct PinnedChordsStrip: View {
    let chords: TabChordsUiState
    let onChordClick: (String) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 12) { PinnedChordButtons(chords: chords, onChordClick: onChordClick) }
                .padding(.horizontal)
                .padding(.vertical, 6)
        }
        .background(.bar)
    }
}

/// A button for each pinned chord, with its name and diagram, which opens the chord
private struct PinnedChordButtons: View {
    let chords: TabChordsUiState
    let onChordClick: (String) -> Void

    static func width(_ instrument: Instrument) -> CGFloat { instrument == .piano ? 96 : 56 }

    var body: some View {
        if chords.instrument == .piano {
            ForEach(chords.pinnedPianoChords, id: \.self) { voicing in
                button(voicing.chordId) { PianoKeyboardView(voicing: voicing) }
            }
        } else {
            ForEach(chords.pinnedVariations) { variation in
                button(variation.chordId) { ChordDiagramView(variation: variation, showStringLabels: false, labelSize: 10) }
            }
        }
    }

    private func button(_ chordId: String, @ViewBuilder diagram: () -> some View) -> some View {
        Button { onChordClick(chordId) } label: {
            VStack(spacing: 2) {
                Text(chords.chordNotation.display(chordId)).font(.caption.bold())
                diagram().frame(width: Self.width(chords.instrument))
            }
        }
        .buttonStyle(.plain)
        .hoverEffect()
    }
}

/// Measures the space a screen has, when put in its background. It reaches under the bars, so the size doesn't
/// depend on them: they can move while a sheet opens, and a size that follows them lays the screen out again,
/// which moves them again, without end.
struct SpaceReader: View {
    @Binding var space: CGSize

    var body: some View {
        Color.clear
            .onGeometryChange(for: CGSize.self) { proxy in
                CGSize(width: proxy.size.width.rounded(), height: proxy.size.height.rounded())
            } action: { space = $0 }
            .ignoresSafeArea(edges: .vertical)
    }
}

extension View {
    /// Keeps the bars' backgrounds while `ChordRail` is shown. The system hides a bar's background when nothing is
    /// scrolled under it, and it can go by the rail's scrolling rather than the tab's, whose text then shows
    /// through the bar.
    func barsStayOpaque(_ withRail: Bool) -> some View {
        toolbarBackground(withRail ? .visible : .automatic, for: .navigationBar, .tabBar)
    }
}

/// The pinned chords down the side of the screen in landscape, where a strip would take height from the tab
/// (`ChordRail` in `PinnedChords.kt`). The user drags the handle on its edge to make it more or fewer chords wide,
/// or shut to unpin them; until they do, it's one chord wide, or up to two on an iPad if one column doesn't fit.
struct ChordRail: View {
    let chords: TabChordsUiState
    /// The space it shares with the tab, or the remote's controls. It takes at most half its width.
    let space: CGSize
    /// Room left below the last chord
    var bottomClearance: CGFloat = 6
    let onChordClick: (String) -> Void
    let onColumnsChange: (Int) -> Void
    /// The handle was dragged shut
    var onUnpin: () -> Void = {}

    /// The width while the handle is dragged, kept until the saved one catches up
    @State private var draggedColumns: Int?
    /// How many chords wide it was when the drag started
    @State private var startColumns: Int?
    /// Reset when the drag ends or is cancelled
    @GestureState private var isDragging = false
    @State private var gridHeight: CGFloat = 0
    @Environment(\.layoutDirection) private var layoutDirection

    private static let gap: CGFloat = 12
    private static let padding: CGFloat = 12
    private static let handleWidth: CGFloat = 32

    private var chordWidth: CGFloat { PinnedChordButtons.width(chords.instrument) }
    private var chordCount: Int { chords.instrument == .piano ? chords.pinnedPianoChords.count : chords.pinnedVariations.count }

    private var widest: Int {
        TabPageLayout.widestChordRail(
            availableWidth: space.width / 2 - 2 * Self.padding,
            chordWidth: chordWidth,
            gap: Self.gap,
            chordCount: chordCount
        )
    }

    private var columns: Int {
        if let chosen = draggedColumns ?? chords.pinnedColumns { return min(max(chosen, 1), widest) }
        return min(fittedColumns, widest)
    }

    /// The width until the user chooses one. The chords are all as high as each other, so the height of one column
    /// follows from a chord's.
    private var fittedColumns: Int {
        let chordHeight = chordWidth / (chords.instrument == .piano ? 2.4 : 0.8) + nameHeight
        let oneColumn = CGFloat(chordCount) * (chordHeight + Self.gap) - Self.gap
        return TabPageLayout.chordRailColumns(
            maxColumns: TabPageLayout.maxChordRailColumns(smallestWidth: min(space.width, space.height)),
            oneColumnHeight: Int(oneColumn),
            availableHeight: Int(gridHeight - Self.padding - bottomClearance)
        )
    }

    /// A chord's name and the space below it
    @ScaledMetric(relativeTo: .caption) private var nameHeight: CGFloat = 18

    var body: some View {
        ScrollView(.vertical, showsIndicators: false) {
            LazyVGrid(columns: Array(repeating: GridItem(.fixed(chordWidth), spacing: Self.gap, alignment: .top), count: columns), spacing: Self.gap) {
                PinnedChordButtons(chords: chords, onChordClick: onChordClick)
            }
            .padding(.horizontal, Self.padding)
            .padding(.top, Self.padding)
            .padding(.bottom, bottomClearance)
        }
        .frame(width: CGFloat(columns) * (chordWidth + Self.gap) - Self.gap + 2 * Self.padding)
        .onGeometryChange(for: CGFloat.self) { $0.size.height.rounded() } action: { gridHeight = $0 }
        .background(.bar)
        // dragged shut: letting go unpins it
        .opacity(draggedColumns == 0 ? 0.4 : 1)
        .overlay(alignment: .leading) { Rectangle().fill(Color(.separator)).frame(width: 1).ignoresSafeArea() }
        .overlay(alignment: .leading) {
            // centered on the edge; one chord wide, it can still be dragged shut
            handle.offset(x: (layoutDirection == .rightToLeft ? 1 : -1) * Self.handleWidth / 2)
        }
        .sensoryFeedback(.selection, trigger: draggedColumns) { _, dragged in dragged != nil }
        .onChange(of: chords.pinnedColumns) { _, _ in draggedColumns = nil }
        .onChange(of: isDragging) { _, dragging in
            // a cancelled drag doesn't end, so put the width back
            if !dragging, startColumns != nil {
                startColumns = nil
                draggedColumns = nil
            }
        }
    }

    private var handle: some View {
        Capsule()
            .fill(isDragging ? Color.primary : Color.secondary)
            .frame(width: isDragging ? 8 : 5, height: 44)
            .frame(width: Self.handleWidth, height: 72)
            .contentShape(Rectangle())
            .hoverEffect()
            // in the window's coordinates, since the handle moves with the edge as it's dragged
            .gesture(
                DragGesture(minimumDistance: 1, coordinateSpace: .global)
                    .updating($isDragging) { _, dragging, _ in dragging = true }
                    .onChanged { drag in
                        let start = startColumns ?? columns
                        startColumns = start
                        let snapped = snappedColumns(drag, from: start)
                        if snapped != columns { draggedColumns = snapped }
                    }
                    .onEnded { drag in
                        let start = startColumns ?? columns
                        startColumns = nil
                        choose(snappedColumns(drag, from: start), instead: start)
                    }
            )
            .accessibilityElement()
            .accessibilityIdentifier("pinned-chords-width")
            .accessibilityLabel(L.s("pinned_chords_width_description"))
            .accessibilityValue(L.plural("pinned_chords_width_value", columns))
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment: choose(min(columns + 1, widest), instead: columns)
                case .decrement: choose(max(columns - 1, 1), instead: columns)
                @unknown default: break
                }
            }
    }

    private func snappedColumns(_ drag: DragGesture.Value, from start: Int) -> Int {
        // the rail is on the trailing side, so it grows towards the leading one
        let distance = drag.translation.width * (layoutDirection == .rightToLeft ? 1 : -1)
        return TabPageLayout.draggedChordRailColumns(startColumns: start, distance: distance, columnWidth: chordWidth + Self.gap, widest: widest)
    }

    private func choose(_ chosen: Int, instead current: Int) {
        if chosen == 0 {
            draggedColumns = nil
            onUnpin()
        } else if chosen == current {
            draggedColumns = nil
        } else {
            draggedColumns = chosen
            onColumnsChange(chosen)
        }
    }
}
