// Adapters for the tuner, the tuning picker and the advanced settings (INTEGRATION.md, section 3)
import Foundation
import Observation
import Shared
import SharedStubs

final class TunerAdapter: ViewModelAdapter<Shared.TunerViewModel, Shared.TunerUiState, SharedStubs.TunerUiState>, TunerViewModeling {
    init(_ kotlin: Shared.TunerViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.TunerUiState($0) }
    }

    func startListening() { kotlin.startListening() }
    func stopListening() { kotlin.stopListening() }
    func setMode(newMode: SharedStubs.TunerMode) { kotlin.setMode(newMode: newMode.sameCase(in: Shared.TunerMode.self)) }
    func selectString(index: Int) { kotlin.selectString(index: Int32(index)) }
    func playReferenceTone(stringIndex: Int?) { kotlin.playReferenceTone(stringIndex: stringIndex.map { KotlinInt(int: Int32($0)) }) }
    func selectFavorite(tuning: SharedStubs.Tuning) { kotlin.selectFavorite(tuning: tuning.kotlin) }
    func setA4(hz: Double) { kotlin.setA4(hz: hz) }
    func setHapticsEnabled(enabled: Bool) { kotlin.setHapticsEnabled(enabled: enabled) }
    func onPermissionResult(granted: Bool) { kotlin.onPermissionResult(granted: granted) }
}

final class TuningPickerAdapter: ViewModelAdapter<Shared.TuningPickerViewModel, Shared.TuningPickerUiState, SharedStubs.TuningPickerUiState>, TuningPickerViewModeling {
    init(_ kotlin: Shared.TuningPickerViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.TuningPickerUiState($0) }
    }

    func showInstrument(instrument: SharedStubs.TunerInstrument) { kotlin.showInstrument(instrument: instrument.sameCase(in: Shared.TunerInstrument.self)) }
    func selectTuning(tuning: SharedStubs.Tuning) { kotlin.selectTuning(tuning: tuning.kotlin) }
    func toggleFavorite(tuning: SharedStubs.Tuning) { kotlin.toggleFavorite(tuning: tuning.kotlin) }
    func saveCustomTuning(tuning: SharedStubs.Tuning) { kotlin.saveCustomTuning(tuning: tuning.kotlin) }
    func deleteCustomTuning(tuning: SharedStubs.Tuning) { kotlin.deleteCustomTuning(tuning: tuning.kotlin) }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
    func onUserMessageAction(action: SharedStubs.UserMessage.Action) {
        kotlin.onUserMessageAction(action: action.sameCase(in: Shared.UserMessage.Action.self))
    }
}

final class ReviewResponsesAdapter: ViewModelAdapter<Shared.ReviewResponsesViewModel, Shared.ReviewResponsesUiState, SharedStubs.ReviewResponsesUiState>, ReviewResponsesViewModeling {
    init(_ kotlin: Shared.ReviewResponsesViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.ReviewResponsesUiState($0) }
    }
}

final class DraftsAdapter: ViewModelAdapter<Shared.DraftsViewModel, Shared.DraftsUiState, SharedStubs.DraftsUiState>, DraftsViewModeling {
    init(_ kotlin: Shared.DraftsViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.DraftsUiState($0) }
    }

    func delete(editor: String) { kotlin.delete(editor: editor) }
    func onUserMessageShown() { kotlin.onUserMessageShown() }
    func onUserMessageAction(action: SharedStubs.UserMessage.Action) {
        kotlin.onUserMessageAction(action: action.sameCase(in: Shared.UserMessage.Action.self))
    }
}

final class AdvancedSettingsAdapter: ViewModelAdapter<Shared.AdvancedSettingsViewModel, Shared.AdvancedSettingsUiState, SharedStubs.AdvancedSettingsUiState>, AdvancedSettingsViewModeling {
    init(_ kotlin: Shared.AdvancedSettingsViewModel) {
        super.init(kotlin, ViewModelLifetime(viewModel: kotlin), kotlin.state) { SharedStubs.AdvancedSettingsUiState($0) }
    }

    func setAppTheme(theme: SharedStubs.ThemeSelection) { kotlin.setAppTheme(theme: theme.sameCase(in: Shared.ThemeSelection.self)) }
    func setAutoscrollMode(mode: SharedStubs.AutoscrollMode) { kotlin.setAutoscrollMode(mode: mode.sameCase(in: Shared.AutoscrollMode.self)) }
    func onSignInPromptClosed() { kotlin.onSignInPromptClosed() }
    func setAutoscrollButtonOpacity(opacity: Double) { kotlin.setAutoscrollButtonOpacity(opacity: Float(opacity)) }
    func setImmersiveMode(mode: SharedStubs.ImmersiveMode) { kotlin.setImmersiveMode(mode: mode.sameCase(in: Shared.ImmersiveMode.self)) }
    func setPageTurnerMode(mode: SharedStubs.PageTurnerMode) { kotlin.setPageTurnerMode(mode: mode.sameCase(in: Shared.PageTurnerMode.self)) }
    func setAdminMode(on: Bool) { kotlin.setAdminMode(on: on) }
    func setReviewEmails(on: Bool) { kotlin.setReviewEmails(on: on) }
    func onReviewEmailsFailureShown() { kotlin.onReviewEmailsFailureShown() }
    func setKeepPlayHistory(on: Bool) { kotlin.setKeepPlayHistory(on: on) }
    func clearPlayHistory() { kotlin.clearPlayHistory() }
    func setChordNotation(notation: SharedStubs.ChordNotation) { kotlin.setChordNotation(notation: notation.sameCase(in: Shared.ChordNotation.self)) }
}

// MARK: - Conversions

extension SharedStubs.Tuning {
    init(_ tuning: Shared.Tuning) {
        self.init(
            id: tuning.id,
            instrument: tuning.instrument.sameCase(in: SharedStubs.TunerInstrument.self),
            strings: tuning.strings.map { Int($0.intValue) },
            isPlus: tuning.isPlus,
            nameKey: tuning.name?.key,
            customName: tuning.customName
        )
    }

    var kotlin: Shared.Tuning {
        Shared.Tuning(
            id: id,
            instrument: instrument.sameCase(in: Shared.TunerInstrument.self),
            strings: strings.map { KotlinInt(int: Int32($0)) },
            isPlus: isPlus,
            name: Shared.TuningName.allCases.first { $0.key == nameKey },
            customName: customName
        )
    }
}

extension SharedStubs.TunerUiState {
    init(_ state: Shared.TunerUiState) {
        self.init()
        reading = state.reading.map { reading in
            SharedStubs.TunerReading(
                hz: reading.hz,
                targetMidi: Int(reading.targetMidi),
                cents: reading.cents,
                stringIndex: reading.stringIndex.map { Int($0.intValue) },
                inTune: reading.inTune
            )
        }
        trail = state.trail.map { ($0 as? KotlinFloat)?.doubleValue }
        tuning = SharedStubs.Tuning(state.tuning)
        favorites = state.favorites.map(SharedStubs.Tuning.init)
        mode = state.mode.sameCase(in: SharedStubs.TunerMode.self)
        selectedString = Int(state.selectedString)
        tunedStrings = Set(state.tunedStrings.map { Int($0.intValue) })
        a4Hz = state.a4Hz
        hapticsEnabled = state.hapticsEnabled
        useFlats = state.useFlats
        notation = state.notation.sameCase(in: SharedStubs.ChordNotation.self)
        isPlus = state.isPlus
        proAvailable = state.proAvailable
        microphoneError = state.microphoneError
        showA4 = state.showA4
    }
}

extension SharedStubs.TuningPickerUiState {
    init(_ state: Shared.TuningPickerUiState) {
        self.init()
        selected = SharedStubs.Tuning(state.selected)
        customTunings = state.customTunings.map(SharedStubs.Tuning.init)
        favoriteIds = state.favoriteIds
        instrument = state.instrument.map { $0.sameCase(in: SharedStubs.TunerInstrument.self) }
        useFlats = state.useFlats
        notation = state.notation.sameCase(in: SharedStubs.ChordNotation.self)
        isPlus = state.isPlus
        proAvailable = state.proAvailable
        showCustomTunings = state.showCustomTunings
        userMessage = state.userMessage.map(SharedStubs.UserMessage.init)
        // what the picker lists for each instrument is Kotlin's (`TuningPresets` and the edition's rules)
        shownInstruments = []
        for instrument in Shared.TunerInstrument.allCases {
            let mirror = instrument.sameCase(in: SharedStubs.TunerInstrument.self)
            if state.shows(instrument: instrument) { shownInstruments.insert(mirror) }
            presets[mirror] = state.presetsFor(instrument: instrument).map(SharedStubs.Tuning.init)
            listedCustomTunings[mirror] = state.customTuningsFor(instrument: instrument).map(SharedStubs.Tuning.init)
        }
    }
}

extension SharedStubs.AdvancedSettingsUiState {
    init(_ state: Shared.AdvancedSettingsUiState) {
        self.init()
        appTheme = state.appTheme.sameCase(in: SharedStubs.ThemeSelection.self)
        autoscrollMode = state.autoscrollMode.sameCase(in: SharedStubs.AutoscrollMode.self)
        autoscrollButtonOpacity = Double(state.autoscrollButtonOpacity)
        immersiveMode = state.immersiveMode.sameCase(in: SharedStubs.ImmersiveMode.self)
        pageTurnerMode = state.pageTurnerMode.sameCase(in: SharedStubs.PageTurnerMode.self)
        isPlus = state.isPlus
        proAvailable = state.proAvailable
        chordNotation = state.chordNotation.sameCase(in: SharedStubs.ChordNotation.self)
        showProSettings = state.showProSettings
        signedIn = state.signedIn
        showAdminMode = state.showAdminMode
        adminMode = state.adminMode
        keepPlayHistory = state.keepPlayHistory
        hasPlayHistory = state.hasPlayHistory
        showReviewEmails = state.showReviewEmails
        reviewEmails = state.reviewEmails?.boolValue
        reviewEmailsFailed = state.reviewEmailsFailed
        asksToSignIn = state.asksToSignIn
    }
}
