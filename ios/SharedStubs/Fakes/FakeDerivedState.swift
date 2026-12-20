// The fakes' copies of what the Kotlin UI states work out from their other fields (the fields marked "Kotlin's"
// in UiStates.swift). The app takes those values from the Kotlin state; the fakes have no Kotlin state, so each
// fake calls `fillDerivedValues()` on the state it hands out. Nothing here runs in the app on the Kotlin code.
import Foundation

extension HomeUiState {
    mutating func fillDerivedValues() {
        showAccount = accountsAvailable
        showImportTab = accountsAvailable
        createTabOnWebUrl = accountsAvailable ? nil : CreateOnWeb.create()
        sendsFeedbackByEmail = !accountsAvailable
    }
}

extension SearchUiState {
    mutating func fillDerivedValues() {
        createTabOnWebUrl = accountsAvailable ? nil : CreateOnWeb.create(songQuery: query)
    }
}

extension TabUiState {
    mutating func fillDerivedValues() {
        autoscroll.systemBarsHidden = autoscroll.hideSystemBars && !autoscroll.paused
        autoscroll.delayMs = FakeAutoscrollSpeed.delayMs(sliderPosition: autoscroll.sliderPosition)

        let proAvailable = chords.proAvailable
        chords.instrumentOptions = Instrument.allCases.filter { proAvailable || !$0.isPlus }
        chords.tuningOptions = ChordTuning.all(chords.instrument).filter { proAvailable || !$0.isPlus }

        let simplify = chords.simplify
        let customization = simplify.customization
        let customizing = simplify.customize && simplify.isPlus
        let simplifies = simplify.level < SimplifyChordsUiState.originalLevel
        chords.simplify.isCustom = customizing
            && (!customization.added.isEmpty || !customization.removed.isEmpty || customization.keepBass != nil || customization.keepsRepeats(level: simplify.level) == simplifies)
        chords.simplify.active = simplifies || (customizing && (!customization.removed.isEmpty || !customization.keepsRepeats(level: simplify.level)))
        chords.simplify.showCustomize = simplify.proAvailable

        wantsMicrophone = calibration != nil || (autoscroll.mode == .followChords && !autoscroll.paused)
        showRating = accountsAvailable && tab?.isPrivate != true
        showNote = accountsAvailable
        sharesPrivateTab = accountsAvailable && tab?.isPrivate == true
        if let tab, !accountsAvailable {
            newVersionOnWebUrl = CreateOnWeb.newVersion(songId: tab.songId, tabId: tab.tabId)
            suggestFixOnWebUrl = CreateOnWeb.suggestFix(songId: tab.songId, tabId: tab.tabId)
        } else {
            newVersionOnWebUrl = nil
            suggestFixOnWebUrl = nil
        }
        reportsProblemsByEmail = !accountsAvailable
    }
}

/// `autoscrollDelayMs()`: the autoscroll speed curve, a power curve from 74 ms just above 0, through (0.5, 15),
/// to (1, 1); nil (stopped) at 0
enum FakeAutoscrollSpeed {
    private static let minDelayMs = 1.0
    private static let middleDelayMs = 15.0
    private static let maxDelayMs = 74.0
    private static let curveExponent = log2((maxDelayMs - minDelayMs) / (middleDelayMs - minDelayMs))

    static func delayMs(sliderPosition: Double) -> Double? {
        if sliderPosition <= 0 { return nil }
        let distanceFromFastest = 1 - min(sliderPosition, 1)
        return minDelayMs + (maxDelayMs - minDelayMs) * pow(distanceFromFastest, curveExponent)
    }
}

extension PlaylistUiState {
    mutating func fillDerivedValues() {
        canShare = accountsAvailable
    }
}

extension SharedPlaylistUiState {
    mutating func fillDerivedValues() {
        showSharedByPro = accountsAvailable
        notFoundMayBePrivate = !accountsAvailable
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

extension TabSharingUiState {
    mutating func fillDerivedValues() {
        showProBadge = proAvailable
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
        showSmartScroll = proAvailable
        if !signedIn { autoscrollMode = .timed }
    }
}
