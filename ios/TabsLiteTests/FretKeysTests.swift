import SharedStubs
import UIKit
import XCTest
@testable import TabsLite

final class FretKeysTests: XCTestCase {
    /// The same keys as Android's `fretPadKey`
    func testKeysWriteWhatTheyType() {
        func key(_ characters: String, code: UIKeyboardHIDUsage = .keyboardErrorUndefined, modifiers: UIKeyModifierFlags = []) -> FretPadKey? {
            FretPadKey(code: code, characters: characters, modifiers: modifiers)
        }
        XCTAssertEqual(key("7"), .digit(7))
        XCTAssertEqual(key("0"), .digit(0))
        XCTAssertEqual(key("H", modifiers: .shift), .symbol("h"))
        XCTAssertEqual(key("~", modifiers: .shift), .symbol("~"))
        XCTAssertEqual(key("|", modifiers: .alternate), .bar)
        XCTAssertEqual(key("-"), .clear)
        XCTAssertEqual(key("", code: .keyboardDeleteOrBackspace), .clear)
        XCTAssertEqual(key("UIKeyInputLeftArrow", code: .keyboardLeftArrow), .left)
        XCTAssertNil(key("q"))
        XCTAssertNil(key("7", modifiers: .command), "a shortcut")
        XCTAssertNil(key("x", modifiers: .control))
    }

    func testOnlyPlainKeysAndSelectAllAreHeld() {
        XCTAssertEqual(HeldKey(code: .keyboardEscape, modifiers: []), .escape)
        XCTAssertEqual(HeldKey(code: .keyboardA, modifiers: .command), .selectAll)
        XCTAssertEqual(HeldKey(code: .keyboardDeleteOrBackspace, modifiers: []), .delete)
        XCTAssertEqual(HeldKey(code: .keyboardDeleteForward, modifiers: .alphaShift), .delete)
        XCTAssertEqual(HeldKey(code: .keyboardDownArrow, modifiers: .numericPad), .forward)
        XCTAssertEqual(HeldKey(code: .keyboardSpacebar, modifiers: []), .forward)
        XCTAssertEqual(HeldKey(code: .keyboardLeftArrow, modifiers: .numericPad), .back)
        XCTAssertEqual(HeldKey(code: .keyboardPageUp, modifiers: []), .pageUp)
        XCTAssertNil(HeldKey(code: .keyboardRightArrow, modifiers: [.command, .numericPad]))
        XCTAssertNil(HeldKey(code: .keyboardA, modifiers: []))
        XCTAssertNil(HeldKey(code: .keyboardA, modifiers: [.command, .shift]))
        XCTAssertNil(HeldKey(code: .keyboardDeleteOrBackspace, modifiers: .command))
    }

    func testTypingHidesTheFretPadUnlessAskedFor() {
        XCTAssertEqual(FretPadDisplay.shown.afterTyping, .replaced)
        XCTAssertEqual(FretPadDisplay.kept.afterTyping, .kept)
        XCTAssertEqual(FretPadDisplay.hidden.afterTyping, .hidden)
        XCTAssertFalse(FretPadDisplay.replaced.showsPad)
    }
}
