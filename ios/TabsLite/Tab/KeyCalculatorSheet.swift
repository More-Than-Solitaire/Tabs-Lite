import SharedStubs
import SwiftUI

/// Works out which key the tab is played and heard in (`KeyCalculatorSheet.kt`). Its transposition is the tab's, but the capo is only to
/// try: the tab keeps its own.
struct KeyCalculatorSheet: View {
    let calculator: KeyCalculator
    let notation: ChordNotation
    let onTransposeUp: () -> Void
    let onTransposeDown: () -> Void
    /// The fret of the capo to try
    @State private var capo: Int
    @Environment(\.dismiss) private var dismiss

    /// The most chords listed, the most played ones
    private static let mostChordsListed = 8

    init(calculator: KeyCalculator, notation: ChordNotation, onTransposeUp: @escaping () -> Void, onTransposeDown: @escaping () -> Void) {
        self.calculator = calculator
        self.notation = notation
        self.onTransposeUp = onTransposeUp
        self.onTransposeDown = onTransposeDown
        _capo = State(initialValue: calculator.tabCapo)
    }

    var body: some View {
        NavigationStack {
            Form {
                if let wrongKey { wrongKeySection(wrongKey) }
                resultSection
                steppers
                factsSection
            }
            .navigationTitle(L.s("key_calculator"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(L.s("generic_action_done")) { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }

    /// What's said when the key on the tab doesn't match its chords, or nil if it does
    private var wrongKey: String? {
        guard calculator.isWrittenKeyWrong, let written = calculator.written, let chordsKey = calculator.writtenChordsKey else { return nil }
        if calculator.tabCapo > 0, let heard = calculator.writtenChordsKeyWithCapo {
            return L.s("key_calculator_wrong_with_capo", name(written), name(chordsKey), calculator.tabCapo, name(heard))
        }
        return L.s("key_calculator_wrong", name(written), name(chordsKey))
    }

    private func wrongKeySection(_ text: String) -> some View {
        Section {
            Label {
                VStack(alignment: .leading, spacing: 4) {
                    Text(L.s("key_calculator_wrong_title")).font(.headline)
                    Text(text).font(.subheadline)
                }
            } icon: {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
            }
        }
    }

    /// The key played and the one heard, at the top so they're seen to change in a half-height sheet
    private var resultSection: some View {
        Section {
            LabeledContent(L.s("key_calculator_playing")) { Text(name(calculator.shapes)).font(.headline).foregroundStyle(Color.primary) }
            LabeledContent(L.s("key_calculator_sounding")) { Text(name(calculator.sounding(capo: capo))).font(.headline).foregroundStyle(Color.primary) }
        } footer: {
            Text(originalKeyNote)
        }
    }

    /// Whether this is the key the tab was written in, or which capo makes it so
    private var originalKeyNote: String {
        if calculator.soundsOriginal(capo: capo) { return L.s("key_calculator_sounds_original") }
        if calculator.capoForOriginalKey == 0 { return L.s("tab_no_capo_for_original_key") }
        return L.s("tab_capo_for_original_key", calculator.capoForOriginalKey)
    }

    @ViewBuilder private var steppers: some View {
        // as on the tab itself, which has no transpose buttons without chords
        if !calculator.chords.isEmpty {
            Section {
                Stepper {
                    LabeledContent(L.s("key_calculator_transposed"), value: KeyPickerState.signed(calculator.transpose))
                } onIncrement: {
                    onTransposeUp()
                } onDecrement: {
                    onTransposeDown()
                }
            } footer: {
                Text(L.s("key_calculator_transpose_hint"))
            }
        }
        Section {
            // the fret after 11 is the same key as no capo
            Stepper(value: $capo, in: 0...max(11, calculator.tabCapo)) {
                LabeledContent(L.s("label_create_tab_capo"), value: capo == 0 ? L.s("filter_no_capo") : L.s("song_version_capo", capo))
            }
        } footer: {
            Text(L.s("key_calculator_capo_hint"))
        }
        .onChange(of: capo) { _, capo in
            UIAccessibility.post(notification: .announcement, argument: L.s("key_calculator_sounding") + " " + name(calculator.sounding(capo: capo)))
        }
    }

    /// What's known about the tab
    private var factsSection: some View {
        Section {
            LabeledContent(L.s("key_calculator_written"), value: calculator.written.map(name) ?? L.s("key_calculator_not_given"))
            if calculator.chords.isEmpty && calculator.transpose != 0 {
                LabeledContent(L.s("key_calculator_transposed"), value: KeyPickerState.signed(calculator.transpose))
            }
            if !calculator.chords.isEmpty {
                LabeledContent(L.s("key_calculator_chords"), value: chordList)
                LabeledContent(L.s("key_calculator_chords_fit"), value: fittingKeys)
            }
        } footer: {
            if let note { Text(note) }
        }
    }

    private var chordList: String {
        calculator.chords.prefix(Self.mostChordsListed).map(notation.display).joined(separator: "  ")
            + (calculator.chords.count > Self.mostChordsListed ? " …" : "")
    }

    /// The keys the chords fit, as "G major or E minor"
    private var fittingKeys: String {
        let names = calculator.chordsKeys.map(name)
        return names.dropFirst().reduce(names.first ?? "") { L.s("key_calculator_or", $0, $1) }
    }

    /// What the chords don't say for sure about the key, or nil
    private var note: String? {
        guard let best = calculator.chordsKeys.first else { return L.s("key_calculator_no_chords") }
        if calculator.isGuess { return L.s("key_calculator_guess") }
        return calculator.fitsRelativeOfShapes ? L.s("key_calculator_same_notes", name(calculator.shapes), name(best)) : nil
    }

    private func name(_ key: MusicalKey) -> String {
        L.s(key.isMinor ? "key_calculator_minor" : "key_calculator_major", notation.display(key.note))
    }
}
