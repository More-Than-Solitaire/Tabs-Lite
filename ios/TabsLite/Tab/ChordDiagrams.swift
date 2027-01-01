// The drawings of chords, which the Apple TV app uses too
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

    /// The fingers' numbers, on the accent color
    #if os(tvOS)
    // tvOS has no systemBackground
    fileprivate static let fingerColor = Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? .black : .white })
    #else
    fileprivate static let fingerColor = Color(uiColor: .systemBackground)
    #endif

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
                context.draw(Text("\(bar.finger.position)").font(.system(size: noteDiameter * 0.6, weight: .bold)).foregroundColor(Self.fingerColor), at: CGPoint(x: rect.midX, y: rect.midY))
            }
        }

        // notes
        for note in variation.noteChordMarkers where frets.contains(note.fret) && (1...stringCount).contains(note.string) {
            let center = CGPoint(x: x(note.string), y: y(fret: note.fret))
            context.fill(Path(ellipseIn: CGRect(x: center.x - noteDiameter / 2, y: center.y - noteDiameter / 2, width: noteDiameter, height: noteDiameter)), with: .color(.accentColor))
            if note.finger != .unknown {
                context.draw(Text("\(note.finger.position)").font(.system(size: noteDiameter * 0.6, weight: .bold)).foregroundColor(Self.fingerColor), at: center)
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
    /// How to write the notes' names
    var notation = ChordNotation.english
    /// Whether the pressed keys have their notes' names on them
    var showNoteNames = false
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
                    if pressed.contains(key) { drawName(of: key, in: &context, centerX: rect.midX, bottom: size.height, keyWidth: whiteWidth) }
                }
            }
            for octave in 0..<octaves {
                for semitone in Self.blackKeys {
                    let key = octave * 12 + semitone
                    let whiteIndex = Self.whiteKeys.lastIndex { $0 < semitone }!
                    let centerX = CGFloat(octave * 7 + whiteIndex + 1) * whiteWidth
                    let rect = CGRect(x: centerX - whiteWidth * 0.3, y: 0, width: whiteWidth * 0.6, height: size.height * 0.6)
                    context.fill(Path(roundedRect: rect, cornerRadius: 2), with: .color(pressed.contains(key) ? .accentColor : .black))
                    if pressed.contains(key) { drawName(of: key, in: &context, centerX: centerX, bottom: rect.maxY, keyWidth: rect.width) }
                }
            }
        }
        .aspectRatio(2.4, contentMode: .fit)
        .accessibilityElement()
        .accessibilityLabel(L.s("piano_chord_description", voicing.allKeys.compactMap { voicing.noteNames[$0].map(notation.display) }.joined(separator: ", ")))
    }

    /// Writes the note's name near the bottom of a pressed key, if names are shown
    private func drawName(of key: Int, in context: inout GraphicsContext, centerX: CGFloat, bottom: CGFloat, keyWidth: CGFloat) {
        guard showNoteNames, let name = voicing.noteNames[key].map(notation.display) else { return }
        // names longer than two characters (Sol#) are made smaller to fit on the key
        let size = keyWidth * 0.5 * min(1, 2 / CGFloat(max(name.count, 1)))
        let text = Text(verbatim: name).font(.system(size: size, weight: .bold)).foregroundColor(ChordDiagramView.fingerColor)
        context.draw(text, at: CGPoint(x: centerX, y: bottom - keyWidth * 0.25), anchor: .bottom)
    }
}

extension TabChordsUiState {
    /// What to say when there are no shapes for the chord in `details` (`missingChordNote`), or nil when its own are shown; piano
    /// chords always have theirs
    func missingNote(_ details: ChordDetailsUiState) -> String? {
        let chord = chordNotation.display(details.chord)
        let missing: String
        if let simpler = details.simplerChord {
            missing = L.s("chord_missing_simpler_shown", chord, chordNotation.display(simpler))
        } else if instrument != .piano && details.variations.isEmpty {
            missing = L.s("chord_missing", chord)
        } else {
            return nil
        }
        return details.missingReported ? missing + " " + L.s("chord_missing_reported") : missing
    }
}
