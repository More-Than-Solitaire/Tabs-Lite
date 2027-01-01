import Shared
import SharedStubs
import XCTest
@testable import TabsLite

/// The create tab screen's Swift parts that have to agree with the Kotlin `CreateTabViewModel` they drive
final class CreateTabKotlinAgreementTests: XCTestCase {
    func testTheCapoRangeIsKotlins() {
        let range = Shared.CreateTabViewModel.companion.CAPO_RANGE
        XCTAssertEqual(SharedStubs.CreateTabUiState.capoRange, Int(range.first)...Int(range.last))
    }
}

/// `ChordMark`'s offsets, without the Kotlin side
final class ChordMarkTests: XCTestCase {
    func testMarksKnowTheirColumnPastTheEndOfTheLine() {
        let content = SharedStubs.EditorContent(lines: [
            SharedStubs.DocLine(
                line: .chord(SharedStubs.ChordLine("Hi", chords: [SharedStubs.PlacedChord(offset: 0, name: "G"), SharedStubs.PlacedChord(offset: 5, name: "C")])),
                origin: SharedStubs.LineOrigin(block: 0, inTab: false)
            ),
        ], sections: [SharedStubs.EditorSection(kind: .text, start: 0, end: 1)])
        let marks = ChordMark.marks(content, content.sections[0])
        XCTAssertEqual(marks.map(\.offset), [0, 5])
        XCTAssertEqual(marks.map(\.anchor), [0, 2])
        XCTAssertEqual(marks.map(\.extraColumns), [0, 3])
    }
}

final class CreateTabUiStateTests: XCTestCase {
    func testTablatureCanBeForAnyInstrument() {
        for kind in SharedStubs.NewTabKind.allCases where kind.isTabs {
            XCTAssertEqual(SharedStubs.NewTabKind.of(kind.type, instrumentId: kind.instrumentId), kind)
        }
    }

    func testChordNamesLeaveOutBracesAndLineBreaks() {
        // Swift counts "\r\n" as one Character
        for name in [" A}m{7 ", "G\r\nsus4", "{}"] {
            XCTAssertEqual(SharedStubs.sanitizeChordName(name), Shared.TabDocumentOpsKt.sanitizeChordName(name: name), name)
        }
    }

    func testOnlyAnAdminsPublicSubmissionsArePublishedAtOnce() {
        var state = CreateTabUiState()
        state.keepPrivate = false
        XCTAssertFalse(state.publishes)
        state.isAdmin = true
        XCTAssertTrue(state.publishes)
        state.keepPrivate = true
        XCTAssertFalse(state.publishes)
        state.mode = .suggestFix
        XCTAssertTrue(state.publishes)
        state.mode = .editOwn
        XCTAssertTrue(state.publishes)
        state.isOwnTabPrivate = true
        XCTAssertFalse(state.publishes)
    }
}

/// What Swift once read wrong from the Kotlin ViewModels' states. What the ViewModels do is tested in Kotlin.
@MainActor
final class SampleViewModelFactoryTests: XCTestCase {
    private let store = FakeStore()
    private lazy var factory = SampleViewModelFactory(store: store)

    /// Waits until `condition` holds, as the ViewModel loads and saves in the background
    private func waitUntil(_ what: String, _ condition: () -> Bool) async throws {
        for _ in 0..<200 where !condition() { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(condition(), "never \(what)")
    }

    /// Opening the filter crashed, as the tags' IDs couldn't be read
    func testTheFavoritesFilterHasTheTags() async throws {
        let home = factory.home()
        try await waitUntil("listed the favorites") { !home.state.favorites.songs.isEmpty }
        home.openFavoritesFilter()
        try await waitUntil("opened the filter") { home.state.favorites.filter?.tags[1]?.name == "Easy" }
        XCTAssertEqual(home.state.favorites.filter?.playlistTitles[1], "Campfire")
    }

    /// The trail was empty for a while, as its floats were read as doubles
    func testTheTunerDrawsWhatItHears() async throws {
        let tuner = factory.tuner()
        tuner.startListening()
        try await waitUntil("heard the A string") { tuner.state.reading?.stringIndex == 1 && tuner.state.trail.compactMap { $0 }.count > 5 }
        XCTAssertTrue(tuner.state.trail.compactMap { $0 }.allSatisfy { (-25 ... -3).contains($0) })
        tuner.stopListening()
        try await waitUntil("stopped") { tuner.state.reading == nil }
    }
}

/// Touching the chords of the visual tab editor
@MainActor
final class ChordTextTouchTests: XCTestCase {
    /// `markup` as the editor shows it
    private func kotlinContent(_ markup: String) -> SharedStubs.EditorContent {
        SharedStubs.EditorContent(Shared.EditorContent.companion.fromMarkup(content: markup))
    }

    /// A tap moves the cursor to the letter under the chord, and the chord's menu is left for holding it
    func testTappingAChordMovesTheCursorToItsLetter() throws {
        let content = kotlinContent("[Verse]\nfirst {ch:Am}line")
        let section = content.sections[0]
        let view = ChordTextUIView()
        view.setStyledText(content.textOf(section))
        var moved: ChordMark?
        view.setMarks(ChordMark.marks(content, section)) { mark in [ChordAction(title: "Move", systemImage: "arrow.left") { moved = mark }] }

        let button = try XCTUnwrap(view.subviews.compactMap { $0 as? ChordButton }.first)
        XCTAssertEqual(button.heldMenu.menu?.children.map(\.title), ["Move"])
        // for VoiceOver, too
        let action = try XCTUnwrap(button.accessibilityCustomActions?.first)
        XCTAssertEqual(action.name, "Move")
        XCTAssertEqual(action.actionHandler?(action), true)
        XCTAssertEqual(moved?.name, "Am")
        XCTAssertNil(button.menu, "it would keep the chord from being dragged")
        var selected: ChordMark?
        view.onSelectChord = { selected = $0 }
        button.sendActions(for: .touchUpInside)

        XCTAssertEqual(view.selectedRange, NSRange(location: 14, length: 0))
        XCTAssertEqual(selected?.name, "Am")
    }

    /// A touch just beside a chord can hold it, unless text is selected, whose handles may be there
    func testAChordIsHeldFromJustBesideIt() throws {
        let content = kotlinContent("[Verse]\nfirst {ch:Am}line that goes on")
        let section = content.sections[0]
        let view = ChordTextUIView()
        view.frame = CGRect(x: 0, y: 0, width: 360, height: 200)
        view.setStyledText(content.textOf(section))
        view.setMarks(ChordMark.marks(content, section)) { _ in [] }
        view.layoutIfNeeded()

        let button = try XCTUnwrap(view.subviews.compactMap { $0 as? ChordButton }.first)
        let beside = CGPoint(x: button.frame.maxX + 15, y: button.frame.midY)
        XCTAssertIdentical(view.hitTest(beside, with: nil), button)
        XCTAssertNotIdentical(view.hitTest(CGPoint(x: button.frame.maxX + 40, y: button.frame.midY), with: nil), button)
        view.selectedRange = NSRange(location: 0, length: 5)
        XCTAssertNotIdentical(view.hitTest(beside, with: nil), button)
    }
}

/// Where a dragged chord goes when it's dropped
@MainActor
final class ChordDropTests: XCTestCase {
    /// `text` laid out `width` points wide
    private func laidOut(_ text: String, width: CGFloat = 360) -> ChordTextUIView {
        let view = ChordTextUIView()
        view.frame = CGRect(x: 0, y: 0, width: width, height: 400)
        view.setStyledText(text)
        view.layoutIfNeeded()
        return view
    }

    /// The caret shows where the chord goes, so dropping it at a caret goes to the same place
    func testAChordGoesAboveTheNearestCharacter() {
        let view = laidOut("first line\n\nlast")
        let char = EditorFont.charWidth(view.monoFont)
        let row = view.dropTarget(at: .zero).caret.height
        func target(_ column: CGFloat, _ line: CGFloat) -> [Int] {
            let target = view.dropTarget(at: CGPoint(x: column * char, y: (line + 0.5) * row))
            let again = view.dropTarget(at: CGPoint(x: target.caret.midX, y: target.caret.midY))
            XCTAssertEqual(again, target)
            return [target.line, target.column]
        }
        XCTAssertEqual(target(0, 0), [0, 0])
        XCTAssertEqual(target(3.4, 0), [0, 3])
        XCTAssertEqual(target(3.6, 0), [0, 4])
        XCTAssertEqual(target(-2, 0), [0, 0])
        // after the last word
        XCTAssertEqual(target(10, 0), [0, 10])
        XCTAssertEqual(target(13, 0), [0, 13])
        XCTAssertEqual(target(0, 1), [1, 0])
        XCTAssertEqual(target(5, 1), [1, 5])
        XCTAssertEqual(target(2, 2), [2, 2])
        // below the text
        XCTAssertEqual(target(1, 9), [2, 1])
    }

    func testAChordGoesOnAnEmptyLastLineAndTheSecondRowOfALongOne() {
        let empty = laidOut("one\n")
        let row = empty.dropTarget(at: .zero).caret.height
        let last = empty.dropTarget(at: CGPoint(x: 0, y: row * 1.5))
        XCTAssertEqual([last.line, last.column], [1, 0])
        let nothing = laidOut("").dropTarget(at: CGPoint(x: 0, y: 5))
        XCTAssertEqual([nothing.line, nothing.column], [0, 0])

        let wrapped = laidOut("one\naaaa bbbb", width: EditorFont.charWidth(empty.monoFont) * 6.5)
        let second = wrapped.dropTarget(at: CGPoint(x: 0, y: row * 2.5))
        XCTAssertEqual([second.line, second.column], [1, 5])
    }
}

/// Shaking the phone, the three-finger swipe and ⌘Z, which the system sends to the undo manager of the text view
@MainActor
final class EditorUndoManagerTests: XCTestCase {
    func testTheSystemsUndoIsTheEditors() {
        var calls: [String] = []
        let chordText = ChordTextUIView()
        let staffText = ContentTextView()
        let history = EditorUndoRedo(canUndo: true, canRedo: false, undo: { calls.append("undo") }, redo: { calls.append("redo") })
        chordText.editorUndoManager.history = history
        staffText.editorUndoManager.history = history

        for view in [chordText, staffText] as [UITextView] {
            // the text view's own undo steps are ignored
            view.text = "first"
            view.insertText(" line")
            XCTAssertEqual(view.undoManager?.canUndo, true)
            XCTAssertEqual(view.undoManager?.canRedo, false)
            view.undoManager?.undo()
            view.undoManager?.redo()
            XCTAssertEqual(view.text, "first line")
        }
        XCTAssertEqual(calls, ["undo", "redo", "undo", "redo"])
    }
}
