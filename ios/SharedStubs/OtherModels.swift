// Swift mirrors of the Kotlin tuner, account and tab-creation types, and the message keys that replace
// string resource IDs in UI state.
import Foundation

// MARK: - Tuner

/// `com.gbros.tabslite.data.tuner.TunerInstrument`
public enum TunerInstrument: String, CaseIterable, Hashable, Sendable {
    case guitar, guitar12, guitar7, baritoneGuitar, bass, bass5, ukulele, banjo, tenorBanjo, mandolin, violin, viola, cello

    public var nameKey: String {
        switch self {
        case .guitar: "tuner_instrument_guitar"
        case .guitar12: "tuner_instrument_guitar_12"
        case .guitar7: "tuner_instrument_guitar_7"
        case .baritoneGuitar: "tuner_instrument_baritone_guitar"
        case .bass: "tuner_instrument_bass"
        case .bass5: "tuner_instrument_bass_5"
        case .ukulele: "tuner_instrument_ukulele"
        case .banjo: "tuner_instrument_banjo"
        case .tenorBanjo: "tuner_instrument_tenor_banjo"
        case .mandolin: "tuner_instrument_mandolin"
        case .violin: "tuner_instrument_violin"
        case .viola: "tuner_instrument_viola"
        case .cello: "tuner_instrument_cello"
        }
    }

    public var isPlus: Bool { [.guitar7, .baritoneGuitar, .mandolin, .violin, .viola, .cello].contains(self) }

    /// The tuner's instrument groups, as the tuning picker lists them (`tuner_group_*`)
    public static let groups: [(key: String, instruments: [TunerInstrument])] = [
        ("tuner_group_guitars", [.guitar, .baritoneGuitar, .guitar12, .guitar7]),
        ("tuner_group_basses", [.bass, .bass5]),
        ("tuner_group_folk", [.ukulele, .banjo, .tenorBanjo, .mandolin]),
        ("tuner_group_orchestral", [.violin, .viola, .cello]),
    ]
}

/// `com.gbros.tabslite.data.tuner.Tuning`: strings are MIDI note numbers, lowest string first
public struct Tuning: Identifiable, Hashable, Sendable {
    public var id: String
    public var instrument: TunerInstrument
    public var strings: [Int]
    public var isPlus: Bool
    /// The Android string resource name of the tuning's name (Kotlin's `nameRes`), or nil for custom tunings
    public var nameKey: String?
    public var customName: String?
    public var isCustom: Bool { customName != nil }
    /// `Tuning.isAvailable`: whether it can be used, with or without Pro (custom tunings always need Pro)
    public func isAvailable(isPlus: Bool) -> Bool { isPlus || (!self.isPlus && !instrument.isPlus) }
    /// `Tuning.CUSTOM_STRING_NOTES`: the MIDI notes a string of a custom tuning can have (a test checks the two are the same)
    public static let customStringNotes = 21...88
    /// `Tuning.MAX_CUSTOM_NAME_LENGTH`: the longest name a custom tuning can have (a test checks the two are the same)
    public static let maxCustomNameLength = 40

    public init(id: String, instrument: TunerInstrument, strings: [Int], isPlus: Bool = false, nameKey: String? = nil, customName: String? = nil) {
        self.id = id
        self.instrument = instrument
        self.strings = strings
        self.isPlus = isPlus
        self.nameKey = nameKey
        self.customName = customName
    }
}

/// `com.gbros.tabslite.data.tuner.Note`: naming MIDI notes
public enum Note {
    /// The reference pitch of A4, in Hz, unless the tuner's setting changes it
    public static let defaultA4Hz = 440.0
    /// `Note.MIN_A4_HZ` to `MAX_A4_HZ`: the reference pitches the tuner's setting allows, in Hz (a test checks they're the same)
    public static let a4Range = 415.0...466.0
    static let sharps = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    static let flats = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]

    /// The note's name without its octave, e.g. `E`
    public static func name(midi: Int, useFlats: Bool = false) -> String {
        let pitchClass = ((midi % 12) + 12) % 12
        return (useFlats ? flats : sharps)[pitchClass]
    }

    /// The note's octave in scientific pitch notation (MIDI 60 is C4)
    public static func octave(midi: Int) -> Int { midi / 12 - 1 }
}

/// `com.gbros.tabslite.data.tuner.TunerMode`
public enum TunerMode: String, CaseIterable, Hashable, Sendable { case auto, manual, chromatic }

/// `com.gbros.tabslite.audio.TunerReading`: one pitch the tuner heard
public struct TunerReading: Hashable, Sendable {
    public var hz: Double
    public var targetMidi: Int
    public var cents: Double
    public var stringIndex: Int?
    public var inTune: Bool
    public init(hz: Double, targetMidi: Int, cents: Double, stringIndex: Int?, inTune: Bool) {
        self.hz = hz
        self.targetMidi = targetMidi
        self.cents = cents
        self.stringIndex = stringIndex
        self.inTune = inTune
    }

    /// `TunerReading.almostInTune`; `KotlinMirrorAgreementTests` checks the threshold against Kotlin's
    public static let almostInTuneCents = 5.0
    public var almostInTune: Bool { !inTune && abs(cents) <= Self.almostInTuneCents }
}

/// `TuningPresets`: only the tuning the states start with, since the app lists Kotlin's (`TuningPickerUiState.presets`)
public enum TuningPresets {
    public static let guitarStandard = Tuning(id: "guitar_standard", instrument: .guitar, strings: [40, 45, 50, 55, 59, 64], nameKey: "tuner_tuning_standard")
}

// MARK: - Account

/// `AccountRepository.LinkState`: linking a store purchase to the signed in account
public enum LinkState: Hashable, Sendable { case idle, linking, linked, failed, belongsToAnotherAccount }

// MARK: - Creating tabs

/// `com.gbros.tabslite.ui.create.CreateTabMode`
public enum CreateTabMode: String, Hashable, Sendable { case newTab, newVersion, suggestFix, editOwn }

/// `com.gbros.tabslite.ui.create.NewTabKind`: chords, or tablature for an instrument (Ukulele Chords isn't offered)
public enum NewTabKind: String, CaseIterable, Hashable, Sendable {
    case chords, guitarTabs, sevenStringGuitarTabs, bassTabs, ukuleleTabs, banjoTabs, tenorBanjoTabs, drumTabs

    /// `NewTabKind.type`: instruments without a type of their own are plain Tabs
    public var type: TabType {
        switch self {
        case .chords: .chords
        case .guitarTabs, .sevenStringGuitarTabs, .ukuleleTabs, .banjoTabs, .tenorBanjoTabs: .tabs
        case .bassTabs: .bass
        case .drumTabs: .drums
        }
    }

    /// `NewTabKind.instrumentId`
    public var instrumentId: String {
        switch self {
        case .chords, .guitarTabs: "guitar"
        case .sevenStringGuitarTabs: "7-string guitar"
        case .bassTabs: "bass"
        case .ukuleleTabs: "ukulele"
        case .banjoTabs: "banjo"
        case .tenorBanjoTabs: "tenor banjo"
        case .drumTabs: "drums"
        }
    }

    /// `NewTabKind.instrument`: nil for drums, which have no chords
    public var instrument: Instrument? {
        switch self {
        case .chords, .guitarTabs: .guitar
        case .sevenStringGuitarTabs: .sevenStringGuitar
        case .bassTabs: .bass
        case .ukuleleTabs: .ukulele
        case .banjoTabs: .banjo
        case .tenorBanjoTabs: .tenorBanjo
        case .drumTabs: nil
        }
    }

    /// `NewTabKind.tunings`
    public var tunings: [TabTuning] { TabTuning.forInstrument(instrumentId) }

    /// Whether it's tablature, for which the form also asks the instrument
    public var isTabs: Bool { self != .chords }

    /// `NewTabKind.of`
    public static func of(_ type: TabType?, instrumentId: String = "") -> NewTabKind {
        switch type {
        case .chords, .ukulele, nil: return .chords
        case .tabs, .bass, .drums:
            let id = instrumentId.isEmpty ? type?.instrument ?? "guitar" : instrumentId.lowercased()
            return allCases.first { $0.isTabs && $0.instrumentId == id } ?? .guitarTabs
        }
    }
}

/// `com.gbros.tabslite.ui.create.SubmitProblem`
public enum SubmitProblem: String, CaseIterable, Hashable, Sendable {
    case songNotLoaded, noContent, noDifficulty, noTuning, tuningDoesNotFitType, capoOutOfRange, noDescription, descriptionTooLong, summaryTooLong, nothingChanged, tabNotLoaded, noSong

    /// The Android string resource name describing the problem
    public var messageKey: String {
        switch self {
        case .songNotLoaded: "problem_song_not_loaded"
        case .noContent: "problem_no_content"
        case .noDifficulty: "problem_no_difficulty"
        case .noTuning: "problem_no_tuning"
        case .tuningDoesNotFitType: "problem_tuning_does_not_fit_type"
        case .capoOutOfRange: "problem_capo_out_of_range"
        case .noDescription: "problem_no_description"
        case .descriptionTooLong: "problem_description_too_long"
        case .summaryTooLong: "problem_summary_too_long"
        case .nothingChanged: "problem_nothing_changed"
        case .tabNotLoaded: "problem_tab_not_loaded"
        case .noSong: "problem_no_song"
        }
    }
}

/// `com.gbros.tabslite.data.tab.TabFileFormat`: the formats a tab can be exported as
public enum TabFileFormat: String, CaseIterable, Hashable, Sendable {
    case pdf, chordPro, ultimateGuitar, plainText
    public var fileExtension: String {
        switch self {
        case .pdf: "pdf"
        case .chordPro: "cho"
        case .ultimateGuitar, .plainText: "txt"
        }
    }
}

/// `com.gbros.tabslite.data.PlaylistExportFormat`: what a playlist can be exported as, a file for each tab except for
/// `songList`, one file with each song's title and artist
public enum PlaylistExportFormat: CaseIterable, Hashable, Sendable {
    case pdf, chordPro, ultimateGuitar, plainText, songList
}

// MARK: - Messages

/// The name of a message a ViewModel shows (Kotlin's `Message.key`): its Android string's, which is also its key in
/// `Localizable.xcstrings`
public struct MessageKey: RawRepresentable, Hashable, Sendable {
    public let rawValue: String
    public init(rawValue: String) { self.rawValue = rawValue }

    /// The tab is private, and opens once the user joins it with the invite they have
    public static let messageTabJoinToOpen = MessageKey(rawValue: "message_tab_join_to_open")
}

/// `data.tab.ReviewOutcome`: what moderators decided about a tab the user submitted or a fix they suggested
public enum ReviewOutcome: String, CaseIterable, Hashable, Sendable {
    case tabApproved, tabDeclined, fixApproved, fixDeclined

    public var isApproved: Bool { self == .tabApproved || self == .fixApproved }
}

/// `data.tab.DraftKind`: what an unfinished tab will be once it's finished
public enum DraftKind: String, CaseIterable, Hashable, Sendable {
    case newTab, newVersion, fix, ownTab
}

/// `data.tab.DraftSummary`: what a list of drafts shows about one
public struct DraftSummary: Hashable, Sendable, Identifiable {
    /// What the draft is saved under, which opens it
    public var editor: String
    public var kind: DraftKind
    /// The song (for a new tab) or the tab (otherwise) the editor was open for; nil for a new tab started without a song
    public var startedFrom: String?
    /// nil if no song is picked, or it's a new one that hasn't been added yet
    public var songId: String?
    /// Empty if no song is picked, or its name hadn't loaded
    public var songName: String
    public var artistName: String
    /// The first line of what's written, as plain text; may be empty
    public var firstLine: String
    /// When it was last saved; nil if that was before the app kept it
    public var editedAt: Date?
    public var id: String { editor }

    public init(editor: String, kind: DraftKind, startedFrom: String? = nil, songId: String? = nil, songName: String = "", artistName: String = "", firstLine: String = "", editedAt: Date? = nil) {
        self.editor = editor
        self.kind = kind
        self.startedFrom = startedFrom
        self.songId = songId
        self.songName = songName
        self.artistName = artistName
        self.firstLine = firstLine
        self.editedAt = editedAt
    }
}

/// `data.tab.ReviewResponse`: the moderators' latest answer about one of the user's tabs or fixes
public struct ReviewResponse: Hashable, Sendable, Identifiable {
    public var tabId: String
    public var outcome: ReviewOutcome
    /// Why it was declined; empty for an approval
    public var reason: String
    public var isRead: Bool
    public var songName: String
    public var artistName: String
    public var id: String { tabId }

    public init(tabId: String, outcome: ReviewOutcome, reason: String = "", isRead: Bool = false, songName: String, artistName: String) {
        self.tabId = tabId
        self.outcome = outcome
        self.reason = reason
        self.isRead = isRead
        self.songName = songName
        self.artistName = artistName
    }
}
