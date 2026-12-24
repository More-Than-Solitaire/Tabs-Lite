import SharedStubs
import SwiftUI

/// An instrument or tuning to pick in `InstrumentTuningPickers`
struct InstrumentPickerOption<Value: Hashable>: Hashable {
    let value: Value
    let label: String
    /// Whether it's marked as needing Pro
    var isPro = false
}

/// Two menus to pick an instrument and a tuning (`InstrumentTuningPicker.kt`), for chords and for tablature being
/// written. Either is left out when there's only one to pick. In a form they're two rows, and in a menu two submenus.
struct InstrumentTuningPickers<Instrument: Hashable, Tuning: Hashable>: View {
    let instruments: [InstrumentPickerOption<Instrument>]
    @Binding var instrument: Instrument
    let tunings: [InstrumentPickerOption<Tuning>]
    /// Nil if none is picked, or there's none
    @Binding var tuning: Tuning?
    /// Whether the user has Pro, which only matters if some options need it
    var isPlus = true

    var body: some View {
        if instruments.count > 1 {
            Picker(L.s("label_create_tab_instrument"), selection: $instrument) {
                ForEach(instruments, id: \.value) { row($0).tag($0.value) }
            }
            .pickerStyle(.menu)
        }
        if tunings.count > 1 {
            Picker(L.s("label_create_tab_tuning"), selection: $tuning) {
                if !tunings.contains(where: { $0.value == tuning }) { Text(L.s("action_set_tuning")).tag(tuning) }
                ForEach(tunings, id: \.value) { row($0).tag(Tuning?.some($0.value)) }
            }
            .pickerStyle(.menu)
        }
    }

    /// An option, marked like `ProBadge` (the word Pro with a star or a lock) when it needs Pro. Menu items only show
    /// text and an image, so the badge is the word and the symbol.
    @ViewBuilder private func row<Value>(_ option: InstrumentPickerOption<Value>) -> some View {
        if option.isPro {
            Label(option.label + " · " + L.s("plus_badge"), systemImage: isPlus ? "star.fill" : "lock.fill")
                .accessibilityLabel(option.label + ", " + L.s(isPlus ? "plus_badge_unlocked_description" : "plus_setting_locked"))
        } else {
            Text(option.label)
        }
    }
}

/// Picks the instrument and tuning tablature is for (`TablatureInstrumentPicker.kt`); every tuning is free here
struct TablatureInstrumentPickers: View {
    @Binding var kind: NewTabKind
    @Binding var tuning: TabTuning?
    /// The tunings to pick from
    let tunings: [TabTuning]
    /// Whether the instrument can be picked too, or just the tuning
    var canChangeInstrument = true

    var body: some View {
        InstrumentTuningPickers(
            instruments: canChangeInstrument ? NewTabKind.allCases.filter(\.isTabs).map { InstrumentPickerOption(value: $0, label: $0.instrumentLabel) } : [],
            instrument: $kind,
            tunings: tunings.map { InstrumentPickerOption(value: $0, label: $0.label) },
            tuning: $tuning
        )
    }
}
