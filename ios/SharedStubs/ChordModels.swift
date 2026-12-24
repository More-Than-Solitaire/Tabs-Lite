// Swift mirrors of the Kotlin chord types in `com.gbros.tabslite.data.chord` and `com.gbros.tabslite.audio`.
import Foundation

/// `Finger`: which finger frets a note (`position` 1 is the index finger)
public enum Finger: Int, CaseIterable, Hashable, Sendable {
    case unknown = -1, index = 1, middle = 2, ring = 3, pinky = 4, thumb = 5
    public var position: Int { rawValue }
}

/// `ChordMarker`, a sealed interface in Kotlin. Strings are numbered from 1, the highest-pitched string.
public enum ChordMarker {
    public struct Note: Hashable, Sendable {
        public var fret: Int
        public var string: Int
        public var finger: Finger
        public init(fret: Int, string: Int, finger: Finger = .unknown) {
            self.fret = fret
            self.string = string
            self.finger = finger
        }
    }
    public struct Open: Hashable, Sendable {
        public var string: Int
        public init(string: Int) { self.string = string }
    }
    public struct Muted: Hashable, Sendable {
        public var string: Int
        public init(string: Int) { self.string = string }
    }
    public struct Bar: Hashable, Sendable {
        public var fret: Int
        public var startString: Int
        public var endString: Int
        public var finger: Finger
        public init(fret: Int, startString: Int, endString: Int, finger: Finger = .unknown) {
            self.fret = fret
            self.startString = startString
            self.endString = endString
            self.finger = finger
        }
    }
}

/// `Instrument`: what chord shapes are shown for
public enum Instrument: String, CaseIterable, Hashable, Sendable {
    case guitar, sevenStringGuitar, bass, ukulele, banjo, tenorBanjo, piano

    /// The Android string resource name of the instrument's title
    public var nameKey: String {
        switch self {
        case .guitar: "instrument_title_guitar"
        case .sevenStringGuitar: "instrument_title_guitar_7"
        case .bass: "instrument_title_bass"
        case .ukulele: "instrument_title_ukulele"
        case .banjo: "instrument_title_banjo"
        case .tenorBanjo: "instrument_title_tenor_banjo"
        case .piano: "instrument_title_piano"
        }
    }

    public var isPlus: Bool { self == .sevenStringGuitar || self == .tenorBanjo }
}

/// `ChordVariation`: one fretted shape of a chord
public struct ChordVariation: Identifiable, Hashable, Sendable {
    public var varId: String
    public var chordId: String
    public var noteChordMarkers: [ChordMarker.Note]
    public var openChordMarkers: [ChordMarker.Open]
    public var mutedChordMarkers: [ChordMarker.Muted]
    public var barChordMarkers: [ChordMarker.Bar]
    public var instrument: Instrument
    public var tuning: String
    public var id: String { varId }

    public init(varId: String, chordId: String, noteChordMarkers: [ChordMarker.Note], openChordMarkers: [ChordMarker.Open], mutedChordMarkers: [ChordMarker.Muted], barChordMarkers: [ChordMarker.Bar], instrument: Instrument = .guitar, tuning: String = "E A D G B E") {
        self.varId = varId
        self.chordId = chordId
        self.noteChordMarkers = noteChordMarkers
        self.openChordMarkers = openChordMarkers
        self.mutedChordMarkers = mutedChordMarkers
        self.barChordMarkers = barChordMarkers
        self.instrument = instrument
        self.tuning = tuning
    }

    /// `ChordVariation.fretRange()`: the frets a diagram shows, at least three
    public func fretRange() -> ClosedRange<Int> {
        let frets = noteChordMarkers.map(\.fret) + barChordMarkers.map(\.fret)
        guard let lowest = frets.min(), let highest = frets.max() else { return 1...3 }
        let start = max(min(lowest, max(highest - 2, 1)), 1)
        return start...max(highest, 3)
    }
}

/// `ChordTuning`: a tuning chord shapes are available in
public struct ChordTuning: Hashable, Sendable {
    public var instrument: Instrument
    /// The open strings, lowest-numbered course on the left (`E A D G B E`)
    public var notes: String
    public var isPlus: Bool
    /// The Android string resource name of the tuning's name, if it has one
    public var nameKey: String?

    public init(instrument: Instrument, notes: String, isPlus: Bool, nameKey: String? = nil) {
        self.instrument = instrument
        self.notes = notes
        self.isPlus = isPlus
        self.nameKey = nameKey
    }

    /// String 1 (the highest course) first
    public var stringNames: [String] { notes.split(separator: " ").map(String.init).reversed() }

    /// `ChordTuning.stringLabels`: the highest string in lowercase when its name is also another string's. The
    /// 5-string banjo's short 5th string is its highest; on the others it's string 1.
    public var stringLabels: [String] {
        var names = stringNames
        guard !names.isEmpty else { return names }
        let highest = instrument == .banjo ? names.count - 1 : 0
        if names.indices.contains(where: { $0 != highest && names[$0] == names[highest] }) {
            names[highest] = names[highest].lowercased()
        }
        return names
    }

    public func isAvailable(isPlus: Bool) -> Bool { isPlus || (!self.isPlus && !instrument.isPlus) }

    public static func standard(_ instrument: Instrument) -> ChordTuning? { all(instrument).first }

    /// A sample of `ChordTuning.forInstrument`, standard first, for the fakes. The app offers Kotlin's list
    /// (`TabChordsUiState.tuningOptions`), which has more.
    public static func all(_ instrument: Instrument) -> [ChordTuning] {
        switch instrument {
        case .guitar:
            [
                ChordTuning(instrument: .guitar, notes: "E A D G B E", isPlus: false, nameKey: "tuner_tuning_standard"),
                ChordTuning(instrument: .guitar, notes: "D A D G B E", isPlus: true, nameKey: "tuner_tuning_drop_d"),
                ChordTuning(instrument: .guitar, notes: "Eb Ab Db Gb Bb Eb", isPlus: true, nameKey: "tuner_tuning_half_step_down"),
                ChordTuning(instrument: .guitar, notes: "D A D G A D", isPlus: true, nameKey: "tuner_tuning_dadgad"),
                ChordTuning(instrument: .guitar, notes: "D A D F# A D", isPlus: true, nameKey: "tuner_tuning_open_d"),
                ChordTuning(instrument: .guitar, notes: "D G D G B D", isPlus: true, nameKey: "tuner_tuning_open_g"),
                ChordTuning(instrument: .guitar, notes: "D A D G B D", isPlus: true, nameKey: "tuning_double_drop_d"),
                ChordTuning(instrument: .guitar, notes: "C G C G C E", isPlus: true, nameKey: "tuning_open_c"),
            ]
        case .sevenStringGuitar: [ChordTuning(instrument: .sevenStringGuitar, notes: "B E A D G B E", isPlus: false, nameKey: "tuner_tuning_standard")]
        case .bass:
            [
                ChordTuning(instrument: .bass, notes: "E A D G", isPlus: false, nameKey: "tuner_tuning_standard"),
                ChordTuning(instrument: .bass, notes: "D A D G", isPlus: true, nameKey: "tuner_tuning_drop_d"),
                ChordTuning(instrument: .bass, notes: "Eb Ab Db Gb", isPlus: true, nameKey: "tuner_tuning_half_step_down"),
                ChordTuning(instrument: .bass, notes: "C G C F", isPlus: true, nameKey: "tuner_tuning_drop_c"),
            ]
        case .ukulele: [ChordTuning(instrument: .ukulele, notes: "G C E A", isPlus: false, nameKey: "tuner_tuning_standard")]
        case .banjo:
            [
                ChordTuning(instrument: .banjo, notes: "G D G B D", isPlus: false, nameKey: "tuner_tuning_open_g"),
                ChordTuning(instrument: .banjo, notes: "G C G C D", isPlus: true, nameKey: "tuner_tuning_double_c"),
            ]
        case .tenorBanjo: [ChordTuning(instrument: .tenorBanjo, notes: "C G D A", isPlus: false, nameKey: "tuner_tuning_standard")]
        case .piano: []
        }
    }
}

/// `PianoChordVoicing`: keys are semitones from the C at the keyboard's left edge
public struct PianoChordVoicing: Hashable, Sendable {
    public var chordId: String
    public var keys: [Int]
    public var bassKey: Int?
    public var inversion: Int
    public var allKeys: [Int] { (bassKey.map { [$0] } ?? []) + keys }
    public init(chordId: String, keys: [Int], bassKey: Int? = nil, inversion: Int = 0) {
        self.chordId = chordId
        self.keys = keys
        self.bassKey = bassKey
        self.inversion = inversion
    }
}

/// `ChordQuality`: the kinds of chord simplifying knows
public enum ChordQuality: String, CaseIterable, Hashable, Sendable {
    case major, minor, dom7, min7, maj7, sus4, sus2, dim, aug, power, six, minorSix, add9, sevenSus4, minMaj7, dim7, halfDim

    public var suffix: String {
        switch self {
        case .major: ""
        case .minor: "m"
        case .dom7: "7"
        case .min7: "m7"
        case .maj7: "maj7"
        case .sus4: "sus4"
        case .sus2: "sus2"
        case .dim: "dim"
        case .aug: "aug"
        case .power: "5"
        case .six: "6"
        case .minorSix: "m6"
        case .add9: "add9"
        case .sevenSus4: "7sus4"
        case .minMaj7: "m(maj7)"
        case .dim7: "dim7"
        case .halfDim: "m7b5"
        }
    }

    /// How often this kind of chord shows up in songs
    public var commonness: ChordCommonness {
        switch self {
        case .major, .minor, .dom7: .veryCommon
        case .min7, .maj7, .sus4, .sus2, .power, .add9: .common
        case .dim, .six, .sevenSus4, .dim7, .halfDim: .uncommon
        case .aug, .minorSix, .minMaj7: .rare
        }
    }
}

/// `ChordCommonness`: how often a kind of chord shows up in songs, roughly
public enum ChordCommonness: String, CaseIterable, Hashable, Sendable {
    case veryCommon, common, uncommon, rare
}

/// `ChordCustomization`: a Pro user's changes to what a simplify level keeps
public struct ChordCustomization: Hashable, Sendable {
    public var added: Set<ChordQuality>
    public var removed: Set<ChordQuality>
    public var keepBass: Bool?
    /// Whether to keep repeated chords, or nil to do what the level does (only every chord as written keeps them)
    public var keepRepeats: Bool?
    public init(added: Set<ChordQuality> = [], removed: Set<ChordQuality> = [], keepBass: Bool? = nil, keepRepeats: Bool? = nil) {
        self.added = added
        self.removed = removed
        self.keepBass = keepBass
        self.keepRepeats = keepRepeats
    }

    /// The qualities a simplify level keeps before customizing (`ChordProfile.forLevel(level).kept`)
    public static func keptQualities(level: Int) -> Set<ChordQuality> {
        let majorsAndMinors: Set<ChordQuality> = [.major, .minor]
        let sevenths = majorsAndMinors.union([.dom7, .min7, .sus4, .sevenSus4])
        switch level {
        case 0: return [.major]
        case 1: return majorsAndMinors
        case 2, 3: return sevenths
        default: return Set(ChordQuality.allCases)
        }
    }

    /// Whether this customization keeps repeated chords at `level`
    public func keepsRepeats(level: Int) -> Bool { keepRepeats ?? (level >= SimplifyChordsUiState.originalLevel) }

    /// Whether this customization keeps `quality` at `level`
    public func keeps(_ quality: ChordQuality, level: Int) -> Bool {
        quality == .major || added.contains(quality) || (Self.keptQualities(level: level).contains(quality) && !removed.contains(quality))
    }
}

/// `com.gbros.tabslite.audio.ChordFollowStatus`
public enum ChordFollowStatus: String, CaseIterable, Hashable, Sendable { case listening, following, lost }

/// `ChordEvent`: one chord in a tab, in playing order
public struct ChordEvent: Hashable, Sendable {
    public var index: Int
    public var blockIndex: Int
    public var charOffset: Int
    public var name: String
    public init(index: Int, blockIndex: Int, charOffset: Int, name: String) {
        self.index = index
        self.blockIndex = blockIndex
        self.charOffset = charOffset
        self.name = name
    }
}

/// `ChordSequence`: the chords of a tab in playing order, for following along
public struct ChordSequence: Hashable, Sendable {
    public var events: [ChordEvent]
    public var sectionStarts: [Int]
    public init(events: [ChordEvent], sectionStarts: [Int]) {
        self.events = events
        self.sectionStarts = sectionStarts
    }
    public static let empty = ChordSequence(events: [], sectionStarts: [])
}
