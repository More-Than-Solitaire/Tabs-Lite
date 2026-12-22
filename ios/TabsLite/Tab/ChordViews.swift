import SharedStubs
import SwiftUI

/// A fretboard diagram of a `ChordVariation` (`ChordDiagram.kt`): open and muted markers above the strings,
/// notes with their fingers, barres, the number of every fret it shows left of the grid (so a shape up the
/// neck says where it is), and the tuning's notes below
struct ChordDiagramView: View {
    let variation: ChordVariation
    var stringLabels: [String]? = nil
    var showStringLabels = true
    /// The labels' text size before Dynamic Type (Android's `labelTextSize`: 16 in the chord sheet, 10 in the
    /// pinned strip). It's capped by the diagram's height, so large text still leaves room for the grid.
    var labelSize: CGFloat = 16
    @ScaledMetric(relativeTo: .footnote) private var textScale: CGFloat = 1

    var body: some View {
        Canvas { context, size in
            draw(in: &context, size: size)
        }
        .aspectRatio(0.8, contentMode: .fit)
        .accessibilityElement()
        .accessibilityLabel(accessibilityDescription)
    }

    private var labels: [String] {
        stringLabels ?? ChordTuning(instrument: variation.instrument, notes: variation.tuning, isPlus: false).stringLabels
    }

    private var stringCount: Int {
        let markers = variation.noteChordMarkers.map(\.string) + variation.openChordMarkers.map(\.string) + variation.mutedChordMarkers.map(\.string) + variation.barChordMarkers.map { max($0.startString, $0.endString) }
        return max(labels.count, markers.max() ?? 0, 4)
    }

    private func draw(in context: inout GraphicsContext, size: CGSize) {
        let frets = variation.fretRange()
        let fretCount = frets.count
        let fontSize = min(labelSize * textScale, size.height * 0.12)
        let labelFont = Font.system(size: fontSize, weight: .medium).monospacedDigit()
        // every fret's number, as `ChordDiagram.kt` shows them: the band beside the grid fits the widest, and
        // there's one on each side so the grid stays centred
        let fretLabels = frets.map { context.resolve(Text(verbatim: "\($0)").font(labelFont).foregroundColor(.secondary)) }
        let sideBand = (fretLabels.map { $0.measure(in: size).width }.max() ?? 0) + fontSize * 0.5
        let labelBand = fontSize * 1.5
        let gridTop = labelBand + 4
        let gridBottom = size.height - (showStringLabels ? labelBand + 4 : labelBand / 4)
        let fretSpacing = (gridBottom - gridTop) / CGFloat(fretCount)
        let gaps = CGFloat(stringCount - 1)
        // notes hang half a note past the outer strings, so the grid needs room for one note more than its gaps
        let availableWidth = max(size.width - 2 * sideBand, 0)
        let stringSpacing = min(availableWidth / (gaps + 0.9), fretSpacing * 0.9)
        let gridWidth = gaps * stringSpacing
        let gridLeft = (size.width - gridWidth) / 2
        let noteDiameter = min(stringSpacing * 0.85, fretSpacing * 0.7)
        let fretLabelX = gridLeft - noteDiameter / 2 - sideBand / 2
        let color = GraphicsContext.Shading.color(.primary)

        func x(_ string: Int) -> CGFloat { gridLeft + CGFloat(stringCount - string) * stringSpacing }
        func y(fret: Int) -> CGFloat { gridTop + (CGFloat(fret - frets.lowerBound) + 0.5) * fretSpacing }

        // strings and frets
        var grid = Path()
        for s in 1...stringCount {
            grid.move(to: CGPoint(x: x(s), y: gridTop))
            grid.addLine(to: CGPoint(x: x(s), y: gridBottom))
        }
        for f in 0...fretCount {
            let fy = gridTop + CGFloat(f) * fretSpacing
            grid.move(to: CGPoint(x: gridLeft, y: fy))
            grid.addLine(to: CGPoint(x: gridLeft + gridWidth, y: fy))
        }
        context.stroke(grid, with: color, lineWidth: 1)
        if frets.lowerBound == 1 {
            // the nut
            context.fill(Path(CGRect(x: gridLeft - 0.5, y: gridTop - 3, width: gridWidth + 1, height: 4)), with: color)
        }
        for (row, label) in fretLabels.enumerated() {
            context.draw(label, at: CGPoint(x: fretLabelX, y: y(fret: frets.lowerBound + row)))
        }

        // open and muted strings
        for open in variation.openChordMarkers where (1...stringCount).contains(open.string) {
            let r = min(noteDiameter * 0.3, labelBand * 0.38)
            context.stroke(Path(ellipseIn: CGRect(x: x(open.string) - r, y: labelBand / 2 - r, width: r * 2, height: r * 2)), with: color, lineWidth: 1.2)
        }
        for muted in variation.mutedChordMarkers where (1...stringCount).contains(muted.string) {
            context.draw(Text("×").font(labelFont), at: CGPoint(x: x(muted.string), y: labelBand / 2))
        }

        // barres
        for bar in variation.barChordMarkers where frets.contains(bar.fret) {
            let left = min(x(bar.startString), x(bar.endString)) - noteDiameter / 2
            let right = max(x(bar.startString), x(bar.endString)) + noteDiameter / 2
            let rect = CGRect(x: left, y: y(fret: bar.fret) - noteDiameter / 2, width: right - left, height: noteDiameter)
            context.fill(Path(roundedRect: rect, cornerRadius: noteDiameter / 2), with: .color(.accentColor))
            if bar.finger != .unknown {
                context.draw(Text("\(bar.finger.position)").font(.system(size: noteDiameter * 0.6, weight: .bold)).foregroundColor(Color(uiColor: .systemBackground)), at: CGPoint(x: rect.midX, y: rect.midY))
            }
        }

        // notes
        for note in variation.noteChordMarkers where frets.contains(note.fret) && (1...stringCount).contains(note.string) {
            let center = CGPoint(x: x(note.string), y: y(fret: note.fret))
            context.fill(Path(ellipseIn: CGRect(x: center.x - noteDiameter / 2, y: center.y - noteDiameter / 2, width: noteDiameter, height: noteDiameter)), with: .color(.accentColor))
            if note.finger != .unknown {
                context.draw(Text("\(note.finger.position)").font(.system(size: noteDiameter * 0.6, weight: .bold)).foregroundColor(Color(uiColor: .systemBackground)), at: center)
            }
        }

        // string labels
        if showStringLabels {
            for (i, label) in labels.enumerated() where i < stringCount {
                context.draw(Text(label).font(labelFont).foregroundColor(.secondary), at: CGPoint(x: x(i + 1), y: size.height - labelBand / 2))
            }
        }
    }

    /// "Strings low to high: muted, 3, 2, open, 1, open"
    private var accessibilityDescription: String {
        let frets = (1...stringCount).reversed().map { string -> String in
            if variation.mutedChordMarkers.contains(where: { $0.string == string }) { return "×" }
            if let note = variation.noteChordMarkers.first(where: { $0.string == string }) { return "\(note.fret)" }
            if let bar = variation.barChordMarkers.first(where: { (min($0.startString, $0.endString)...max($0.startString, $0.endString)).contains(string) }) { return "\(bar.fret)" }
            return "0"
        }
        return variation.chordId + ", " + frets.joined(separator: " ")
    }
}

/// Two octaves of piano keys with a voicing's keys pressed (`PianoKeyboard.kt`)
struct PianoKeyboardView: View {
    let voicing: PianoChordVoicing
    private static let whiteKeys = [0, 2, 4, 5, 7, 9, 11]
    private static let blackKeys = [1, 3, 6, 8, 10]

    var body: some View {
        Canvas { context, size in
            let octaves = max(2, ((voicing.allKeys.max() ?? 0) / 12) + 1)
            let whiteCount = octaves * 7
            let whiteWidth = size.width / CGFloat(whiteCount)
            let pressed = Set(voicing.allKeys)
            for octave in 0..<octaves {
                for (i, semitone) in Self.whiteKeys.enumerated() {
                    let key = octave * 12 + semitone
                    let rect = CGRect(x: CGFloat(octave * 7 + i) * whiteWidth, y: 0, width: whiteWidth, height: size.height).insetBy(dx: 0.5, dy: 0)
                    context.fill(Path(roundedRect: rect, cornerRadius: 3), with: .color(pressed.contains(key) ? .accentColor : .white))
                    context.stroke(Path(roundedRect: rect, cornerRadius: 3), with: .color(.gray), lineWidth: 1)
                }
            }
            for octave in 0..<octaves {
                for semitone in Self.blackKeys {
                    let key = octave * 12 + semitone
                    let whiteIndex = Self.whiteKeys.lastIndex { $0 < semitone }!
                    let centerX = CGFloat(octave * 7 + whiteIndex + 1) * whiteWidth
                    let rect = CGRect(x: centerX - whiteWidth * 0.3, y: 0, width: whiteWidth * 0.6, height: size.height * 0.6)
                    context.fill(Path(roundedRect: rect, cornerRadius: 2), with: .color(pressed.contains(key) ? .accentColor : .black))
                }
            }
        }
        .aspectRatio(2.4, contentMode: .fit)
        .accessibilityElement()
        .accessibilityLabel(voicing.inversion == 0 ? L.s("piano_root_position") : L.s("piano_inversion", voicing.inversion))
    }
}

/// The chord sheet (`ChordModalBottomSheet.kt`): every shape of the tapped chord, a page each, with the
/// instrument and tuning to show them for
struct ChordSheet: View {
    let details: ChordDetailsUiState
    let chords: TabChordsUiState
    /// Whether the tab behind the sheet is landscape, whose chords are pinned or not apart from portrait
    let landscape: Bool
    let viewModel: any TabViewModeling
    /// Close the sheet and open the Tabs Lite Pro screen, for a Pro instrument or tuning picked without Pro
    let onGetPro: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var showsMissingNote = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                content
            }
            .padding()
            .frame(maxHeight: .infinity, alignment: .top)
            .navigationTitle(shownChord)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    ChordSettingsMenu(chords: chords, landscape: landscape, viewModel: viewModel, from: .chordSheet, onGetPro: onGetPro)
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
        .presentationDetents([.medium, .large])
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
/// Tabs Lite Pro instruments and tunings are marked Pro, and picking one without Pro calls `onGetPro` instead;
/// an edition without Pro leaves them out (`instrumentOptions`, `tuningOptions`).
struct ChordSettingsMenu: View {
    let chords: TabChordsUiState
    /// Whether the tab is landscape, whose chords are pinned or not apart from portrait
    let landscape: Bool
    let viewModel: any TabViewModeling
    let from: UseFlatsToggleLocation
    let onGetPro: () -> Void

    var body: some View {
        Menu {
            Picker(L.s("chord_instrument_menu_description"), selection: Binding(get: { chords.instrument }, set: { instrument in
                if instrument.isPlus && !chords.isPlus { onGetPro() } else { viewModel.onInstrumentSelected(instrument: instrument) }
            })) {
                ForEach(chords.instrumentOptions, id: \.self) { instrument in
                    option(instrument.label, isPro: instrument.isPlus).tag(instrument)
                }
            }
            .pickerStyle(.menu)
            let tunings = chords.tuningOptions
            if tunings.count > 1 {
                Picker(L.s("chord_tuning_menu_description"), selection: Binding(get: { chords.tuning ?? tunings[0] }, set: { tuning in
                    if tuning.isAvailable(isPlus: chords.isPlus) { viewModel.onTuningSelected(tuning: tuning) } else { onGetPro() }
                })) {
                    ForEach(tunings, id: \.self) { tuning in
                        option(tuning.label, isPro: tuning.isPlus).tag(tuning)
                    }
                }
                .pickerStyle(.menu)
            }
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

    /// A menu option, marked like `ProBadge` (the word Pro with a star or a lock) when it needs Pro. Menu items
    /// only show text and an image, so the badge is the word and the symbol.
    @ViewBuilder private func option(_ title: String, isPro: Bool) -> some View {
        if isPro {
            Label(title + " · " + L.s("plus_badge"), systemImage: chords.isPlus ? "star.fill" : "lock.fill")
                .accessibilityLabel(title + ", " + L.s(chords.isPlus ? "plus_badge_unlocked_description" : "plus_setting_locked"))
        } else {
            Text(title)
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
