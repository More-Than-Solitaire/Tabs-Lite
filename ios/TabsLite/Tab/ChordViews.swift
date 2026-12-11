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
                context.draw(Text("\(bar.finger.position)").font(.system(size: noteDiameter * 0.6, weight: .bold)).foregroundColor(.white), at: CGPoint(x: rect.midX, y: rect.midY))
            }
        }

        // notes
        for note in variation.noteChordMarkers where frets.contains(note.fret) && (1...stringCount).contains(note.string) {
            let center = CGPoint(x: x(note.string), y: y(fret: note.fret))
            context.fill(Path(ellipseIn: CGRect(x: center.x - noteDiameter / 2, y: center.y - noteDiameter / 2, width: noteDiameter, height: noteDiameter)), with: .color(.accentColor))
            if note.finger != .unknown {
                context.draw(Text("\(note.finger.position)").font(.system(size: noteDiameter * 0.6, weight: .bold)).foregroundColor(.white), at: center)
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
    let viewModel: any TabViewModeling
    /// Close the sheet and open the Tabs Lite Pro screen, for a Pro instrument or tuning picked without Pro
    let onGetPro: () -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                content
            }
            .padding()
            .frame(maxHeight: .infinity, alignment: .top)
            .navigationTitle(chords.chordNotation.display(details.chord))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    ChordSettingsMenu(chords: chords, viewModel: viewModel, from: .chordSheet, onGetPro: onGetPro)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_done")) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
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
            Toggle(L.s("ios_pin_chords"), isOn: Binding(get: { chords.pinned }, set: { viewModel.onChordsPinnedToggled(pinChords: $0) }))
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
            HStack(spacing: 12) {
                if chords.instrument == .piano {
                    ForEach(chords.pinnedPianoChords, id: \.self) { voicing in
                        Button { onChordClick(voicing.chordId) } label: {
                            VStack(spacing: 2) {
                                Text(chords.chordNotation.display(voicing.chordId)).font(.caption.bold())
                                PianoKeyboardView(voicing: voicing).frame(width: 96)
                            }
                        }
                        .buttonStyle(.plain)
                        .hoverEffect()
                    }
                } else {
                    ForEach(chords.pinnedVariations) { variation in
                        Button { onChordClick(variation.chordId) } label: {
                            VStack(spacing: 2) {
                                Text(chords.chordNotation.display(variation.chordId)).font(.caption.bold())
                                ChordDiagramView(variation: variation, showStringLabels: false, labelSize: 10).frame(width: 56)
                            }
                        }
                        .buttonStyle(.plain)
                        .hoverEffect()
                    }
                }
            }
            .padding(.horizontal)
            .padding(.vertical, 6)
        }
        .background(.bar)
    }
}

/// The tab's chords pinned in a rail down the trailing edge, in landscape, where the tab has room beside it but not
/// to spare above it (`ChordRail` in `PinnedChords.kt`). On a tablet the rail is two chords wide when they don't
/// fit in one column (`TabPageLayout.chordRailColumns`).
struct PinnedChordsRail: View {
    let chords: TabChordsUiState
    /// The most chords across the rail can be
    var maxColumns = 1
    let onChordClick: (String) -> Void
    /// The rail's height, which the chords in one column are measured against
    @State private var height: CGFloat = 0

    /// The space above and below the chords
    private static let verticalPadding: CGFloat = 8
    /// The room left at the bottom for the autoscroll button (56 points, with its padding)
    private static let autoscrollButtonRoom: CGFloat = 88

    private var isPiano: Bool { chords.instrument == .piano }
    /// The width of each chord in the rail
    private var itemWidth: CGFloat { isPiano ? 96 : 56 }

    var body: some View {
        ScrollView(.vertical, showsIndicators: false) {
            ChordRailLayout(
                maxColumns: maxColumns,
                availableHeight: height - 2 * Self.verticalPadding - Self.autoscrollButtonRoom
            ) {
                if isPiano {
                    ForEach(chords.pinnedPianoChords, id: \.self) { voicing in
                        Button { onChordClick(voicing.chordId) } label: {
                            VStack(spacing: 2) {
                                Text(chords.chordNotation.display(voicing.chordId)).font(.caption.bold())
                                PianoKeyboardView(voicing: voicing).frame(width: itemWidth)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                } else {
                    ForEach(chords.pinnedVariations) { variation in
                        Button { onChordClick(variation.chordId) } label: {
                            VStack(spacing: 2) {
                                Text(chords.chordNotation.display(variation.chordId)).font(.caption.bold())
                                ChordDiagramView(variation: variation, showStringLabels: false, labelSize: 10).frame(width: itemWidth)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .padding(.vertical, Self.verticalPadding)
            .padding(.horizontal, 10)
        }
        .fixedSize(horizontal: true, vertical: false)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        .background(.bar)
    }
}

/// The pinned chord rail's chords: one column, or `maxColumns` across (in order, across then down) when one column
/// would be taller than `availableHeight`
struct ChordRailLayout: Layout {
    let maxColumns: Int
    let availableHeight: CGFloat
    var rowSpacing: CGFloat = 12
    var columnSpacing: CGFloat = 10

    private struct Arrangement {
        var columns: Int
        var itemWidth: CGFloat
        var sizes: [CGSize]
        var rowHeights: [CGFloat]
    }

    private func arrange(_ subviews: Subviews) -> Arrangement {
        let sizes = subviews.map { $0.sizeThatFits(.unspecified) }
        let oneColumnHeight = sizes.reduce(0) { $0 + $1.height } + rowSpacing * CGFloat(max(sizes.count - 1, 0))
        let columns = TabPageLayout.chordRailColumns(maxColumns: maxColumns, oneColumnHeight: Double(oneColumnHeight), availableHeight: Double(availableHeight))
        let rowHeights = stride(from: 0, to: sizes.count, by: columns).map { start in
            sizes[start..<min(start + columns, sizes.count)].map(\.height).max() ?? 0
        }
        return Arrangement(columns: columns, itemWidth: sizes.map(\.width).max() ?? 0, sizes: sizes, rowHeights: rowHeights)
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let arrangement = arrange(subviews)
        let columns = min(arrangement.columns, max(subviews.count, 1))
        let width = arrangement.itemWidth * CGFloat(columns) + columnSpacing * CGFloat(columns - 1)
        let height = arrangement.rowHeights.reduce(0, +) + rowSpacing * CGFloat(max(arrangement.rowHeights.count - 1, 0))
        return CGSize(width: width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let arrangement = arrange(subviews)
        var y = bounds.minY
        for (row, rowHeight) in arrangement.rowHeights.enumerated() {
            for column in 0..<arrangement.columns {
                let index = row * arrangement.columns + column
                guard index < subviews.count else { break }
                let x = bounds.minX + CGFloat(column) * (arrangement.itemWidth + columnSpacing)
                subviews[index].place(at: CGPoint(x: x, y: y), anchor: .topLeading, proposal: ProposedViewSize(arrangement.sizes[index]))
            }
            y += rowHeight + rowSpacing
        }
    }
}
