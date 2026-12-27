import SharedStubs
import XCTest

// Ports of shared/src/{commonTest,androidHostTest}/.../data/tab/editor/{TabStaffTest,EditorContentTest,TabMarkupTest}.kt, so the Swift port
// the fake editor runs (SharedStubs/Editor) behaves like the Kotlin editor

final class SanitizeChordNameTests: XCTestCase {
    /// As Kotlin's, which filters the characters "\r" and "\n": Swift counts "\r\n" as one Character
    func testLeavesOutBracesAndLineBreaks() {
        XCTAssertEqual(sanitizeChordName(" A}m{7 "), "Am7")
        XCTAssertEqual(sanitizeChordName("G\r\nsus4"), "Gsus4")
        XCTAssertEqual(sanitizeChordName("{}"), "")
    }
}

final class TabStaffTests: XCTestCase {
    private let staff = [
        "e|-----0-----|",
        "B|---1---1---|",
        "G|--2-----2--|",
    ]

    private func c(_ line: Int, _ column: Int) -> StaffCursor { StaffCursor(line: line, column: column) }

    func testStringNamesComeFromTheTuningHighestFirst() {
        XCTAssertEqual(TabStaff.stringNames(TabTuning.standard.strings), ["e", "B", "G", "D", "A", "E"])
        XCTAssertEqual(TabStaff.stringNames(TabTuning.dropD.strings), ["E", "B", "G", "D", "A", "D"])
        XCTAssertEqual(TabStaff.stringNames(TabTuning.openD.strings), ["d ", "A ", "F#", "D ", "A ", "D "])
        XCTAssertEqual(TabStaff.stringNames(TabTuning.halfStepDown.strings), ["eb", "Bb", "Gb", "Db", "Ab", "Eb"])
    }

    func testStaffsHaveAsManyStringsAsTheTuning() {
        XCTAssertEqual(TabStaff.emptyStaff(TabStaff.stringNames(["E", "A", "D", "G"]), width: 4), ["G|----|", "D|----|", "A|----|", "E|----|"])
        let sevenString = TabStaff.emptyStaff(TabStaff.stringNames(["B", "E", "A", "D", "G", "B", "E"]))
        XCTAssertEqual(sevenString.count, 7)
        XCTAssertTrue(sevenString.allSatisfy { TabStaff.isStringLine($0) })
        let openD = TabStaff.emptyStaff(TabStaff.stringNames(TabTuning.openD.strings))
        XCTAssertEqual(Set(openD.map { TabStaff.firstColumn($0) }).count, 1)
    }

    func testAStaffIsTheRunOfStringLinesAroundALine() {
        let lines = staff + [""] + staff
        XCTAssertEqual(TabStaff.staffOf(lines, 1), 0...2)
        XCTAssertEqual(TabStaff.staffOf(lines, 6), 4...6)
    }

    func testWritingAFretOverwritesADash() {
        let edit = TabStaff.writeFret(staff, c(0, 3), 5)
        XCTAssertEqual(edit.lines[0], "e|-5---0-----|")
        XCTAssertEqual(Array(edit.lines.dropFirst()), Array(staff.dropFirst()))
        XCTAssertEqual(edit.cursor, c(0, 3))
    }

    func testATwoDigitFretTakesTheNextDashWhenItsFree() {
        let edit = TabStaff.writeFret(staff, c(1, 2), 12)
        XCTAssertEqual(edit.lines[1], "B|12-1---1---|")
        XCTAssertEqual(edit.lines[0], staff[0])
    }

    func testATwoDigitFretWidensTheColumnOnEveryStringWhenTheNextCellIsTaken() {
        XCTAssertEqual(TabStaff.writeFret(staff, c(0, 12), 12).lines, ["e|-----0----12|", "B|---1---1----|", "G|--2-----2---|"])
    }

    func testWritingOverATwoDigitFretClearsItsSecondDigit() {
        let twelve = TabStaff.writeFret(staff, c(1, 2), 12).lines
        XCTAssertEqual(TabStaff.writeFret(twelve, c(1, 2), 3).lines[1], "B|3--1---1---|")
        XCTAssertEqual(TabStaff.clear(twelve, c(1, 2)).lines[1], staff[1])
    }

    func testInsertingAndDeletingAColumnKeepsTheStaffAligned() {
        let inserted = TabStaff.insertColumn(staff, c(1, 2)).lines
        XCTAssertEqual(inserted, ["e|------0-----|", "B|----1---1---|", "G|---2-----2--|"])
        XCTAssertEqual(TabStaff.deleteColumn(inserted, c(0, 2)).lines, staff)
    }

    func testABarLineGoesOnEveryString() {
        let edit = TabStaff.addBar(staff, c(0, 7))
        XCTAssertEqual(edit.lines, ["e|-----|0-----|", "B|---1-|--1---|", "G|--2--|---2--|"])
        XCTAssertEqual(edit.cursor, c(0, 8))
    }

    func testTheCursorStaysOnCellsWithNotes() {
        XCTAssertEqual(TabStaff.clamp(staff, c(0, 0)), c(0, 2))
        XCTAssertEqual(TabStaff.clamp(staff, c(5, 40)), c(2, 12))
    }

    func testMovingRightPastTheEndAddsAColumn() {
        let edit = TabStaff.move(staff, c(0, 12), columns: 1)
        XCTAssertEqual(edit.lines, ["e|-----0------|", "B|---1---1----|", "G|--2-----2---|"])
        XCTAssertEqual(edit.cursor, c(0, 13))
    }

    func testMovingBetweenStringsKeepsTheColumn() {
        XCTAssertEqual(TabStaff.move(staff, c(0, 5), columns: 0, strings: 2).cursor, c(2, 5))
    }
}

final class TabMarkupTests: XCTestCase {
    private let sample = """
        Intro: {ch:Bb}-{ch:F}-{ch:Gm}-{ch:F}

        [Chorus]
        [tab]      {ch:Bb}Even if the {ch:F}sun refused to shine
        Even if we {ch:Gm}lived in different {ch:F}times[/tab]
        [tab]{ch:C}{ch:G}Two chords at once and one at the end{ch:Am}[/tab]
        [tab]e|-----0-----|
        B|---1---1---|[/tab]
        Outro: {ch:C}
        """

    private func roundTrip(_ s: String) -> String { TabMarkup.serialize(TabMarkup.parse(s)) }

    func testSerializingIsStable() {
        for content in [sample, "", "no chords at all", "[tab][/tab]", "[tab]unclosed {ch:C chord[/tab]", "[tab]a[/tab]\r\n\r\n[tab]b[/tab]"] {
            let once = roundTrip(content)
            XCTAssertEqual(roundTrip(once), once, content)
        }
    }

    func testChordsPastEndArePadded() {
        let doc = TabDocument(blocks: [EditorBlock(inTab: true, lines: [.chord(ChordLine("ab", chords: [PlacedChord(offset: 5, name: "G")]))])])
        XCTAssertEqual(TabMarkup.serialize(doc), "[tab]ab   {ch:G}[/tab]")
    }

    func testSameOffsetChordsKeepOrder() {
        let doc = TabDocument(blocks: [EditorBlock(inTab: true, lines: [.chord(ChordLine("x", chords: [PlacedChord(offset: 0, name: "C"), PlacedChord(offset: 0, name: "G")]))])])
        XCTAssertEqual(TabMarkup.serialize(doc), "[tab]{ch:C}{ch:G}x[/tab]")
    }

    func testLyricLinesGetTheirOwnTabBlock() {
        XCTAssertEqual(
            roundTrip("[tab]{ch:Bb}Even if the {ch:F}sun refused to shine\nEven if we {ch:Gm}lived[/tab]"),
            "[tab]{ch:Bb}Even if the {ch:F}sun refused to shine[/tab]\n[tab]Even if we {ch:Gm}lived[/tab]"
        )
    }

    func testBlankLineBetweenLyricLinesIsKeptAsAGap() {
        XCTAssertEqual(
            roundTrip("[tab]{ch:Bb}Even if the {ch:F}sun refused to shine\n\n\nEven if we {ch:Gm}lived[/tab]"),
            "[tab]{ch:Bb}Even if the {ch:F}sun refused to shine[/tab]\n\n[tab]Even if we {ch:Gm}lived[/tab]"
        )
    }

    func testVersesSeparatedByBlankLinesSurviveEditing() {
        let content = "Words by someone\r\n\r\n[tab]{ch:A}Rock of Ages,[/tab]\r\n[tab]let me {ch:E}hide[/tab]\r\n\r\n[tab]{ch:A}Not the labors[/tab]\r\n\r\nOutro"
        XCTAssertEqual(roundTrip(content), "Words by someone\n\n[tab]{ch:A}Rock of Ages,[/tab]\n[tab]let me {ch:E}hide[/tab]\n\n[tab]{ch:A}Not the labors[/tab]\n\nOutro")
    }

    func testBlankLinesAtTheStartAndEndAreDropped() {
        XCTAssertEqual(roundTrip("\n\n[tab]a[/tab]\n\n"), "[tab]a[/tab]")
    }

    func testChordLineStaysWithTheLyricsBelowIt() {
        XCTAssertEqual(
            roundTrip("[tab]{ch:Bb}       {ch:F}\nEven if the sun refused to shine\nEven if we lived[/tab]"),
            "[tab]{ch:Bb}       {ch:F}\nEven if the sun refused to shine[/tab]\n[tab]Even if we lived[/tab]"
        )
    }

    func testTablatureStaysInOneBlock() {
        XCTAssertEqual(
            roundTrip("[tab][Solo]\ne|-----0-----|\nB|---1---1---|\n\ne|-----3-----|\nB|-----3-----|\nlyrics {ch:C}after[/tab]"),
            "[tab][Solo][/tab]\n[tab]e|-----0-----|\nB|---1---1---|\n\ne|-----3-----|\nB|-----3-----|[/tab]\n[tab]lyrics {ch:C}after[/tab]"
        )
    }

    func testEmptyDocumentSerializesToEmpty() {
        XCTAssertEqual(TabMarkup.serialize(.empty()), "")
        XCTAssertEqual(TabMarkup.parse("   "), .empty())
    }

    func testSectionHeaderDetection() {
        XCTAssertTrue(ChordLine("[Chorus]").isSectionHeader)
        XCTAssertFalse(ChordLine("Chorus").isSectionHeader)
        XCTAssertFalse(ChordLine("[Chorus]", chords: [PlacedChord(offset: 0, name: "C")]).isSectionHeader)
    }
}

final class EditorContentTests: XCTestCase {
    private func markupOf(_ content: EditorContent) -> String { TabMarkup.serialize(content.toDocument()) }
    private func content(_ lines: String...) -> EditorContent { .fromMarkup("[tab]" + lines.joined(separator: "\n") + "[/tab]") }
    private func chords(_ content: EditorContent, _ line: Int) -> [PlacedChord] { content.lines[line].line.chordLine?.chords ?? [] }
    private func p(_ offset: Int, _ name: String) -> PlacedChord { PlacedChord(offset: offset, name: name) }

    func testConvertingToTheEditorAndBackGivesTheSameMarkup() {
        for markup in ["", "no chords at all", "[tab]unclosed {ch:C chord[/tab]", "[tab]a[/tab]\n\n[tab]b[/tab]"] {
            XCTAssertEqual(markupOf(.fromMarkup(markup)), TabMarkup.serialize(TabMarkup.parse(markup)), markup)
        }
    }

    func testEmptyLinesBetweenStavesBelongToTheStaff() {
        let c = content("e|--0--|", "B|--1--|", "", "e|--3--|", "B|--3--|")
        XCTAssertEqual(c.sections.map(\.kind), [.staff, .text])
        XCTAssertEqual(c.sections.first, EditorSection(kind: .staff, start: 0, end: 5))
    }

    func testAStaffAtTheEndLeavesAnEmptySectionToTypeIn() {
        let c = content("lyrics", "e|--0--|", "B|--1--|")
        XCTAssertEqual(c.sections.last, EditorSection(kind: .text, start: 3, end: 3))
        let typed = c.editSection(2, "and more")
        XCTAssertEqual(typed.lines.last?.line.text, "and more")
        XCTAssertEqual(typed.sections.map(\.kind), [.text, .staff, .text])
    }

    func testPositionsAndOffsetsConvert() {
        let c = content("one", "two", "three")
        let section = c.sections[0]
        XCTAssertEqual(c.positionIn(section, 6), DocPosition(line: 1, column: 2))
        XCTAssertEqual(c.offsetIn(section, DocPosition(line: 1, column: 2)), 6)
    }

    func testTypingBeforeAChordMovesIt() {
        XCTAssertEqual(chords(content("hello {ch:G}world").editSection(0, "hello big world"), 0), [p(10, "G")])
    }

    func testTypingAtTheEndPutsTheTextUnderATrailingChord() {
        XCTAssertEqual(chords(content("Even if the {ch:F}").editSection(0, "Even if the s"), 0), [p(12, "F")])
    }

    func testDeletingTheLetterUnderAChordMovesItToTheEditStart() {
        XCTAssertEqual(chords(content("abc{ch:G}de{ch:D}f").editSection(0, "abf"), 0), [p(2, "G"), p(2, "D")])
    }

    func testReturnInTheMiddleOfALineTakesTheChordsAfterIt() {
        let edited = content("{ch:C}Today is {ch:G}gonna be").editSection(0, "Today is \ngonna be")
        XCTAssertEqual(chords(edited, 0), [p(0, "C")])
        XCTAssertEqual(chords(edited, 1), [p(0, "G")])
        XCTAssertEqual(markupOf(edited), "[tab]{ch:C}Today is [/tab]\n[tab]{ch:G}gonna be[/tab]")
    }

    func testPastingSeveralLinesKeepsTheChordsAroundThem() {
        let edited = content("{ch:C}one {ch:G}two").editSection(0, "one pasted\nlines\nhere two")
        XCTAssertEqual(edited.lines.map(\.line.text), ["one pasted", "lines", "here two"])
        XCTAssertEqual(chords(edited, 0), [p(0, "C")])
        XCTAssertEqual(chords(edited, 2), [p(5, "G")])
    }

    func testDeletingAcrossLinesDropsTheChordsInBetween() {
        let edited = content("{ch:C}one {ch:D}x", "{ch:E}middle", "y {ch:G}two").editSection(0, "one two")
        XCTAssertEqual(edited.lines.map(\.line.text), ["one two"])
        XCTAssertEqual(chords(edited, 0), [p(0, "C"), p(4, "G")])
    }

    func testNewLinesJoinTheBlockOfTheLineTheyWereTypedOn() {
        let edited = EditorContent.fromMarkup("Intro: {ch:C}\n[tab]{ch:G}lyrics[/tab]").editSection(0, "Intro: \nnotes\nlyrics")
        XCTAssertEqual(markupOf(edited), "Intro: {ch:C}\n[tab]notes[/tab]\n[tab]{ch:G}lyrics[/tab]")
    }

    func testDeletingAHeadingKeepsTheChordsAboveTheLyricUnderIt() {
        let song = EditorContent.fromMarkup("[tab]{ch:C}one[/tab]\n\n[Verse 2]\n[tab]{ch:G}two[/tab]")
        XCTAssertEqual(markupOf(song.editSection(0, "one\n\ntwo")), "[tab]{ch:C}one[/tab]\n\n[tab]{ch:G}two[/tab]")
    }

    func testALineTypedAtTheEndOfAVerseGetsItsChordsAbove() {
        let song = EditorContent.fromMarkup("[tab]{ch:C}one[/tab]\n\n[Verse 2]\n[tab]{ch:G}two[/tab]")
        let typed = song.editSection(0, "one\n\n\n[Verse 2]\ntwo").editSection(0, "one\nnew words\n\n[Verse 2]\ntwo")
        XCTAssertEqual(
            markupOf(typed.addChord(line: 1, column: 4, name: "Am")),
            "[tab]{ch:C}one[/tab]\n[tab]new {ch:Am}words[/tab]\n\n[Verse 2]\n[tab]{ch:G}two[/tab]"
        )
    }

    func testCuttingAndPastingBringsTheChordsBack() {
        let c = content("{ch:C}one {ch:G}two {ch:D}three")
        let selection = DocSelection(start: DocPosition(line: 0, column: 4), end: DocPosition(line: 0, column: 8))
        guard let copied = c.copyText(selection) else { return XCTFail("nothing copied") }
        let cut = c.editSection(0, "one three", clip: ClipState(copied: copied, selection: selection, cursor: 4))
        XCTAssertEqual(markupOf(cut), "[tab]{ch:C}one {ch:D}three[/tab]")
        let cursor = DocSelection(start: DocPosition(line: 0, column: 4))
        let pasted = cut.editSection(0, "one two three", clip: ClipState(copied: copied, selection: cursor, cursor: 8))
        XCTAssertEqual(markupOf(pasted), markupOf(c))
    }

    func testTablatureTypedOutsideATabBlockMovesIntoOne() {
        XCTAssertEqual(markupOf(EditorContent.fromMarkup("Intro notes").editSection(0, "Intro notes\ne|--0--|")), "Intro notes\n[tab]e|--0--|[/tab]")
    }

    func testAStaffLineEditedIntoTextGoesBackToText() {
        let edited = content("e|--0--|", "lyrics").editSection(0, "e is a letter")
        XCTAssertEqual(edited.sections.map(\.kind), [.text])
        XCTAssertEqual(edited.lines[0].line, .chord(ChordLine("e is a letter")))
    }

    func testInsertingAStaffPutsItBelowTheLine() {
        let (inserted, cursor) = content("one", "two").insertStaff(line: 0, staff: TabStaff.emptyStaff(TabStaff.stringNames(TabTuning.standard.strings)))
        XCTAssertEqual(inserted.sections.map(\.kind), [.text, .staff, .text])
        XCTAssertEqual(cursor, DocPosition(line: 1, column: 0))
        XCTAssertEqual(inserted.lines.last?.line.text, "two")
    }

    func testInsertingAStaffFromInsideAnotherPutsItBelowThatStaff() {
        let (inserted, cursor) = content("e|--0--|", "B|--1--|").insertStaff(line: 0, staff: ["e|---|", "B|---|"])
        XCTAssertEqual(inserted.lines.map(\.line.text), ["e|--0--|", "B|--1--|", "", "e|---|", "B|---|"])
        XCTAssertEqual(cursor, DocPosition(line: 3, column: 0))
    }

    func testAddMoveRenameAndRemoveAChord() {
        var c = content("abc")
        c = c.addChord(line: 0, column: 1, name: " {G} ")
        XCTAssertEqual(chords(c, 0), [p(1, "G")])
        c = c.moveChord(line: 0, chordIndex: 0, delta: -5)
        XCTAssertEqual(chords(c, 0), [p(0, "G")])
        c = c.renameChord(line: 0, chordIndex: 0, name: "Am")
        XCTAssertEqual(c.usedChords, ["Am"])
        c = c.removeChord(line: 0, chordIndex: 0)
        XCTAssertEqual(chords(c, 0), [])
    }

    func testMovingAChordOntoAnotherPushesItAlong() {
        var c = content("abcdefg")
        for (column, name) in [(1, "A"), (2, "B"), (3, "C"), (6, "D")] { c = c.addChord(line: 0, column: column, name: name) }
        c = c.moveChord(line: 0, chordIndex: 0, delta: 1)
        XCTAssertEqual(chords(c, 0), [p(2, "A"), p(3, "B"), p(4, "C"), p(6, "D")])
    }

    func testMovingAChordLeftOntoAnotherPushesItLeft() {
        var c = content("abcdefg")
        for (column, name) in [(1, "A"), (2, "B"), (3, "C")] { c = c.addChord(line: 0, column: column, name: name) }
        c = c.moveChord(line: 0, chordIndex: 2, delta: -1)
        XCTAssertEqual(chords(c, 0), [p(0, "A"), p(1, "B"), p(2, "C")])
    }

    func testAChordCannotPushAnotherPastTheStartOfTheLine() {
        var c = content("abcdefg")
        for (column, name) in [(0, "A"), (1, "B")] { c = c.addChord(line: 0, column: column, name: name) }
        let before = chords(c, 0)
        c = c.moveChord(line: 0, chordIndex: 1, delta: -1)
        XCTAssertEqual(chords(c, 0), before)
    }

    func testAHeadingOnAnEmptyLineReplacesIt() {
        let (edited, cursor) = content("one", "", "two").insertSectionHeader(line: 1, name: "Chorus")
        XCTAssertEqual(edited.lines.map(\.line.text), ["one", "[Chorus]", "", "two"])
        XCTAssertEqual(cursor, DocPosition(line: 2, column: 0))
    }

    func testAHeadingOnALineWithTextGoesBelowIt() {
        let (edited, cursor) = content("one").insertSectionHeader(line: 0, name: "Verse")
        XCTAssertEqual(edited.lines.map(\.line.text), ["one", "[Verse]", ""])
        XCTAssertEqual(cursor, DocPosition(line: 2, column: 0))
    }
}

final class VisualEditorViewModelTests: XCTestCase {
    func testTablatureAsksForATuningThenOpensTheFretPad() {
        var now: TimeInterval = 100
        let vm = FakeCreateTabViewModel(store: FakeStore(), songId: "song-new", clock: { now })
        vm.sectionTextChanged(sectionIndex: 0, text: "lyrics", selection: TextSelection(6, 6), composition: nil)
        vm.insertTablature()
        XCTAssertTrue(vm.state.askForTuning)
        vm.tuningUpdated(tuning: .standard)
        XCTAssertTrue(vm.state.editor.fretPadOpen)
        XCTAssertEqual(vm.state.editor.content.sections.map(\.kind), [.text, .staff, .text])

        // two digits tapped quickly write one fret; a pause writes them separately
        vm.fretPadKey(key: .digit(1))
        vm.fretPadKey(key: .digit(2))
        XCTAssertTrue(vm.state.content.contains("e|12"), vm.state.content)
        vm.fretPadKey(key: .right)
        vm.fretPadKey(key: .right)
        vm.fretPadKey(key: .right)
        vm.fretPadKey(key: .digit(1))
        now += 5
        vm.fretPadKey(key: .digit(3))
        XCTAssertTrue(vm.state.content.contains("e|12-3"), vm.state.content)

        vm.closeFretPad()
        XCTAssertFalse(vm.state.editor.fretPadOpen)
    }

    func testChordsAndHeadingsGoInAtTheCursor() {
        let vm = FakeCreateTabViewModel(store: FakeStore(), songId: "song-new")
        vm.sectionTextChanged(sectionIndex: 0, text: "Hello world", selection: TextSelection(6, 6), composition: nil)
        vm.addChordAtCursor(name: "G")
        XCTAssertEqual(vm.state.content, "[tab]Hello {ch:G}world[/tab]")
        vm.insertSectionHeader(name: "Chorus")
        XCTAssertEqual(vm.state.editor.content.lines.map(\.line.text), ["Hello world", "[Chorus]", ""])
        XCTAssertEqual(vm.state.editor.selection?.start, DocPosition(line: 2, column: 0))
    }

    func testTypingKeepsTheRevisionButEditorChangesRaiseIt() {
        let vm = FakeCreateTabViewModel(store: FakeStore(), songId: "song-new")
        let before = vm.state.editor.revision
        vm.sectionTextChanged(sectionIndex: 0, text: "Hello", selection: TextSelection(5), composition: TextSelection(0, 5))
        XCTAssertEqual(vm.state.editor.revision, before)
        XCTAssertEqual(vm.state.editor.composition, TextSelection(0, 5))
        vm.insertSectionHeader(name: "Verse")
        XCTAssertGreaterThan(vm.state.editor.revision, before)
        XCTAssertNil(vm.state.editor.composition)
    }

    func testChordsCopiedInOneEditorArePastedInAnother() {
        let store = FakeStore()
        let from = FakeCreateTabViewModel(store: store, songId: "song-new")
        from.sectionTextChanged(sectionIndex: 0, text: "Hello world", selection: TextSelection(6, 6), composition: nil)
        from.addChordAtCursor(name: "G")
        from.sectionTextChanged(sectionIndex: 0, text: "Hello world", selection: TextSelection(0, 11), composition: nil)
        from.textCopied()

        let to = FakeCreateTabViewModel(store: store, songId: "song-new")
        to.sectionTextChanged(sectionIndex: 0, text: "Hello world", selection: TextSelection(11), composition: nil)
        XCTAssertEqual(to.state.content, "[tab]Hello {ch:G}world[/tab]")
    }
}

/// Undo and redo in the visual editor; the fake editor's history is a port of `EditorHistory.kt`
final class EditorUndoTests: XCTestCase {
    private func editor(clock: @escaping () -> TimeInterval = { 0 }) -> FakeCreateTabViewModel {
        FakeCreateTabViewModel(store: FakeStore(), songId: "song-new", clock: clock)
    }

    /// Types `text` a letter at a time at the end of `before`
    private func type(_ text: String, after before: String = "", in vm: FakeCreateTabViewModel) {
        var typed = before
        for letter in text {
            typed.append(letter)
            vm.sectionTextChanged(sectionIndex: 0, text: typed, selection: TextSelection(typed.utf16.count), composition: nil)
        }
    }

    private func text(_ vm: FakeCreateTabViewModel) -> String { vm.state.editor.content.lines.map(\.line.text).joined(separator: "\n") }

    func testTypingIsUndoneAWordAtATime() {
        let vm = editor()
        XCTAssertFalse(vm.state.editor.canUndo)
        type("Today is\ngonna", in: vm)
        var undone: [String] = []
        while vm.state.editor.canUndo {
            vm.undo()
            undone.append(text(vm))
        }
        XCTAssertEqual(undone, ["Today is\n", "Today is", "Today ", ""])
        vm.redo()
        XCTAssertEqual(text(vm), "Today ")
        XCTAssertTrue(vm.state.editor.canRedo)
        type("w", after: "Today ", in: vm)
        XCTAssertFalse(vm.state.editor.canRedo)
    }

    func testAWordCorrectedWhileComposingIsOneStep() {
        let vm = editor()
        for word in ["t", "te", "teh", "the"] {
            vm.sectionTextChanged(sectionIndex: 0, text: word, selection: TextSelection(word.count), composition: TextSelection(0, word.count))
        }
        vm.undo()
        XCTAssertEqual(text(vm), "")
        XCTAssertFalse(vm.state.editor.canUndo)
    }

    func testDeletingTheLetterUnderTheSelectedChordDeletesTheChord() {
        let vm = editor()
        type("Today is", in: vm)
        func moveCursor(to offset: Int) { vm.sectionTextChanged(sectionIndex: 0, text: "Today is", selection: TextSelection(offset), composition: nil) }
        moveCursor(to: 6)
        vm.addChordAtCursor(name: "G")
        XCTAssertNil(vm.state.editor.selectedChord)
        moveCursor(to: 0)
        moveCursor(to: 6)
        XCTAssertEqual(vm.state.editor.selectedChord, ChordPlace(line: 0, chordIndex: 0))
        vm.moveChord(line: 0, chordIndex: 0, delta: 1)
        XCTAssertEqual(vm.state.editor.selection?.start, DocPosition(line: 0, column: 7))
        vm.moveChord(line: 0, chordIndex: 0, delta: -1)

        moveCursor(to: 7)
        vm.sectionTextChanged(sectionIndex: 0, text: "Today s", selection: TextSelection(6), composition: nil)
        XCTAssertEqual(vm.state.content, "[tab]Today s[/tab]")
        XCTAssertNil(vm.state.editor.selectedChord)
    }

    func testChordsAndStavesAreUndone() {
        let vm = editor()
        vm.tuningUpdated(tuning: .standard)
        type("Hello", in: vm)
        vm.addChordAtCursor(name: "G")
        let withChord = vm.state.content
        vm.insertTablature()
        let withStaff = vm.state.content
        vm.fretPadKey(key: .digit(1))
        vm.fretPadKey(key: .digit(2))

        // both digits of the fret at once, with the fret pad still open
        vm.undo()
        XCTAssertEqual(vm.state.content, withStaff)
        XCTAssertTrue(vm.state.editor.fretPadOpen)
        let revision = vm.state.editor.revision
        vm.undo()
        XCTAssertEqual(vm.state.content, withChord)
        XCTAssertFalse(vm.state.editor.fretPadOpen)
        XCTAssertGreaterThan(vm.state.editor.revision, revision)
        vm.undo()
        XCTAssertEqual(vm.state.content, "[tab]Hello[/tab]")
    }

    func testUndoingADeletedStaffTakesItsMessageAway() throws {
        let vm = editor()
        vm.tuningUpdated(tuning: .standard)
        vm.insertTablature()
        let before = vm.state.content
        vm.deleteStaff(sectionIndex: try XCTUnwrap(vm.state.editor.content.sections.firstIndex { $0.kind == .staff }))
        XCTAssertNotNil(vm.state.userMessage)
        vm.undo()
        XCTAssertNil(vm.state.userMessage)
        vm.onUserMessageAction(action: .undoDelete)
        XCTAssertEqual(vm.state.content, before)
    }
}
