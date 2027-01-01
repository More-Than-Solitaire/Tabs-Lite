import SharedStubs
import SwiftUI

/// What the tab's header says about its key, and what its menu of keys offers (`KeyPicker.kt`)
struct KeyPickerState {
    /// The key shown and the easier ones
    let keys: KeyChoices
    /// The keys to choose from; empty for no menu
    let choices: [KeyChoice]
    /// Whether none is easier than as written, which the list of keys says
    let noEasierKey: Bool
    /// Whether the chords are for an instrument a capo goes on
    let showsCapo: Bool
    /// How key and chord names are written
    let notation: ChordNotation

    /// The most of a key's chords its row shows; the first are the most played
    static let mostChords = 8

    /// Nil if the tab has no chords
    init?(_ state: TabUiState) {
        guard let keys = state.keys else { return nil }
        self.keys = keys
        noEasierKey = !state.keysWithNoneEasier.isEmpty
        choices = noEasierKey ? state.keysWithNoneEasier : state.keyChoices
        showsCapo = state.chords.tuning != nil
        notation = state.chords.chordNotation
    }

    /// The rest of the twelve keys, which aren't in `choices`
    var otherKeys: [KeyChoice] { keys.every.filter { key in !choices.contains { $0.isSameKey(as: key) } } }

    /// The key and the capo: the tab's own, or once transposed the one for its original key; may be empty
    var keyAndCapo: String {
        var capo: String?
        if keys.isTransposed {
            if showsCapo { capo = capoForOriginalKey(keys.current) }
        } else if keys.written.capo > 0 {
            capo = L.s("song_version_capo", keys.written.capo)
        }
        let key = keys.current.key.isEmpty ? nil : L.s("tab_key", notation.display(keys.current.key))
        return [key, capo].compactMap { $0 }.joined(separator: " · ")
    }

    /// `keyAndCapo`, and the easiest key while the tab is as written
    var summary: String {
        var easiest: String?
        if !choices.isEmpty, !keys.isTransposed, let choice = keys.easier.first {
            easiest = L.s("tab_easier_key", choice.key.isEmpty ? Self.signed(choice.transpose) : notation.display(choice.key))
        }
        return [keyAndCapo.isEmpty ? nil : keyAndCapo, easiest].compactMap { $0 }.joined(separator: " · ")
    }

    /// The name of `choice` in the menu
    func title(_ choice: KeyChoice) -> String {
        let key = notation.display(choice.key)
        if choice == keys.written { return key.isEmpty ? L.s("tab_as_written") : L.s("tab_key_as_written", key) }
        let steps = Self.signed(choice.transpose)
        return key.isEmpty ? L.s("tab_transpose_by", steps) : L.s("tab_key_transposed", key, steps)
    }

    /// Which of the chords of `choice` are harder, and the capo it needs
    func notes(_ choice: KeyChoice) -> [String] {
        let harder = choice.harderChords
        let names = harder.prefix(Self.mostChords).map(notation.display).joined(separator: ", ")
        let chords = harder.isEmpty ? L.s("tab_key_all_easy") : L.s("tab_key_harder_chords", names + (harder.count > Self.mostChords ? "…" : ""))
        var capo: String?
        if choice != keys.written {
            capo = capoForOriginalKey(choice)
        } else if choice.capo > 0 {
            capo = L.s("song_version_capo", choice.capo)
        }
        return [chords, capo].compactMap { $0 }
    }

    /// Which capo makes `choice` sound in the tab's original key, named unless the tab's own capo leaves unclear what its key means
    private func capoForOriginalKey(_ choice: KeyChoice) -> String {
        if choice.capo == 0 { return L.s("tab_no_capo_for_original_key") }
        let original = keys.written.key
        return original.isEmpty || keys.written.capo > 0
            ? L.s("tab_capo_for_original_key", choice.capo) : L.s("tab_capo_for_key", choice.capo, notation.display(original))
    }

    /// `halfSteps` with a plus if it's up, as the transpose control shows it
    /// Half steps with a plus if it's up
    static func signed(_ halfSteps: Int) -> String { halfSteps > 0 ? "+\(halfSteps)" : "\(halfSteps)" }
}

/// What a row of the menu says about `choice`: the key, its chords with the harder ones only outlined, and the capo for
/// the original key. The one shown is marked.
struct KeyChoiceLabel: View {
    let picker: KeyPickerState
    let choice: KeyChoice

    /// Whether the tab is shown in this key
    private var isCurrent: Bool { choice.isSameKey(as: picker.keys.current) }

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 10) {
            Image(systemName: "checkmark").opacity(isCurrent ? 1 : 0).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text(picker.title(choice))
                // the notes name the harder ones, so VoiceOver needn't read every chord
                FlowLayout(spacing: 4) {
                    ForEach(choice.chords.prefix(KeyPickerState.mostChords), id: \.self) { chord in
                        chip(picker.notation.display(chord), isHarder: choice.harderChords.contains(chord))
                    }
                    if choice.chords.count > KeyPickerState.mostChords { Text("…") }
                }
                .font(.footnote.bold())
                .accessibilityHidden(true)
                ForEach(picker.notes(choice), id: \.self) { Text($0).font(.footnote).foregroundStyle(.secondary) }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    /// One of the key's chords: filled if it has an easy open shape, only outlined if it's harder
    private func chip(_ chord: String, isHarder: Bool) -> some View {
        let shape = RoundedRectangle(cornerRadius: 5)
        return Text(chord)
            .padding(.horizontal, 7)
            .padding(.vertical, 2)
            .background { if !isHarder { shape.fill(.tint.opacity(0.25)) } }
            .overlay { if isHarder { shape.strokeBorder(.secondary, lineWidth: 1) } }
    }
}
