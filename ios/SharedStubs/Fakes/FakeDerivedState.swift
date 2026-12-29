// The fakes' copies of what the Kotlin UI states work out from their other fields (the fields marked "Kotlin's"
// in UiStates.swift). The app takes those values from the Kotlin state; the fakes have no Kotlin state, so each
// fake calls `fillDerivedValues()` on the state it hands out. Nothing here runs in the app on the Kotlin code.
import Foundation

extension TabUiState {
    /// `customization` is the user's changes to what simplifying keeps
    mutating func fillDerivedValues(customization: ChordCustomization) {
        autoscroll.delayMs = FakeAutoscrollSpeed.delayMs(sliderPosition: autoscroll.sliderPosition)
        autoscroll.shownDelayMs = autoscroll.delayMs
        showsChords = hasChords && viewMode != .lyricsOnly

        let proAvailable = chords.proAvailable
        chords.instrumentOptions = Instrument.allCases.filter { proAvailable || !$0.isPlus }
        chords.tuningOptions = ChordTuning.all(chords.instrument).filter { proAvailable || !$0.isPlus }

        let simplify = chords.simplify
        let customizing = simplify.customize && simplify.isPlus
        let simplifies = simplify.level < SimplifyChordsUiState.originalLevel
        chords.simplify.isCustom = customizing
            && (!customization.added.isEmpty || !customization.removed.isEmpty || customization.keepBass != nil || (customization.keepRepeats ?? !simplifies) == simplifies)
        chords.simplify.active = simplifies || (customizing && (!customization.removed.isEmpty || customization.keepRepeats == false))
        // without Pro the options show what the level keeps
        let shown = simplify.isPlus ? customization : ChordCustomization()
        chords.simplify.kept = FakeSimplifyLevels.kept(simplify.level).union(shown.added).subtracting(shown.removed).union([.major])
        chords.simplify.keepsBass = shown.keepBass ?? (simplify.level >= 3)
        chords.simplify.keepsRepeats = shown.keepRepeats ?? !simplifies
        chords.simplify.showCustomize = simplify.proAvailable

        if let keys, hasChords, !keys.easier.isEmpty, chords.tuning == ChordTuning.standard(.guitar) {
            let isListed = (keys.easier + [keys.written]).contains { $0.isSameKey(as: keys.current) }
            keyChoices = [keys.written] + (isListed ? [] : [keys.current]) + keys.easier
        }

        wantsMicrophone = calibration != nil || (autoscroll.mode == .followChords && !autoscroll.paused)
        showRating = tab?.isPrivate != true
        sharesPrivateTab = tab?.isPrivate == true
    }
}

/// `ChordCustomization`: a Pro user's changes to what a simplify level keeps
public struct ChordCustomization: Hashable, Sendable {
    public var added: Set<ChordQuality> = []
    public var removed: Set<ChordQuality> = []
    /// Whether to keep slash chords' bass notes, or nil to do what the level does
    public var keepBass: Bool?
    /// Whether to keep repeated chords, or nil to do what the level does (only every chord as written keeps them)
    public var keepRepeats: Bool?
    public init() {}
}

/// `ChordProfile.forLevel`: the kinds of chord each simplify level keeps
enum FakeSimplifyLevels {
    static func kept(_ level: Int) -> Set<ChordQuality> {
        switch level {
        case 0: [.major]
        case 1: [.major, .minor]
        case 2, 3: [.major, .minor, .dom7, .min7, .sus4, .sevenSus4]
        default: Set(ChordQuality.allCases)
        }
    }
}

/// `autoscrollDelayMs()`: the autoscroll speed curve, a power curve from 78.5 ms just above 0, through (0.5, 17.2),
/// to (1, 1.8); nil (stopped) at 0
enum FakeAutoscrollSpeed {
    private static let minDelayMs = 1.8
    private static let middleDelayMs = 17.2
    private static let maxDelayMs = 78.5
    private static let curveExponent = log2((maxDelayMs - minDelayMs) / (middleDelayMs - minDelayMs))

    static func delayMs(sliderPosition: Double) -> Double? {
        if sliderPosition <= 0 { return nil }
        let distanceFromFastest = 1 - min(sliderPosition, 1)
        return minDelayMs + (maxDelayMs - minDelayMs) * pow(distanceFromFastest, curveExponent)
    }
}

extension JoinUiState {
    mutating func fillDerivedValues() {
        let waiting: Bool
        switch status {
        case .idle, .failed: waiting = true
        case .checking, .joining, .joined: waiting = false
        }
        canJoin = isSignedIn && SharingRules.isValidName(name) && waiting
    }
}

extension TunerUiState {
    mutating func fillDerivedValues() {
        showA4 = proAvailable
    }
}

extension TuningPickerUiState {
    mutating func fillDerivedValues() {
        let proAvailable = self.proAvailable
        let isPlus = self.isPlus
        shownInstruments = Set(TunerInstrument.allCases.filter { proAvailable || !$0.isPlus })
        presets = Dictionary(grouping: TuningPresets.all.filter { proAvailable || $0.isAvailable(isPlus: isPlus) }, by: \.instrument)
        showCustomTunings = proAvailable
        listedCustomTunings = showCustomTunings ? Dictionary(grouping: customTunings, by: \.instrument) : [:]
    }
}

extension AdvancedSettingsUiState {
    mutating func fillDerivedValues() {
        showProSettings = proAvailable
        if !signedIn { autoscrollMode = .timed }
    }
}
