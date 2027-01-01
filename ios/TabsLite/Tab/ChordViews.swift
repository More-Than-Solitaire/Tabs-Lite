import SharedStubs
import SwiftUI

/// The chord sheet (`ChordModalBottomSheet.kt`): every shape of the tapped chord, a page each, with the
/// instrument and tuning to show them for. `docked`, it's a panel beside the tab instead (`ChordDetailsPanel`).
struct ChordSheet: View {
    let details: ChordDetailsUiState
    let chords: TabChordsUiState
    /// Whether the tab behind the sheet is landscape, whose chords are pinned or not apart from portrait
    let landscape: Bool
    let viewModel: any TabViewModeling
    var docked = false
    /// Close the sheet and open the Tabs Lite Pro screen, to get Pro for an instrument or tuning that needs it
    let onGetPro: () -> Void
    @Environment(\.dismiss) private var dismiss
    /// Whether VoiceOver is on the panel's title, where it goes when the panel opens, as it does for a sheet by itself
    @AccessibilityFocusState private var titleFocused: Bool
    @State private var showsMissingNote = false
    /// What was just picked that needs Pro (the key of a string), or nil
    @State private var proNeeded: String?
    /// Picks it, once the user signs in to an account with Pro
    @State private var onUnlocked: () -> Void = {}

    /// How wide the docked panel is where the tab has `width`: enough for the instrument and tuning's names, if that leaves the tab most of it
    static func panelWidth(beside width: CGFloat) -> CGFloat { min(max((width * 0.36).rounded(), 264), 320) }

    var body: some View {
        Group {
            if docked { panel } else { sheet }
        }
        .proNeededAlert($proNeeded, onGetPro: onGetPro, onUnlocked: { onUnlocked() })
    }

    private var settingsMenu: some View {
        ChordSettingsMenu(chords: chords, landscape: landscape, viewModel: viewModel, from: .chordSheet) { message, pick in
            onUnlocked = pick
            proNeeded = message
        }
    }

    private var panel: some View {
        VStack(spacing: 8) {
            HStack(spacing: 4) {
                settingsMenu.frame(width: 44, height: 44)
                titleView.frame(maxWidth: .infinity).accessibilityFocused($titleFocused)
                Button { viewModel.onChordDetailsDismiss() } label: {
                    Label(L.s("generic_action_close"), systemImage: "xmark").frame(width: 44, height: 44).contentShape(Rectangle())
                }
            }
            .labelStyle(.iconOnly)
            if let simplified = details.simplified { chordSwitch(simplified) }
            // starts at the first shape of each chord
            content.frame(maxHeight: 440).id(details.chord)
        }
        .padding(.horizontal, 8)
        .padding(.bottom, 4)
        .frame(maxHeight: .infinity, alignment: .top)
        .background(.bar)
        .overlay(alignment: .leading) { Rectangle().fill(Color(.separator)).frame(width: 1).ignoresSafeArea() }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("chord-panel")
        .accessibilityAction(.escape) { viewModel.onChordDetailsDismiss() }
        .task(id: details.chord) { titleFocused = true }
    }

    private var sheet: some View {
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
                ToolbarItem(placement: .topBarLeading) { settingsMenu }
                ToolbarItem(placement: .principal) { titleView }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_done")) { dismiss() }
                }
            }
        }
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

    private var missingNote: String? { chords.missingNote(details) }

    /// The instrument and its tuning, which the shapes are for
    private var instrumentAndTuning: String {
        [chords.instrument.label, chords.tuning?.label].compactMap { $0 }.joined(separator: " · ")
    }

    /// The chord, what it's shown for, and a button that says what's missing of it
    private var titleView: some View {
        VStack(spacing: 0) {
            HStack(spacing: 4) {
                Text(shownChord).font(.headline)
                if !details.variations.isEmpty, let missingNote {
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
            Text(instrumentAndTuning)
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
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
                            PianoKeyboardView(voicing: voicing, notation: chords.chordNotation, showNoteNames: true).padding(.horizontal)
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
                            .padding(.horizontal, docked ? 24 : 48)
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
    /// Given the key of the string that says what needs Pro, and what picks it once the account has Pro. The screen shows it, as a menu
    /// can't show an alert.
    let onProNeeded: (_ message: String, _ pick: @escaping () -> Void) -> Void

    var body: some View {
        Menu {
            InstrumentTuningPickers(
                instruments: chords.instrumentOptions.map { InstrumentPickerOption(value: $0, label: $0.label, isPro: $0.isPlus) },
                instrument: Binding(get: { chords.instrument }, set: { instrument in
                    let pick = { viewModel.onInstrumentSelected(instrument: instrument) }
                    if instrument.isPlus && !chords.isPlus { onProNeeded("message_instrument_pro_needed", pick) } else { pick() }
                }),
                tunings: chords.tuningOptions.map { InstrumentPickerOption(value: $0, label: $0.label, isPro: $0.isPlus) },
                tuning: Binding(get: { chords.tuning ?? chords.tuningOptions.first }, set: { tuning in
                    guard let tuning else { return }
                    let pick = { viewModel.onTuningSelected(tuning: tuning) }
                    if tuning.isAvailable(isPlus: chords.isPlus) { pick() } else { onProNeeded("message_tuning_pro_needed", pick) }
                }),
                isPlus: chords.isPlus
            )
            Toggle(L.s("tab_use_flats"), isOn: Binding(get: { chords.useFlats }, set: { viewModel.onUseFlatsToggled(useFlats: $0, from: from) }))
            // the tab's menu has it itself
            if from == .chordSheet { PinChordsToggle(chords: chords, landscape: landscape, viewModel: viewModel) }
            Picker(L.s("chord_notation_title"), selection: Binding(get: { chords.chordNotation }, set: { viewModel.onChordNotationChange(notation: $0) })) {
                ForEach(ChordNotation.allCases, id: \.self) { Text($0.label).tag($0) }
            }
            .pickerStyle(.menu)
        } label: {
            Label(L.s("chord_settings_action"), systemImage: "guitars")
        }
    }
}

/// Pins the tab's chords on the screen, or unpins them, in the tab's menu and the chord sheet's
struct PinChordsToggle: View {
    let chords: TabChordsUiState
    /// Whether the tab is landscape, whose chords are pinned or not apart from portrait
    let landscape: Bool
    let viewModel: any TabViewModeling

    var body: some View {
        Toggle(isOn: Binding(
            get: { chords.isPinned(landscape: landscape) },
            set: { viewModel.onChordsPinnedToggled(pinChords: $0, landscape: landscape) }
        )) {
            Label(L.s("ios_pin_chords"), systemImage: "pin")
        }
    }
}

/// The tab's chords pinned in a strip, for playing without tapping each one (`PinnedChords.kt`). The user drags the
/// handle on its edge to make it more or fewer rows tall, or shut to unpin them.
struct PinnedChordsStrip: View {
    let chords: TabChordsUiState
    /// The height it shares with the tab. It takes at most half.
    let availableHeight: CGFloat
    let onChordClick: (String) -> Void
    /// The user made it this many rows tall
    let onRowsChange: (Int) -> Void
    /// The handle was dragged shut
    let onUnpin: () -> Void

    /// The height while the handle is dragged, kept until the saved one catches up
    @State private var draggedRows: Int?
    /// A chord's name and the space below it
    @ScaledMetric(relativeTo: .caption) private var nameHeight: CGFloat = 18

    private static let gap: CGFloat = 12
    private static let padding: CGFloat = 6

    private var rowHeight: CGFloat { PinnedChordButtons.diagramHeight(chords.instrument) + nameHeight }
    private var tallest: Int {
        TabPageLayout.tallestPinnedChords(
            availableHeight: availableHeight / 2 - 2 * Self.padding,
            rowHeight: rowHeight,
            gap: Self.gap,
            chordCount: chords.pinnedCount
        )
    }
    private var rows: Int { min(max(draggedRows ?? chords.pinnedRows ?? 1, 1), tallest) }

    var body: some View {
        let perRow = TabPageLayout.pinnedChordsPerRow(rows: rows, chordCount: chords.pinnedCount)
        ScrollView(.horizontal, showsIndicators: false) {
            VStack(alignment: .leading, spacing: Self.gap) {
                ForEach(Array(stride(from: 0, to: chords.pinnedCount, by: perRow)), id: \.self) { start in
                    HStack(spacing: Self.gap) {
                        PinnedChordButtons(chords: chords.pinnedOnly(start..<min(start + perRow, chords.pinnedCount)), onChordClick: onChordClick)
                    }
                }
            }
            .padding(.horizontal)
            .padding(.vertical, Self.padding)
        }
        .background(.bar)
        // dragged shut: letting go unpins it
        .opacity(draggedRows == 0 ? 0.4 : 1)
        .overlay(alignment: .bottom) {
            PinnedChordsHandle(axis: .vertical, count: rows, most: tallest, step: rowHeight + Self.gap, dragged: $draggedRows, onChange: onRowsChange, onUnpin: onUnpin)
                // centered on the edge
                .offset(y: PinnedChordsHandle.thickness / 2)
        }
        .onChange(of: chords.pinnedRows) { _, _ in draggedRows = nil }
    }
}

extension TabChordsUiState {
    /// How many chords are pinned
    fileprivate var pinnedCount: Int { instrument == .piano ? pinnedPianoChords.count : pinnedVariations.count }

    /// The same with only the pinned chords in `range`, for one row of them
    fileprivate func pinnedOnly(_ range: Range<Int>) -> TabChordsUiState {
        var row = self
        if instrument == .piano { row.pinnedPianoChords = Array(pinnedPianoChords[range]) } else { row.pinnedVariations = Array(pinnedVariations[range]) }
        return row
    }
}

/// The handle on the edge of the pinned chords, which makes them more or fewer chords wide (`.horizontal`, in
/// landscape) or rows tall (`.vertical`), or shut to unpin them
private struct PinnedChordsHandle: View {
    let axis: Axis
    /// How many columns or rows are shown
    let count: Int
    /// How many there can be at most
    let most: Int
    /// How far it's dragged for each column or row
    let step: CGFloat
    /// The number while dragging (0 if shut) and until the owner has the chosen one, or nil
    @Binding var dragged: Int?
    let onChange: (Int) -> Void
    let onUnpin: () -> Void

    /// How many there were when the drag started
    @State private var start: Int?
    /// Reset when the drag ends or is cancelled
    @GestureState private var isDragging = false
    @Environment(\.layoutDirection) private var layoutDirection

    /// How much room it takes across the edge
    static let thickness: CGFloat = 32

    var body: some View {
        let across: CGFloat = isDragging ? 8 : 5
        Capsule()
            .fill(isDragging ? Color.primary : Color.secondary)
            .frame(width: axis == .horizontal ? across : 44, height: axis == .horizontal ? 44 : across)
            .frame(width: axis == .horizontal ? Self.thickness : 72, height: axis == .horizontal ? 72 : Self.thickness)
            .contentShape(Rectangle())
            .hoverEffect()
            // in the window's coordinates, since the handle moves with the edge as it's dragged
            .gesture(
                DragGesture(minimumDistance: 1, coordinateSpace: .global)
                    .updating($isDragging) { _, dragging, _ in dragging = true }
                    .onChanged { drag in
                        let from = start ?? count
                        start = from
                        let snapped = snappedCount(drag, from: from)
                        if snapped != count { dragged = snapped }
                    }
                    .onEnded { drag in
                        let from = start ?? count
                        start = nil
                        choose(snappedCount(drag, from: from), instead: from)
                    }
            )
            .sensoryFeedback(.selection, trigger: dragged) { _, dragged in dragged != nil }
            .onChange(of: isDragging) { _, dragging in
                // a cancelled drag doesn't end, so put the size back
                if !dragging, start != nil {
                    start = nil
                    dragged = nil
                }
            }
            .accessibilityElement()
            .accessibilityIdentifier(axis == .horizontal ? "pinned-chords-width" : "pinned-chords-height")
            .accessibilityLabel(L.s(axis == .horizontal ? "pinned_chords_width_description" : "pinned_chords_height_description"))
            .accessibilityValue(L.plural(axis == .horizontal ? "pinned_chords_width_value" : "pinned_chords_height_value", count))
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment: choose(min(count + 1, most), instead: count)
                case .decrement: choose(max(count - 1, 1), instead: count)
                @unknown default: break
                }
            }
    }

    private func snappedCount(_ drag: DragGesture.Value, from start: Int) -> Int {
        switch axis {
        case .horizontal:
            // the rail is on the trailing side, so it grows towards the leading one
            let distance = drag.translation.width * (layoutDirection == .rightToLeft ? 1 : -1)
            return TabPageLayout.draggedChordRailColumns(startColumns: start, distance: distance, columnWidth: step, widest: most)
        case .vertical:
            return TabPageLayout.draggedPinnedChordRows(startRows: start, distance: drag.translation.height, rowHeight: step, tallest: most)
        }
    }

    private func choose(_ chosen: Int, instead current: Int) {
        if chosen == 0 {
            dragged = nil
            onUnpin()
        } else if chosen == current {
            dragged = nil
        } else {
            dragged = chosen
            onChange(chosen)
        }
    }
}

/// A button for each pinned chord, with its name and diagram, which opens the chord
private struct PinnedChordButtons: View {
    let chords: TabChordsUiState
    let onChordClick: (String) -> Void

    static func width(_ instrument: Instrument) -> CGFloat { instrument == .piano ? 96 : 56 }

    /// How tall a chord's diagram is, without its name
    static func diagramHeight(_ instrument: Instrument) -> CGFloat { width(instrument) / (instrument == .piano ? 2.4 : 0.8) }

    var body: some View {
        if chords.instrument == .piano {
            ForEach(chords.pinnedPianoChords, id: \.self) { voicing in
                button(voicing.chordId) { PianoKeyboardView(voicing: voicing, notation: chords.chordNotation) }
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

/// The pinned chords down the side of the screen in landscape or beside columns, where a strip would take height from the tab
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
    @State private var gridHeight: CGFloat = 0
    @Environment(\.layoutDirection) private var layoutDirection

    private static let gap: CGFloat = 12
    private static let padding: CGFloat = 12

    /// How wide it is with one chord across
    static func narrowestWidth(_ instrument: Instrument) -> CGFloat { PinnedChordButtons.width(instrument) + 2 * padding }

    private var chordWidth: CGFloat { PinnedChordButtons.width(chords.instrument) }

    private var widest: Int {
        TabPageLayout.widestChordRail(
            availableWidth: space.width / 2 - 2 * Self.padding,
            chordWidth: chordWidth,
            gap: Self.gap,
            chordCount: chords.pinnedCount
        )
    }

    private var columns: Int {
        if let chosen = draggedColumns ?? chords.pinnedColumns { return min(max(chosen, 1), widest) }
        return min(fittedColumns, widest)
    }

    /// The width until the user chooses one. The chords are all as high as each other, so the height of one column
    /// follows from a chord's.
    private var fittedColumns: Int {
        let chordHeight = PinnedChordButtons.diagramHeight(chords.instrument) + nameHeight
        let oneColumn = CGFloat(chords.pinnedCount) * (chordHeight + Self.gap) - Self.gap
        return TabPageLayout.chordRailColumns(
            space: space,
            oneColumnHeight: oneColumn,
            availableHeight: gridHeight - Self.padding - bottomClearance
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
            PinnedChordsHandle(axis: .horizontal, count: columns, most: widest, step: chordWidth + Self.gap, dragged: $draggedColumns, onChange: onColumnsChange, onUnpin: onUnpin)
                .offset(x: (layoutDirection == .rightToLeft ? 1 : -1) * PinnedChordsHandle.thickness / 2)
        }
        .onChange(of: chords.pinnedColumns) { _, _ in draggedColumns = nil }
    }
}
