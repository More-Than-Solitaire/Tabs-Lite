import Shared
import SharedStubs
import XCTest
@testable import TabsLite

/// What the header and the menu of easier keys say (`KeyPickerTest` in Kotlin)
final class KeyPickerTests: XCTestCase {
    /// The picker for a song with the chords B, E and F#
    private func picker(key: String = "B", capo: Int = 0, transpose: Int = 0, canChoose: Bool = true, tuning: SharedStubs.ChordTuning? = SharedStubs.ChordTuning.standard(.guitar)) throws -> KeyPickerState {
        var state = SharedStubs.TabUiState()
        let keys = SharedStubs.KeyChoices(try XCTUnwrap(Shared.KeyChoices.companion.of(
            content: "{ch:B} {ch:E} {ch:F#}", key: key, capo: Int32(capo), transpose: Int32(transpose), useFlats: false, simplify: nil
        )))
        state.keys = keys
        if canChoose { state.keyChoices = [keys.written] + keys.easier }
        state.chords.tuning = tuning
        return try XCTUnwrap(KeyPickerState(state))
    }

    func testEveryEasierKeySaysItsCapo() throws {
        let picker = try picker()
        XCTAssertEqual(picker.summary, "Key: B · Easier: A")
        XCTAssertEqual(picker.choices.map(picker.title), ["Key of B, as written", "Key of A (-2)", "Key of D (+3)", "Key of G (-4)"])
        XCTAssertEqual(picker.choices.map(picker.notes), [
            ["Harder: B, F#"], ["All easy chords", "Capo 2 for B"], ["All easy chords", "Capo 9 for B"], ["All easy chords", "Capo 4 for B"],
        ])
    }

    func testTheOtherKeysAreTheRestOfTheTwelve() throws {
        let picker = try picker()
        XCTAssertEqual(picker.otherKeys.count, 8)
        XCTAssertEqual(Set(picker.choices + picker.otherKeys).count, 12)
    }

    func testATransposedTabSaysTheCapoForItsOriginalKey() throws {
        XCTAssertEqual(try picker(transpose: -2).summary, "Key: A · Capo 2 for B")
    }

    func testATabWithoutAKeyIsLabeledByHalfSteps() throws {
        let picker = try picker(key: "", capo: 2)
        XCTAssertEqual(picker.summary, "Capo 2 · Easier: -2")
        XCTAssertEqual(picker.keyAndCapo, "Capo 2")
        XCTAssertEqual(picker.title(picker.choices[1]), "Transpose -2")
        XCTAssertEqual(picker.notes(picker.choices[1]).last, "Capo 4 for original key")
    }

    func testAPianoHasNoCapo() throws {
        XCTAssertEqual(try picker(transpose: -2, canChoose: false, tuning: nil).summary, "Key: A")
    }
}
