import SharedStubs
import SwiftUI
import UIKit

/// The staff at `sectionIndex` whose instrument or tuning is being changed
struct StaffTuningRequest: Identifiable {
    let sectionIndex: Int
    var id: Int { sectionIndex }
}

/// Asks which instrument and tuning a staff of tablature is for, and whether the rest of the tab is too
/// (`StaffTuningSheet.kt`)
struct StaffTuningSheet: View {
    /// The tunings the tab can have as it is
    let tunings: [TabTuning]
    let canChangeInstrument: Bool
    /// Whether changing the whole tab renames the strings under other notes
    let otherStavesHaveNotes: Bool
    /// The tuning is nil for drums, which have none
    let onChange: (_ kind: NewTabKind, _ tuning: TabTuning?, _ wholeTab: Bool) -> Void
    private let currentInstrument: NewTabKind
    @State private var instrument: NewTabKind
    @State private var tuning: TabTuning?
    @Environment(\.dismiss) private var dismiss

    init(kind: NewTabKind, tuning: TabTuning?, tunings: [TabTuning], canChangeInstrument: Bool, otherStavesHaveNotes: Bool, onChange: @escaping (_ kind: NewTabKind, _ tuning: TabTuning?, _ wholeTab: Bool) -> Void) {
        self.tunings = tunings
        self.canChangeInstrument = canChangeInstrument
        self.otherStavesHaveNotes = otherStavesHaveNotes
        self.onChange = onChange
        // tablature in a chords tab is for guitar
        currentInstrument = canChangeInstrument && !kind.isTabs ? .guitarTabs : kind
        _instrument = State(initialValue: currentInstrument)
        _tuning = State(initialValue: tuning)
    }

    private var options: [TabTuning] { instrument == currentInstrument ? tunings : instrument.tunings }
    private var fits: Bool { options.isEmpty || options.contains { $0 == tuning } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TablatureInstrumentPickers(kind: $instrument, tuning: $tuning, tunings: options, canChangeInstrument: canChangeInstrument)
                } footer: {
                    Text(L.s("hint_change_staff_tuning"))
                }
                Section {
                    Button(L.s("action_change_whole_tab")) { change(wholeTab: true) }
                    Button(L.s("action_change_only_this_tablature")) { change(wholeTab: false) }
                } footer: {
                    if otherStavesHaveNotes { Text(L.s("message_other_tablature_has_notes")) }
                }
                .disabled(!fits)
            }
            .navigationTitle(L.s(canChangeInstrument ? "action_change_instrument_or_tuning" : "action_change_tuning"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
            .onChange(of: instrument) {
                if !fits { tuning = options.first }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func change(wholeTab: Bool) {
        onChange(instrument, options.isEmpty ? nil : tuning, wholeTab)
        dismiss()
    }
}
