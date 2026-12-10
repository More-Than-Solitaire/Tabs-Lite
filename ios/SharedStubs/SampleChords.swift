// Guitar chord shapes for the sample songs, in the `ChordVariation` shape the backend's chord data has.
// Strings are numbered from 1, the high E.
import Foundation

public enum SampleChords {
    /// A shape written low string first, as guitarists write them: "x32010". Fingers are written the same way
    /// ("x32x1x"), 0 or x for none.
    static func shape(_ chord: String, _ frets: String, fingers: String = "", bar: (fret: Int, from: Int, to: Int)? = nil, id: String? = nil, instrument: Instrument = .guitar, tuning: String = "E A D G B E") -> ChordVariation {
        let chars = Array(frets)
        let fingerChars = Array(fingers)
        let count = chars.count
        var notes: [ChordMarker.Note] = []
        var open: [ChordMarker.Open] = []
        var muted: [ChordMarker.Muted] = []
        for (i, c) in chars.enumerated() {
            let string = count - i
            if c == "x" {
                muted.append(.init(string: string))
            } else if let fret = Int(String(c)) {
                if fret == 0 {
                    open.append(.init(string: string))
                } else if bar == nil || fret != bar!.fret {
                    let finger = i < fingerChars.count ? Finger(rawValue: Int(String(fingerChars[i])) ?? -1) ?? .unknown : .unknown
                    notes.append(.init(fret: fret, string: string, finger: finger))
                }
            }
        }
        let bars = bar.map { [ChordMarker.Bar(fret: $0.fret, startString: $0.from, endString: $0.to, finger: .index)] } ?? []
        return ChordVariation(varId: id ?? chord + "-" + frets, chordId: chord, noteChordMarkers: notes, openChordMarkers: open, mutedChordMarkers: muted, barChordMarkers: bars, instrument: instrument, tuning: tuning)
    }

    public static let guitar: [String: [ChordVariation]] = [
        "C": [shape("C", "x32010", fingers: "x32x1x"), shape("C", "x35553", fingers: "x1234x", bar: (3, 5, 1))],
        "D": [shape("D", "xx0232", fingers: "xxx132"), shape("D", "x57775", fingers: "x1234x", bar: (5, 5, 1))],
        "D7": [shape("D7", "xx0212", fingers: "xxx213")],
        "E": [shape("E", "022100", fingers: "x231xx")],
        "Em": [shape("Em", "022000", fingers: "x23xxx"), shape("Em", "x22000", fingers: "x12xxx")],
        "F": [shape("F", "133211", fingers: "134211", bar: (1, 6, 1))],
        "G": [shape("G", "320003", fingers: "21xxx3"), shape("G", "355433", fingers: "134211", bar: (3, 6, 1)), shape("G", "320033", fingers: "21xx34")],
        "G7": [shape("G7", "320001", fingers: "32xxx1")],
        "A": [shape("A", "x02220", fingers: "xx123x")],
        "Am": [shape("Am", "x02210", fingers: "xx231x"), shape("Am", "577555", fingers: "134111", bar: (5, 6, 1))],
        "Bm": [shape("Bm", "x24432", fingers: "x13421", bar: (2, 5, 1))],
        "B7": [shape("B7", "x21202", fingers: "x213x4")],
    ]

    public static let ukulele: [String: [ChordVariation]] = [
        "C": [shape("C", "0003", fingers: "xxx3", instrument: .ukulele, tuning: "G C E A")],
        "F": [shape("F", "2010", fingers: "2x1x", instrument: .ukulele, tuning: "G C E A")],
        "G": [shape("G", "0232", fingers: "x132", instrument: .ukulele, tuning: "G C E A")],
        "Am": [shape("Am", "2000", fingers: "2xxx", instrument: .ukulele, tuning: "G C E A")],
    ]

    public static func variations(chord: String, instrument: Instrument) -> [ChordVariation] {
        switch instrument {
        case .guitar: guitar[chord] ?? []
        case .ukulele: ukulele[chord] ?? []
        default: []
        }
    }

    /// Root position and inversions of a major or minor triad (a stand-in for Kotlin's `PianoChord`)
    public static func pianoVoicings(chord: String) -> [PianoChordVoicing] {
        guard let parsed = ChordTransposer.rootAndMinor(chord) else { return [] }
        let root = parsed.root
        let triad = [root, root + (parsed.minor ? 3 : 4), root + 7]
        return (0..<3).map { inversion in
            var keys = triad
            for i in 0..<inversion { keys[i] += 12 }
            return PianoChordVoicing(chordId: chord, keys: keys.sorted(), inversion: inversion)
        }
    }
}
