import Shared
import SharedStubs
import XCTest
@testable import TabsLite

/// The create tab screen's Swift parts that have to agree with the Kotlin `CreateTabViewModel` they drive
final class CreateTabKotlinAgreementTests: XCTestCase {
    /// Documents with text, staves, gaps between staves, and text after a staff
    private let documents = [
        "",
        "Just a line",
        "[Verse]\n{ch:G}Amazing {ch:C}grace\n\n[Chorus]\nHow sweet",
        "[tab]e|---0---|\nB|---1---|[/tab]",
        "Intro\n[tab]e|---0---|\nB|---1---|\n\ne|---2---|\nB|---3---|[/tab]\nAfter the staves",
        "[tab]e|-0-|\nB|-1-|[/tab]\n\n\nSome words\n[tab]G|-2-|\nD|-2-|[/tab]",
        "[tab]{ch:Am}Words under a chord[/tab]\ne|--0--|\nB|--1--|",
    ]

    /// `sectionTextChanged(sectionIndex:)` sends the indices of the sections Swift built (from the lines the adapter
    /// converted) to Kotlin, so both have to split a document into the same sections
    func testSwiftBuildsTheSectionsKotlinDoes() {
        for markup in documents {
            let kotlin = Shared.EditorContent.companion.fromMarkup(content: markup)
            let swift = SharedStubs.EditorContent(kotlin)
            let expected = kotlin.sections.map { section in
                SharedStubs.EditorSection(kind: section.kind == .staff ? .staff : .text, start: Int(section.start), end: Int(section.end))
            }
            XCTAssertEqual(swift.sections, expected, markup)
        }
    }

    /// The chord menu stays open after moving a chord unless that re-sorts the line's chords, which it works out
    /// as `EditorContent.moveChord` does
    func testAMovedChordEndsUpWhereKotlinPutsIt() {
        for markup in ["{ch:G}A{ch:C}m{ch:D}azing", "{ch:G}Amaz{ch:C}ing g{ch:D}race", "{ch:Em}A{ch:G}mazing"] {
            let kotlin = Shared.EditorContent.companion.fromMarkup(content: markup)
            let swift = SharedStubs.EditorContent(kotlin)
            let marks = ChordMark.marks(swift, swift.sections[0])
            XCTAssertFalse(marks.isEmpty, markup)
            for mark in marks {
                let offsets = marks.filter { $0.line == mark.line }.sorted { $0.chordIndex < $1.chordIndex }.map(\.offset)
                for delta in [-3, -1, 1, 2, 5] {
                    let moved = kotlin.moveChord(line: Int32(mark.line), chordIndex: Int32(mark.chordIndex), delta: Int32(delta))
                    let names = ((moved.lines[mark.line].line as? Shared.ChordLine)?.chords ?? []).map(\.name)
                    XCTAssertEqual(
                        ChordMark.indexAfterMove(offsets: offsets, chordIndex: mark.chordIndex, delta: delta),
                        names.firstIndex(of: mark.name),
                        "\(markup): \(mark.name) by \(delta)"
                    )
                }
            }
        }
    }

    /// The fake ViewModel selects and deletes the chords Kotlin's does
    func testTheChordAtTheCursorIsKotlins() {
        for markup in ["{ch:G}A{ch:C}m {ch:D}azing", "Am{ch:G} azing{ch:C}", "{ch:Em}\u{1F3B8}a"] {
            let kotlin = Shared.EditorContent.companion.fromMarkup(content: markup)
            let swift = SharedStubs.EditorContent(kotlin)
            let text = swift.textOf(swift.sections[0])
            for column in 0...text.utf16.count {
                let expected = kotlin.chordAt(cursor: Shared.DocPosition(line: 0, column: Int32(column)))
                let chord = swift.chordAt(SharedStubs.DocPosition(line: 0, column: column))
                XCTAssertEqual(chord?.chordIndex, expected.map { Int($0.chordIndex) }, "\(markup) at \(column)")
            }
        }
    }

    func testTheCapoRangeIsKotlins() {
        let range = Shared.CreateTabViewModel.companion.CAPO_RANGE
        XCTAssertEqual(SharedStubs.CreateTabUiState.capoRange, Int(range.first)...Int(range.last))
    }
}

/// `ChordMark`'s offsets and where a moved chord goes, without the Kotlin side
final class ChordMarkTests: XCTestCase {
    func testMarksKnowTheirColumnPastTheEndOfTheLine() {
        let content = SharedStubs.EditorContent(lines: [
            SharedStubs.DocLine(
                line: .chord(SharedStubs.ChordLine("Hi", chords: [SharedStubs.PlacedChord(offset: 0, name: "G"), SharedStubs.PlacedChord(offset: 5, name: "C")])),
                origin: SharedStubs.LineOrigin(block: 0, inTab: false)
            ),
        ])
        let marks = ChordMark.marks(content, content.sections[0])
        XCTAssertEqual(marks.map(\.offset), [0, 5])
        XCTAssertEqual(marks.map(\.anchor), [0, 2])
        XCTAssertEqual(marks.map(\.extraColumns), [0, 3])
    }

    func testMovingAChordPastAnotherChangesItsIndex() {
        XCTAssertEqual(ChordMark.indexAfterMove(offsets: [0, 4, 8], chordIndex: 0, delta: 1), 0)
        // pushes the chords it lands on along, so it keeps its place among them
        XCTAssertEqual(ChordMark.indexAfterMove(offsets: [0, 4, 8], chordIndex: 0, delta: 5), 0)
        // a chord that would be pushed before column 0 stops the move
        XCTAssertEqual(ChordMark.indexAfterMove(offsets: [0, 4, 8], chordIndex: 2, delta: -9), 2)
        XCTAssertEqual(ChordMark.indexAfterMove(offsets: [1, 4, 8], chordIndex: 2, delta: -8), 2)
        XCTAssertEqual(ChordMark.indexAfterMove(offsets: [1, 4, 8], chordIndex: 2, delta: -2), 2)
        // onto another chord's column: it pushes that chord on
        XCTAssertEqual(ChordMark.indexAfterMove(offsets: [0, 1], chordIndex: 0, delta: 1), 0)
        XCTAssertEqual(ChordMark.indexAfterMove(offsets: [0, 1], chordIndex: 1, delta: -1), 1)
        // never before the start of the line
        XCTAssertEqual(ChordMark.indexAfterMove(offsets: [0, 1], chordIndex: 0, delta: -1), 0)
    }
}

/// The fake ViewModel's private tabs and editing the user's own tab, as the Kotlin ViewModel does them
final class FakeCreateTabTests: XCTestCase {
    private func ready(_ create: FakeCreateTabViewModel) {
        create.difficultyUpdated(difficulty: .novice)
        create.tuningUpdated(tuning: .standard)
        create.versionDescriptionUpdated(versionDescription: "With the solo")
    }

    func testANewVersionNeedsADescription() {
        let version = FakeCreateTabViewModel(store: FakeStore(), songId: "song-amazing-grace", tabId: "sample-amazing-grace")
        ready(version)
        XCTAssertTrue(version.state.canSubmit)
        version.versionDescriptionUpdated(versionDescription: " ")
        XCTAssertEqual(version.state.problems, [.noDescription])
    }

    func testTablatureCanBeForAnyInstrument() {
        for kind in SharedStubs.NewTabKind.allCases where kind.isTabs {
            let create = FakeCreateTabViewModel(store: FakeStore(), songId: "song-amazing-grace")
            create.kindUpdated(kind: kind)
            XCTAssertEqual(create.state.tunings, kind.tunings)
            XCTAssertNil(create.state.tuning)
            XCTAssertEqual(SharedStubs.NewTabKind.of(kind.type, instrumentId: kind.instrumentId), kind)
        }
        XCTAssertEqual(SharedStubs.TabStaff.stringNames(SharedStubs.TabTuning.banjoOpenG.strings), ["d", "B", "G", "D", "g"])
    }

    func testAStaffsTuningChangesTheWholeTab() {
        let create = FakeCreateTabViewModel(store: FakeStore(), songId: "song-amazing-grace")
        create.tuningUpdated(tuning: .standard)
        create.insertTablature()
        let staff = create.state.editor.content.sections.firstIndex { $0.kind == .staff } ?? 0
        create.changeStaffTuning(sectionIndex: staff, kind: .bassTabs, tuning: .bassDropD, wholeTab: true)
        XCTAssertEqual(create.state.kind, .bassTabs)
        XCTAssertEqual(create.state.tuning, .bassDropD)
        XCTAssertEqual(create.state.editor.content.lines.map(\.line.text).filter { TabStaff.isStringLine($0) }.map { $0.prefix(1) }, ["G", "D", "A", "D"])
    }

    func testANewTabIsKeptPrivateUnlessTheUserSubmitsItForReview() throws {
        let store = FakeStore()
        let kept = FakeCreateTabViewModel(store: store, songId: "song-amazing-grace", tabId: "sample-amazing-grace")
        ready(kept)
        XCTAssertTrue(kept.state.keepPrivate)
        kept.submitTab()
        XCTAssertEqual(kept.state.submissionStatus, .success)
        XCTAssertEqual(store.tabs[try XCTUnwrap(kept.state.createdTabId)]?.status, "private")

        let submitted = FakeCreateTabViewModel(store: store, songId: "song-amazing-grace", tabId: "sample-amazing-grace")
        ready(submitted)
        submitted.keepPrivateUpdated(keepPrivate: false)
        XCTAssertFalse(submitted.state.keepPrivate)
        submitted.submitTab()
        XCTAssertEqual(store.tabs[try XCTUnwrap(submitted.state.createdTabId)]?.status, "pending")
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

    func testTheLatestVersionReplacesADraftOfAChangedTab() {
        let store = FakeStore()
        store.addDrafts()
        store.tabsChangedSinceDrafts = true
        let edit = FakeCreateTabViewModel(store: store, songId: "song-amazing-grace", editTabId: "sample-amazing-grace", draft: "fix:sample-amazing-grace")
        XCTAssertTrue(edit.state.tabChangedSinceDraft)
        XCTAssertFalse(edit.state.problems.contains(.nothingChanged))
        let revision = edit.state.detailsRevision
        edit.loadLatestVersion()
        XCTAssertFalse(edit.state.tabChangedSinceDraft)
        XCTAssertFalse(edit.state.isSavedDraft)
        XCTAssertTrue(edit.state.problems.contains(.nothingChanged))
        XCTAssertGreaterThan(edit.state.detailsRevision, revision)
    }

    func testSongDetailsThatFailedToLoadAreTriedAgain() {
        let store = FakeStore()
        store.songLoadFails = true
        let version = FakeCreateTabViewModel(store: store, songId: "song-amazing-grace", tabId: "sample-amazing-grace")
        XCTAssertTrue(version.state.songLoadFailed)
        XCTAssertTrue(version.state.problems.contains(.songNotLoaded))
        version.retrySongDetails()
        XCTAssertFalse(version.state.songLoadFailed)
        XCTAssertFalse(version.state.problems.contains(.songNotLoaded))
        XCTAssertEqual(version.state.songName, "Amazing Grace")
    }

    func testTheUsersOwnTabIsChangedInPlace() {
        let store = FakeStore()
        let edit = FakeCreateTabViewModel(store: store, songId: "song-amazing-grace", editTabId: "sample-amazing-grace", editOwn: true)
        ready(edit)
        XCTAssertEqual(edit.state.mode, .editOwn)
        XCTAssertTrue(edit.state.problems.contains(.nothingChanged))
        let tabCount = store.tabs.count
        edit.insertSectionHeader(name: "Changed")
        edit.submitTab()
        XCTAssertEqual(edit.state.submissionStatus, .success)
        XCTAssertEqual(store.tabs["sample-amazing-grace"]?.content.contains("[Changed]"), true)
        XCTAssertEqual(store.tabs.count, tabCount)
    }
}

/// Touching the chords of the visual tab editor
@MainActor
final class ChordTextTouchTests: XCTestCase {
    /// A tap moves the cursor to the letter under the chord, and the chord's menu is left for holding it
    func testTappingAChordMovesTheCursorToItsLetter() throws {
        let content = EditorContent.fromMarkup("[Verse]\nfirst {ch:Am}line")
        let section = content.sections[0]
        let view = ChordTextUIView()
        view.setStyledText(content.textOf(section))
        view.setMarks(ChordMark.marks(content, section)) { _ in UIMenu(children: []) }

        let button = try XCTUnwrap(view.subviews.compactMap { $0 as? UIButton }.first)
        XCTAssertFalse(button.showsMenuAsPrimaryAction)
        XCTAssertNotNil(button.menu)
        var selected: ChordMark?
        view.onSelectChord = { selected = $0 }
        button.sendActions(for: .touchUpInside)

        XCTAssertEqual(view.selectedRange, NSRange(location: 14, length: 0))
        XCTAssertEqual(selected?.name, "Am")
    }

    /// A touch just beside a chord can hold it, unless text is selected, whose handles may be there
    func testAChordIsHeldFromJustBesideIt() throws {
        let content = EditorContent.fromMarkup("[Verse]\nfirst {ch:Am}line that goes on")
        let section = content.sections[0]
        let view = ChordTextUIView()
        view.frame = CGRect(x: 0, y: 0, width: 360, height: 200)
        view.setStyledText(content.textOf(section))
        view.setMarks(ChordMark.marks(content, section)) { _ in UIMenu(children: []) }
        view.layoutIfNeeded()

        let button = try XCTUnwrap(view.subviews.compactMap { $0 as? ChordButton }.first)
        let beside = CGPoint(x: button.frame.maxX + 15, y: button.frame.midY)
        XCTAssertIdentical(view.hitTest(beside, with: nil), button)
        XCTAssertNotIdentical(view.hitTest(CGPoint(x: button.frame.maxX + 40, y: button.frame.midY), with: nil), button)
        view.selectedRange = NSRange(location: 0, length: 5)
        XCTAssertNotIdentical(view.hitTest(beside, with: nil), button)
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
