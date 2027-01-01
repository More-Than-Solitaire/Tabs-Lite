import PDFKit
import SharedStubs
import XCTest
@testable import TabsLite

final class TabLineLayoutTests: XCTestCase {
    func testLinesPlaceChordsByColumn() {
        let block = TabContentBlock(
            text: "          \ne|--0--|",
            spans: [TabSpan(start: 3, end: 4, kind: .chord(name: "Am", inline: false)), TabSpan(start: 9, end: 10, kind: .chord(name: "G", inline: false))],
            tab: true
        )
        let lines = TabLineLayout.lines(block)
        XCTAssertEqual(lines.count, 2)
        XCTAssertEqual(lines[0].chords, [ChordPlacement(column: 3, name: "Am"), ChordPlacement(column: 9, name: "G")])
        XCTAssertEqual(lines[1].text, "e|--0--|")
    }

    func testColumnsCountCharactersNotUTF16Units() {
        // the emoji takes two UTF-16 units but one column
        let block = TabContentBlock(text: "🎸 ab", spans: [TabSpan(start: 4, end: 5, kind: .chord(name: "D", inline: false))], tab: true)
        XCTAssertEqual(TabLineLayout.lines(block)[0].chords, [ChordPlacement(column: 3, name: "D")])
    }

    /// Following chords scrolls to the line holding the chord being played, which `lines` puts it on
    func testLineIndexIsTheLineLinesPutsTheChordOn() {
        let text = "🎸 Am\nwords\r\n  G here\n"
        let block = TabContentBlock(text: text, spans: [TabSpan(start: 15, end: 16, kind: .chord(name: "G", inline: false))], tab: true)
        XCTAssertEqual(TabLineLayout.lines(block)[2].chords.map(\.name), ["G"])
        XCTAssertEqual(TabLineLayout.lineIndex(ofOffset: 15, in: text), 2)
        XCTAssertEqual(TabLineLayout.lineIndex(ofOffset: 0, in: text), 0)
        XCTAssertEqual(TabLineLayout.lineIndex(ofOffset: 3, in: text), 0)
        XCTAssertEqual(TabLineLayout.lineIndex(ofOffset: 6, in: text), 1)
    }

    func testChordRowKeepsNamesApart() {
        let row = TabLineLayout.chordRow([ChordPlacement(column: 0, name: "Cmaj7"), ChordPlacement(column: 2, name: "G")])
        XCTAssertEqual(row, [ChordPlacement(column: 0, name: "Cmaj7"), ChordPlacement(column: 6, name: "G")])
        XCTAssertEqual(TabLineLayout.chordRowText([ChordPlacement(column: 2, name: "Am"), ChordPlacement(column: 8, name: "C")]), "  Am    C")
    }

    func testWordsSplitAtSpacesAndKeepTheirChords() {
        let line = TabLine(text: "Amazing grace", chords: [ChordPlacement(column: 1, name: "G"), ChordPlacement(column: 8, name: "C")])
        XCTAssertEqual(TabLineLayout.words(line), [
            LyricWord(text: "Amazing", chords: [WordChord(offset: 1, name: "G")]),
            LyricWord(text: " "),
            LyricWord(text: "grace", chords: [WordChord(offset: 0, name: "C")]),
        ])
    }

    func testCloseChordsNeverSplitAWord() {
        let line = TabLine(text: "wonderwall", chords: [ChordPlacement(column: 7, name: "Em"), ChordPlacement(column: 8, name: "G")])
        XCTAssertEqual(TabLineLayout.words(line), [
            LyricWord(text: "wonderwall", chords: [WordChord(offset: 7, name: "Em"), WordChord(offset: 8, name: "G")]),
        ])
    }

    func testEachChordOverSpacesGetsItsOwnWord() {
        let line = TabLine(text: "a   b", chords: [ChordPlacement(column: 0, name: "Em7"), ChordPlacement(column: 3, name: "C")])
        XCTAssertEqual(TabLineLayout.words(line), [
            LyricWord(text: "a", chords: [WordChord(offset: 0, name: "Em7")]),
            LyricWord(text: "  "),
            LyricWord(text: " ", chords: [WordChord(offset: 0, name: "C")]),
            LyricWord(text: "b"),
        ])
    }

    func testChordPastTheEndOfALineGoesOnTheLastWord() {
        let line = TabLine(text: "me", chords: [ChordPlacement(column: 2, name: "D")])
        XCTAssertEqual(TabLineLayout.words(line), [LyricWord(text: "me", chords: [WordChord(offset: 2, name: "D")])])
    }

    func testChordLinksRoundTrip() {
        let url = TabLineLayout.chordURL("G/B")
        XCTAssertEqual(TabLineLayout.chordName(in: url), "G/B")
        XCTAssertNil(TabLineLayout.chordName(in: URL(string: "https://tabslite.com")!))
        XCTAssertNil(TabLineLayout.chordOriginal(in: url))
        XCTAssertEqual(TabLineLayout.chordOriginal(in: TabLineLayout.chordURL("D", original: "D/F#")), "D/F#")
    }

    func testChordLinksSayWhereTheyAre() {
        let position = TabTextPosition(block: 2, offset: 17)
        let chord = TabLineLayout.chordURL("G/B", original: "G7/B", at: position)
        XCTAssertEqual(TabLineLayout.position(in: chord), position)
        XCTAssertEqual(TabLineLayout.chordName(in: chord), "G/B")
        XCTAssertEqual(TabLineLayout.position(in: TabLineLayout.positionURL(position)), position)
        XCTAssertNil(TabLineLayout.chordName(in: TabLineLayout.positionURL(position)))
        XCTAssertNil(TabLineLayout.position(in: TabLineLayout.chordURL("G/B")))
        XCTAssertNil(TabLineLayout.position(in: URL(string: "https://tabslite.com?block=1&offset=2")!))
    }

    /// Chords are followed by UTF-16 offsets in the block, but drawn by the characters of a line
    func testColumnsTurnIntoOffsetsInTheBlock() {
        let lines = TabLineLayout.lines(TabContentBlock(text: "🎸 one\ntwo", spans: [], tab: true))
        XCTAssertEqual(lines[0].offset(ofColumn: 1), 2)
        XCTAssertEqual(lines[1].start, 7)
        XCTAssertEqual(lines[1].offset(ofColumn: 2), 9)
        XCTAssertEqual(lines[1].offset(ofColumn: 50), 10)
    }

    /// A tap on a word follows from the last chord on it, and not from the next word's
    func testAWordsLastOffsetIsAfterItsChords() {
        XCTAssertEqual(LyricWord(text: "Amazing", chords: [WordChord(offset: 1, name: "G")]).lastOffset, 6)
        XCTAssertEqual(LyricWord(text: "me", chords: [WordChord(offset: 2, name: "D")]).lastOffset, 2)
        XCTAssertEqual(LyricWord(text: "").lastOffset, 0)
    }

    func testSectionHeaders() {
        XCTAssertTrue(TabLineLayout.isSectionHeader("[Chorus]"))
        XCTAssertFalse(TabLineLayout.isSectionHeader("[a] and [b]"))
        XCTAssertFalse(TabLineLayout.isSectionHeader("Chorus"))
    }
}

final class ChordTests: XCTestCase {
    func testOpenChordShape() {
        let c = SampleChords.guitar["C"]![0]
        XCTAssertEqual(c.mutedChordMarkers, [ChordMarker.Muted(string: 6)])
        XCTAssertTrue(c.noteChordMarkers.contains(ChordMarker.Note(fret: 3, string: 5, finger: .ring)))
        XCTAssertEqual(Set(c.openChordMarkers.map(\.string)), [3, 1])
        XCTAssertEqual(c.fretRange(), 1...3)
    }

    func testBarreChordFretRange() {
        let barreG = SampleChords.guitar["G"]![1]
        XCTAssertEqual(barreG.barChordMarkers.first?.fret, 3)
        XCTAssertEqual(barreG.fretRange(), 3...5)
    }

    func testStringLabelsLowercaseTheRepeatedHighString() {
        XCTAssertEqual(ChordTuning.standard(.guitar)?.stringLabels, ["e", "B", "G", "D", "A", "E"])
        XCTAssertEqual(ChordTuning.standard(.ukulele)?.stringLabels, ["A", "E", "C", "G"])
        XCTAssertEqual(ChordTuning.standard(.tenorBanjo)?.stringLabels, ["A", "D", "G", "C"])
        XCTAssertEqual(ChordTuning.standard(.bass)?.stringLabels, ["G", "D", "A", "E"])
    }

    /// As `ChordTuning.stringLabels` in Kotlin: the 5-string banjo's highest string is its short 5th, not string 1
    func testBanjoStringLabelsLowercaseTheShortFifthString() {
        XCTAssertEqual(ChordTuning.standard(.banjo)?.stringLabels, ["D", "B", "G", "D", "g"])
    }

    /// The delay between pixels that Kotlin works out, as points per second
    func testAutoscrollSpeed() {
        XCTAssertEqual(Autoscroll.pointsPerSecond(delayMs: nil), 0)
        XCTAssertEqual(Autoscroll.pointsPerSecond(delayMs: 15), 1000 / 15 / 2.75, accuracy: 0.001)
    }
}

final class TabPdfTests: XCTestCase {
    private let chordLine = TabContentBlock(text: "Hello", spans: [TabSpan(start: 0, end: 1, kind: .chord(name: "B7", inline: false))], tab: true)

    private func pages(_ data: Data) -> [String] {
        guard let document = PDFDocument(data: data) else { return [] }
        return (0..<document.pageCount).map { document.page(at: $0)?.string ?? "" }
    }

    func testChordsAboveLinesUseTheNotation() {
        let text = pages(UIKitTabPdfRenderer().pdf(title: "Song - Artist", artist: "", content: [chordLine], notation: .german)).joined()
        XCTAssertTrue(text.contains("H7"))
        XCTAssertFalse(text.contains("B7"))
    }

    func testTitleHasNoDashWithoutAnArtist() {
        let text = pages(UIKitTabPdfRenderer().pdf(title: "Song - Artist", artist: "", content: [chordLine], notation: .english)).joined()
        XCTAssertTrue(text.contains("Song - Artist"))
        XCTAssertFalse(text.contains("–"))
    }

    /// A short song fits on one page, with its chords. Keeps a picture of it for the PR, as the simulator can't show the file.
    func testAShortSongIsOnePage() throws {
        func chord(_ name: String, at start: Int, inline: Bool = false) -> TabSpan {
            TabSpan(start: start, end: start + (inline ? 2 : 1), kind: .chord(name: name, inline: inline))
        }
        let data = UIKitTabPdfRenderer().pdf(title: "Amazing Grace - John Newton", artist: "", content: [
            TabContentBlock(text: "Intro: G\u{00A0} C\u{00A0}", spans: [chord("G", at: 7, inline: true), chord("C", at: 10, inline: true)], tab: false),
            TabContentBlock(
                text: "Amazing grace, how sweet the sound\nThat saved a wretch like me",
                spans: [chord("G", at: 1), chord("C", at: 19), chord("G", at: 29), chord("D", at: 60)], tab: true, spaceBefore: true
            ),
            TabContentBlock(text: "e|--3--0--|\nB|--0--1--|\nG|--0--0--|", spans: [], tab: true, monospace: true, spaceBefore: true),
        ], notation: .english, paper: UIKitTabPdfRenderer.letter)
        let document = try XCTUnwrap(PDFDocument(data: data))
        XCTAssertEqual(document.pageCount, 1)
        let page = try XCTUnwrap(document.page(at: 0))
        XCTAssertEqual(page.string?.contains("That saved a wretch like me"), true)
        let size = UIKitTabPdfRenderer.letter
        let picture = XCTAttachment(image: page.thumbnail(of: CGSize(width: size.width * 2, height: size.height * 2), for: .mediaBox), quality: .original)
        picture.name = "exported-pdf"
        picture.lifetime = .keepAlways
        add(picture)
    }

    /// However much comes before it, a chord row is on the same page as the line under it
    func testAChordRowStaysOnItsLinesPage() {
        for padding in 50..<80 {
            let before = TabContentBlock(text: Array(repeating: "pad", count: padding).joined(separator: "\n"), spans: [], tab: false)
            let pages = pages(UIKitTabPdfRenderer().pdf(title: "Song", artist: "", content: [before, chordLine], notation: .english))
            let page = pages.first { $0.contains("B7") }
            XCTAssertEqual(page?.contains("Hello"), true, "with \(padding) lines before it")
        }
    }
}

/// Fitting lines to a PDF page, 10 columns wide at 10 points and 20 at 5 (a character is as wide as 0.1 of its size)
final class TabPdfLayoutTests: XCTestCase {
    private func layout(_ lines: [TabLine]) -> TabPdfLayout.Monospace {
        TabPdfLayout.monospace(lines, display: { $0 }, charWidth: 0.1, availableWidth: 10, maxFontSize: 10, minFontSize: 5)
    }

    func testABlockThatFitsIsntShrunk() {
        let lines = [TabLine(text: "0123456789")]
        XCTAssertEqual(layout(lines), TabPdfLayout.Monospace(fontSize: 10, chunks: [lines]))
    }

    func testAWideBlockIsShrunkToFit() {
        let result = layout([TabLine(text: "short"), TabLine(text: "0123456789abcdef")])
        XCTAssertEqual(result.fontSize, 6.25, accuracy: 0.001)
        XCTAssertEqual(result.chunks.count, 1)
    }

    func testAVeryWideBlockIsCutAtTheSameColumns() {
        let top = String(repeating: "-", count: 20) + "3"
        let bottom = String(repeating: "-", count: 20) + "5"
        let result = layout([TabLine(text: top, chords: [ChordPlacement(column: 20, name: "G")]), TabLine(text: bottom)])
        XCTAssertEqual(result.fontSize, 5)
        XCTAssertEqual(result.chunks, [
            [TabLine(text: String(top.prefix(20))), TabLine(text: String(bottom.prefix(20)))],
            [TabLine(text: "3", chords: [ChordPlacement(column: 0, name: "G")]), TabLine(text: "5")],
        ])
    }

    /// Where each character is 1 wide, text and chords alike
    private func layOut(_ line: TabPdfLine) -> TabPdfLayout.LaidOutLine {
        TabPdfLayout.layOut(line, display: { $0 }, textWidth: { CGFloat($0.count) }, chordWidth: { CGFloat($0.count) })
    }

    private func wrap(_ line: TabPdfLine) -> [TabPdfLine] { TabPdfLayout.wrap(line, availableWidth: 10) { layOut($0).width } }

    func testLyricsWrapBetweenWordsWithTheirChords() {
        let line = TabPdfLine(text: "Amazing grace how", chords: [.init(start: 1, end: 2, name: "G"), .init(start: 8, end: 9, name: "C"), .init(start: 17, end: 17, name: "D")])
        XCTAssertEqual(wrap(line), [
            TabPdfLine(text: "Amazing ", chords: [.init(start: 1, end: 2, name: "G")]),
            TabPdfLine(text: "grace how", chords: [.init(start: 0, end: 1, name: "C"), .init(start: 9, end: 9, name: "D")]),
        ])
        XCTAssertEqual(wrap(TabPdfLine(text: "0123456789abc")).map(\.text), ["0123456789", "abc"])
        XCTAssertEqual(wrap(TabPdfLine()), [TabPdfLine()])
    }

    func testAChordOnALineBreakIsOnTheLineBefore() {
        let spans = [TabSpan(start: 3, end: 4, kind: .chord(name: "G", inline: false)), TabSpan(start: 4, end: 5, kind: .chord(name: "C", inline: false))]
        XCTAssertEqual(TabPdfLayout.lines(TabContentBlock(text: "one\ntwo", spans: spans, tab: true)), [
            TabPdfLine(text: "one", chords: [.init(start: 3, end: 3, name: "G")]),
            TabPdfLine(text: "two", chords: [.init(start: 0, end: 1, name: "C")]),
        ])
    }

    func testChordsThatWouldOverlapMoveRightWithTheLyrics() {
        let line = TabPdfLine(text: "abcd", chords: [.init(start: 0, end: 1, name: "Cmaj7"), .init(start: 1, end: 2, name: "G")])
        let laidOut = layOut(line)
        XCTAssertEqual(laidOut.runs, [
            .init(text: "Cmaj7", x: 0, isChord: true, isAbove: true), .init(text: "a", x: 0),
            .init(text: "G", x: 6, isChord: true, isAbove: true), .init(text: "bcd", x: 6),
        ])
        XCTAssertEqual(laidOut.width, 9)
    }

    func testInlineChordsAreDrawnInTheirPlace() {
        let line = TabPdfLine(text: "Intro: G\u{00A0} C\u{00A0}", chords: [.init(start: 7, end: 9, name: "G", inline: true), .init(start: 10, end: 12, name: "C", inline: true)])
        XCTAssertEqual(layOut(line).runs, [
            .init(text: "Intro: ", x: 0), .init(text: "G", x: 7, isChord: true), .init(text: " ", x: 9), .init(text: "C", x: 10, isChord: true),
        ])
    }

    func testThePaperIsTheRegionsOwn() {
        XCTAssertEqual(UIKitTabPdfRenderer.paper(for: "US"), UIKitTabPdfRenderer.letter)
        XCTAssertEqual(UIKitTabPdfRenderer.paper(for: "DE"), UIKitTabPdfRenderer.a4)
        XCTAssertEqual(UIKitTabPdfRenderer.paper(for: nil), UIKitTabPdfRenderer.a4)
    }

    func testAnExportedFilesNameIsOneFilesAllow() {
        XCTAssertEqual(TabExportFile.name("AC/DC: Live?"), "AC_DC_ Live_")
        XCTAssertEqual(TabExportFile.name("..."), "tab")
    }

    func testAChordPastTheEdgeMovesLeft() {
        let line = TabLine(text: "012345678", chords: [ChordPlacement(column: 5, name: "Am"), ChordPlacement(column: 9, name: "Cmaj7")])
        XCTAssertEqual(TabPdfLayout.chordRowText(line, maxColumns: 10, display: { $0 }), "  Am Cmaj7")
    }

    /// Every character of a wide staff and of a long lyric is in the PDF, inside its margins
    func testNothingRunsOffThePage() throws {
        let staff = (0..<6).map { _ in String(repeating: "-", count: 149) + "9" }.joined(separator: "\n")
        let lyric = Array(repeating: "word", count: 40).joined(separator: " ")
        let data = UIKitTabPdfRenderer().pdf(title: "Song", artist: "", content: [
            TabContentBlock(text: staff, spans: [], tab: true, monospace: true),
            TabContentBlock(text: lyric, spans: [], tab: true),
        ], notation: .english, paper: UIKitTabPdfRenderer.a4)
        let document = try XCTUnwrap(PDFDocument(data: data))
        for (needle, count) in [("9", 6), ("word", 40)] {
            let found = document.findString(needle, withOptions: [])
            XCTAssertEqual(found.count, count, needle)
            for match in found {
                for page in match.pages { XCTAssertLessThanOrEqual(match.bounds(for: page).maxX, 595 - 40 + 1, needle) }
            }
        }
    }
}

/// The layout, texts and gestures of the screens
final class ScreenPartsTests: XCTestCase {
    func testColumnsShowTheSongOneAfterTheOther() {
        func layout(_ chosen: SongColumns, width: CGFloat, height: CGFloat = 700, textSize: CGFloat = 14) -> TabColumnsLayout {
            TabColumnsLayout(chosen: chosen, page: CGSize(width: width, height: height), textSize: textSize, longestFixedLine: 0, overlap: 40)
        }
        XCTAssertEqual(layout(.two, width: 358).count, 1, "an iPhone in portrait has no room for two")
        let two = layout(.two, width: 1000)
        XCTAssertEqual(two.count, 2)
        XCTAssertEqual(two.width, 492)
        XCTAssertEqual(two.stride, 660)
        XCTAssertEqual(two.readableHeight, 1360)
        XCTAssertEqual(two.heightAfterFirst, 660)
        XCTAssertEqual(layout(.auto, width: 1000, textSize: 30).count, 1, "big text needs wide columns")
        XCTAssertEqual(layout(.two, width: 1000, height: 100).count, 1, "a column would only be a line or two")
        XCTAssertEqual(TabColumnsLayout.mostColumns(width: 1000), 3)
        XCTAssertEqual(TabColumnsLayout.mostColumns(width: 0), 1)
    }

    func testTicksGoBackToWhatTheyWere() {
        var ticks = ChecklistTicks()
        ticks.toggle(1, withAll: [1], withSome: [2])
        XCTAssertEqual(ticks.isTicked(1, withAll: [1], withSome: [2]), false)
        XCTAssertEqual(ticks.unticked, [1])
        ticks.toggle(1, withAll: [1], withSome: [2])
        XCTAssertEqual(ticks.unticked, [])

        XCTAssertNil(ticks.isTicked(2, withAll: [1], withSome: [2]))
        ticks.toggle(2, withAll: [1], withSome: [2])
        XCTAssertEqual(ticks.ticked, [2])
        ticks.toggle(2, withAll: [1], withSome: [2])
        XCTAssertEqual(ticks.unticked, [2])
        ticks.toggle(2, withAll: [1], withSome: [2])
        XCTAssertNil(ticks.isTicked(2, withAll: [1], withSome: [2]))
    }

    func testTagsAreFoundAndNamedWhateverTheirCase() {
        let checklist = TagChecklistUiState(tags: [SongTag(tagId: 1, name: "Café"), SongTag(tagId: 2, name: "Easy")])
        XCTAssertEqual(checklist.find("CAFE").map(\.tagId), [1])
        XCTAssertEqual(checklist.find(" ").count, 2)
        XCTAssertNil(checklist.newName("cafe"))
        XCTAssertNil(checklist.newName("campfire", added: [NewTag(name: "Campfire", color: TagColor.red.rawValue)]))
        XCTAssertEqual(checklist.newName("  Campfire  songs "), "Campfire songs")
    }

    func testTagColorsAreOfferedInTurn() {
        let all = TagColor.allCases.map(\.rawValue)
        XCTAssertEqual(TagColor.suggest(used: []), all[0])
        XCTAssertEqual(TagColor.suggest(used: [all[0], "#123456"]), all[1])
        XCTAssertEqual(TagColor.suggest(used: all + [all[0], all[1]]), all[2])
    }

    func testAFavoriteSaysHowOftenItWasPlayed() {
        XCTAssertEqual(L.timesPlayed(12), "Played 12 times in the past year")
        XCTAssertEqual(L.timesPlayed(1), "Played 1 time in the past year")
        XCTAssertEqual(L.timesPlayed(0), "No recorded plays")
    }

    func testAFavoriteSaysWhenItWasLastPlayed() {
        // the formatter counts calendar months, so a number of days is 3 or 4 months depending on today's date
        let monthsAgo = Calendar.current.date(byAdding: .month, value: -3, to: Date())!
        XCTAssertEqual(L.lastPlayed(monthsAgo, addedAt: 1), "Last played 3 months ago")
        XCTAssertEqual(L.lastPlayed(nil, addedAt: Int64(monthsAgo.timeIntervalSince1970 * 1000)), "No recorded plays · Added 3 months ago")
        XCTAssertEqual(L.lastPlayed(nil, addedAt: 0), "No recorded plays")
    }

    func testASavedSearchIsDescribedByWhatItLooksFor() {
        let definition = SearchDefinition(query: " oasis ", kinds: [.chords], recent: .played)
        let details = SavedSearchDetails(id: 1, name: "Mine", definition: definition, tagNames: ["Easy"])
        XCTAssertEqual(L.searchDescription(details), "oasis · Played songs · Easy · Chords")
        XCTAssertEqual(L.savedSearchName(nil), "Recently played")
    }

    /// `onZoom` multiplies the current size, as `TabViewModel.onZoom` does, so the screen sends each event's change
    func testPinchZoomDoesNotCompound() {
        var size = 14.0
        var pinch = PinchZoom()
        // a pinch reported at 1.1×, 1.2× and 1.5× of where it started ends at 1.5× the size, not 1.98×
        for magnification in [1.1, 1.2, 1.5] { size *= pinch.factor(magnification: magnification) }
        XCTAssertEqual(size, 21, accuracy: 0.001)

        // the next pinch starts again from 1×
        pinch = PinchZoom()
        size *= pinch.factor(magnification: 0.5)
        XCTAssertEqual(size, 10.5, accuracy: 0.001)
    }
}

final class RouterTests: XCTestCase {
    func testUniversalLinks() {
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/123")!), .tab(tabId: "7567-123"))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/sample-amazing-grace")!), .tab(tabId: "sample-amazing-grace"))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/playlist/abc")!), .sharedPlaylist(shareId: "abc"))
        XCTAssertNil(Router.route(for: URL(string: "https://example.com/tab/1")!))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tv?code=BCDFGHJK")!), .tvApproval(code: "BCDFGHJK"))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tv")!), .tvApproval(code: nil))
        XCTAssertNil(Router.route(for: URL(string: "https://tabslite.com/tv/cast")!))
        // a code that signs a TV in isn't written to disk
        XCTAssertNil(SavedRoute(.tvApproval(code: "BCDFGHJK")))
    }

    /// Only a tab opened from a link says the link may be wrong; one from a list is reported as missing
    func testOnlyLinksAreRememberedAsLinks() {
        let router = Router()
        router.open(URL(string: "https://tabslite.com/tab/abc")!)
        XCTAssertEqual(router.linkRoute, .tab(tabId: "abc"))
        router.push(.tab(tabId: "abc"))
        XCTAssertNil(router.linkRoute)
    }

    func testInviteLinksOpenTheJoinFlow() {
        let secret = SampleData.inviteSecret
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/abc?invite=\(secret)")!), .tab(tabId: "abc", invite: secret))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/playlist/p1?invite=\(secret)")!), .sharedPlaylist(shareId: "p1", invite: secret))
        XCTAssertEqual(Router.route(for: URL(string: "tabslite://playlist/p1?invite=\(secret)")!), .sharedPlaylist(shareId: "p1", invite: secret))
        // a secret of the wrong shape is ignored, as SharingRules.parseInviteLink ignores it
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/abc?invite=short")!), .tab(tabId: "abc"))
    }

    func testCreateLinksOpenTheEditor() {
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/create")!), .createTab(importUri: nil, songQuery: nil))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/create?q=Amazing%20Grace")!), .createTab(importUri: nil, songQuery: "Amazing Grace"))
        XCTAssertEqual(Router.route(for: URL(string: "tabslite://createsong/Amazing%20Grace")!), .createTab(importUri: nil, songQuery: "Amazing Grace"))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/create/song-1")!), .createTabContent(songId: "song-1", tabId: nil, editTabId: nil, importUri: nil))
    }

    func testAppLinks() {
        XCTAssertEqual(Router.route(for: URL(string: "tabslite://myplaylist/1")!), .playlist(playlistId: 1))
        XCTAssertEqual(Router.route(for: URL(string: "tabslite://account")!), .account)
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/artist/5")!), .artistSongs(artistId: "5", artistName: ""))
    }

    func testSwapToTabReplacesTheTab() {
        let router = Router()
        router.push(.tab(tabId: "a"))
        router.swapToTab(tabId: "b")
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "b")])
    }

    func testWideWindowShowsTheTabBesideTheList() {
        let router = Router()
        router.setSplit(true)
        router.push(.playlistEntry(entryId: 1))
        XCTAssertEqual(router.detail(.favorites), .playlistEntry(entryId: 1))
        XCTAssertEqual(router.paths[.favorites] ?? [], [])

        // the next song in the playlist and another version replace it in place
        router.openPlaylistEntry(entryId: 2)
        XCTAssertEqual(router.detail(.favorites), .playlistEntry(entryId: 2))
        router.swapToTab(tabId: "b")
        XCTAssertEqual(router.detail(.favorites), .tab(tabId: "b"))

        // a NavigationLink to a tab in the list opens it beside the list too
        router.path(.favorites).wrappedValue = [.playlist(playlistId: 3), .playlistEntry(entryId: 4)]
        XCTAssertEqual(router.paths[.favorites], [.playlist(playlistId: 3)])
        XCTAssertEqual(router.detail(.favorites), .playlistEntry(entryId: 4))
    }

    func testEscapeClosesWhatsOpenBeforeGoingBack() {
        let router = Router()
        router.push(.playlist(playlistId: 1))
        router.push(.tab(tabId: "a"))
        var asked = 0
        let id = UUID()
        router.setEscapeAction(id) { asked += 1 }
        router.settingsPath = [.account]
        router.showingSettings = true
        router.escape()
        XCTAssertEqual(router.settingsPath, [])
        XCTAssertTrue(router.showingSettings)
        router.escape()
        XCTAssertFalse(router.showingSettings)
        router.escape()
        XCTAssertEqual(asked, 1)
        XCTAssertEqual(router.paths[.favorites]?.count, 2)
        router.removeEscapeAction(id)
        router.escape()
        XCTAssertEqual(router.paths[.favorites], [.playlist(playlistId: 1)])
    }

    func testNarrowingTheWindowPutsTheTabBackOnTopOfTheList() {
        let router = Router()
        router.setSplit(true)
        router.push(.tab(tabId: "a"))
        router.setSplit(false)
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "a")])
        XCTAssertNil(router.detail(.favorites))

        router.setSplit(true)
        XCTAssertEqual(router.paths[.favorites] ?? [], [])
        XCTAssertEqual(router.detail(.favorites), .tab(tabId: "a"))
    }

    func testTheSettingsKeepTheirOwnScreensAndCloseForTheOthers() {
        let router = Router()
        router.showingSettings = true
        router.push(.advancedSettings)
        XCTAssertEqual(router.settingsPath, [.advancedSettings])
        router.push(.reviewResponses)
        XCTAssertEqual(router.settingsPath, [.advancedSettings, .reviewResponses])
        XCTAssertNil(router.paths[.favorites])
        router.pop()
        router.pop()
        XCTAssertEqual(router.settingsPath, [])

        // creating a tab from the settings closes them for the editor
        router.push(.createTab(importUri: nil))
        XCTAssertFalse(router.showingSettings)
        XCTAssertEqual(router.editor?.root, .createTab(importUri: nil))
    }

    /// The router of a window opened with the screens `router` keeps, after they were written to disk
    private func reopened(_ router: Router, isSplit: Bool = false) throws -> Router {
        let reopened = Router()
        reopened.setSplit(isSplit)
        reopened.restore(try XCTUnwrap(SavedScreens.decode(router.savedScreens.encoded)))
        return reopened
    }

    func testAWindowOpensOnTheScreensItHad() throws {
        let router = Router()
        let routes: [Route] = [
            .playlist(playlistId: 1), .playlistEntry(entryId: 2), .tab(tabId: "a"), .sharedPlaylist(shareId: "b"),
            .search(query: "c", tagIds: [3, 4], recent: .played), .search(query: "", recent: .opened), .search(query: "d"), .savedSearch(id: 5),
            .artistSongs(artistId: "e", artistName: "f"), .songVersion(songId: "g", type: .bass), .songVersion(songId: "g", type: nil),
        ]
        router.paths = [.playlists: routes, .tuner: [.tuningPicker(instrument: .ukulele), .tuningPicker(instrument: nil)]]
        router.selectedTab = .playlists
        router.settingsPath = [.account, .advancedSettings, .reviewResponses, .drafts]
        router.showingSettings = true

        let after = try reopened(router)
        XCTAssertEqual(after.paths, router.paths)
        XCTAssertEqual(after.selectedTab, .playlists)
        XCTAssertEqual(after.settingsPath, router.settingsPath)
        XCTAssertTrue(after.showingSettings)
    }

    func testSecretsSigningInAndTheEditorArentKept() throws {
        let router = Router()
        router.paths = [
            .favorites: [.tab(tabId: "a"), .tab(tabId: "b", invite: "s3cret"), .tab(tabId: "c")],
            .popular: [.sharedPlaylist(shareId: "d", invite: "s3cret")],
            .playlists: [.playlist(playlistId: 1), .signIn],
        ]
        router.settingsPath = [.signIn]
        router.showingSettings = true
        XCTAssertFalse(String(decoding: try XCTUnwrap(router.savedScreens.encoded), as: UTF8.self).contains("s3cret"))

        router.showingSettings = false
        router.push(.createTab(importUri: URL(fileURLWithPath: "/tmp/song.txt")))
        router.push(.tab(tabId: "over the editor"))
        let after = try reopened(router)
        XCTAssertNil(after.editor)
        XCTAssertFalse(after.showingSettings)
        XCTAssertEqual(after.paths, [.favorites: [.tab(tabId: "a")], .playlists: [.playlist(playlistId: 1)]])
    }

    func testTheTabBesideTheListIsKeptInAWindowOfAnyWidth() throws {
        let router = Router()
        router.setSplit(true)
        router.push(.search(query: "a"))
        router.push(.tab(tabId: "b"))
        router.listHidden = true

        XCTAssertEqual(try reopened(router).paths[.favorites], [.search(query: "a"), .tab(tabId: "b")])

        let wide = try reopened(router, isSplit: true)
        XCTAssertEqual(wide.paths[.favorites], [.search(query: "a")])
        XCTAssertEqual(wide.detail(.favorites), .tab(tabId: "b"))
        XCTAssertTrue(wide.listHidden)

        // the window's width can also come after its screens
        let widened = try reopened(router)
        widened.setSplit(true)
        XCTAssertEqual(widened.detail(.favorites), .tab(tabId: "b"))
        XCTAssertTrue(widened.listHidden)
    }

    func testScreensThatCantBeReadArentRestored() {
        XCTAssertNil(SavedScreens.decode(nil))
        XCTAssertNil(SavedScreens.decode(Data(#"{"selectedTab":"gone"}"#.utf8)))
    }

    func testTheEditorCoversTheWindowWithItsOwnScreens() {
        let router = Router()
        router.setSplit(true)
        router.push(.tab(tabId: "a"))
        router.push(.createTabContent(songId: nil, tabId: nil, editTabId: "a", importUri: nil))
        XCTAssertNil(router.paths[.favorites], "the editor opened in the list's column")

        // signing in, and links, open over it
        router.push(.signIn)
        XCTAssertTrue(router.isSigningIn)
        router.finishSignIn()
        XCTAssertEqual(router.editor?.path, [])
        router.open(URL(string: "tabslite://search/creep")!)
        XCTAssertEqual(router.editor?.path, [.search(query: "creep")])
        router.openAccount()
        XCTAssertEqual(router.editor?.path, [.search(query: "creep"), .account])
        XCTAssertFalse(router.showingSettings)
        router.pop()
        router.pop()

        // a new version made from the fix takes its place in the same window, and the tab it becomes opens under it
        let editor = router.editor
        router.replaceTop(with: .createTabContent(songId: "song", tabId: "a", editTabId: nil, importUri: nil))
        XCTAssertTrue(router.editor === editor)
        XCTAssertEqual(editor?.root, .createTabContent(songId: "song", tabId: "a", editTabId: nil, importUri: nil))
        router.replaceTop(with: .tab(tabId: "b"))
        XCTAssertNil(router.editor)
        XCTAssertEqual(router.detail(.favorites), .tab(tabId: "b"))

        router.push(.createTab(importUri: nil))
        router.pop()
        XCTAssertNil(router.editor)
        XCTAssertEqual(router.detail(.favorites), .tab(tabId: "b"))
    }

    func testEscapeInTheEditorLeavesTheScreenUnderItAlone() {
        let router = Router()
        var closedFilter = 0, asked = 0
        let filter = UUID(), unsaved = UUID()
        router.setEscapeAction(filter) { closedFilter += 1 }
        router.push(.createTab(importUri: nil))
        router.setEscapeAction(unsaved) { asked += 1 }
        router.setEscapeAction(filter) { closedFilter += 1 }
        router.escape()
        XCTAssertEqual(asked, 1)
        router.removeEscapeAction(unsaved)
        router.escape()
        XCTAssertNil(router.editor)
        XCTAssertEqual(closedFilter, 0)
        router.escape()
        XCTAssertEqual(closedFilter, 1)
    }

    func testADraftOpensTheEditorItWasWrittenIn() {
        let router = Router()
        router.showingSettings = true
        router.push(.drafts)
        XCTAssertEqual(router.settingsPath, [.drafts])
        // in place of the settings
        router.openDraft(DraftSummary(editor: "new#2", kind: .newTab))
        XCTAssertFalse(router.showingSettings)
        router.openDraft(DraftSummary(editor: "new:song", kind: .newTab, startedFrom: "song", songId: "song"))
        router.openDraft(DraftSummary(editor: "version:a#3", kind: .newVersion, startedFrom: "a", songId: "song"))
        router.openDraft(DraftSummary(editor: "fix:a", kind: .fix, startedFrom: "a"))
        router.openDraft(DraftSummary(editor: "own:b", kind: .ownTab, startedFrom: "b", songId: "song"))
        XCTAssertEqual(router.editor?.root, .createTab(importUri: nil, draft: "new#2"))
        // the others over it, as picking one of the drafts a new tab offers does
        XCTAssertEqual(router.editor?.path, [
            .createTabContent(songId: "song", tabId: nil, editTabId: nil, importUri: nil, draft: "new:song"),
            .createTabContent(songId: "song", tabId: "a", editTabId: nil, importUri: nil, draft: "version:a#3"),
            .createTabContent(songId: nil, tabId: nil, editTabId: "a", importUri: nil, draft: "fix:a"),
            .createTabContent(songId: "song", tabId: nil, editTabId: "b", importUri: nil, editOwn: true, draft: "own:b"),
        ])
    }

    func testSearchingOpensTheSearchTab() {
        let router = Router()
        router.push(.tab(tabId: "a"))
        router.requestSearch()
        XCTAssertEqual(router.selectedTab, .search)
        XCTAssertTrue(router.searchRequested)
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "a")])

        // a screen with a search field of its own keeps it
        let results = Router()
        results.push(.artistSongs(artistId: "1"))
        results.requestSearch()
        XCTAssertEqual(results.selectedTab, .favorites)

        // it would interrupt writing a tab
        for route in [Route.createTabContent(songId: "song-1", tabId: nil, editTabId: nil, importUri: nil), .createTab(importUri: nil)] {
            let editor = Router()
            editor.push(route)
            editor.requestSearch()
            XCTAssertEqual(editor.selectedTab, .favorites)
            XCTAssertFalse(editor.searchRequested)
            XCTAssertEqual(editor.editor?.root, route)
        }

        let link = Router()
        link.open(URL(string: "tabslite://search/creep")!)
        XCTAssertEqual(link.selectedTab, .search)
        XCTAssertEqual(link.paths[.search], [.search(query: "creep")])
    }

    func testTheTunerHasNoSplitView() {
        let router = Router()
        router.setSplit(true)
        router.showTab(.tuner)
        router.push(.tab(tabId: "a"))
        XCTAssertEqual(router.paths[.tuner], [.tab(tabId: "a")])
    }

    /// Each iPad window has its own router, so navigating in one doesn't move the others
    @MainActor
    func testWindowsNavigateIndependently() {
        let first = Router.forNewWindow(opening: nil)
        let second = Router.forNewWindow(opening: URL(string: "tabslite://tab/abc")!)
        XCTAssertEqual(second.paths[.favorites], [.tab(tabId: "abc")])
        first.showTab(.playlists)
        first.push(.playlist(playlistId: 1))
        XCTAssertEqual(second.selectedTab, .favorites)
        XCTAssertEqual(second.paths[.favorites], [.tab(tabId: "abc")])
        XCTAssertNil(second.paths[.playlists])
    }
}

final class ControlsHidingTests: XCTestCase {
    /// How many seconds the controls stay shown if they're in use at the times that `isInUse` says
    @MainActor private func secondsShown(isInUse: (Double) -> Bool) async throws -> Double {
        var now = Duration.zero
        func seconds() -> Double { now / .seconds(1) }
        try await ControlsHiding.waitUntilUnused(isInUse: { isInUse(seconds()) }, sleep: { now += $0 })
        return seconds()
    }

    @MainActor func testTheControlsHideWhenLeftAlone() async throws {
        let shown = try await secondsShown { _ in false }
        XCTAssertEqual(shown, 4)
    }

    /// The wait starts again once a menu closes, however long it was open
    @MainActor func testTheControlsStayWhileAMenuIsOpen() async throws {
        let shown = try await secondsShown { (3...60).contains($0) }
        XCTAssertEqual(shown, 64)
    }

    @MainActor func testPausingEndsTheWaitWithAMenuOpen() async {
        let waiting = Task { @MainActor in try await ControlsHiding.waitUntilUnused(isInUse: { true }) }
        waiting.cancel()
        let result = await waiting.result
        XCTAssertThrowsError(try result.get())
    }
}

/// The app these tests run in
final class AppColorTests: XCTestCase {
    /// Using a UIKit appearance before the app has started (in `TabsLiteApp.init`) made every link, chord and button the system's blue
    @MainActor func testTheAppHasItsOwnAccentColor() throws {
        // the first test can start before the app has its window, and a window outside the app has no tint color
        let deadline = Date(timeIntervalSinceNow: 20)
        while appTint == nil && Date() < deadline { RunLoop.current.run(until: Date(timeIntervalSinceNow: 0.1)) }
        XCTAssertEqual(lightHex(try XCTUnwrap(appTint)), lightHex(try XCTUnwrap(UIColor(named: "AccentColor"))))
    }

    /// The color of links and buttons in the app's window, or nil until it has one
    @MainActor private var appTint: UIColor? {
        UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows).first?.rootViewController?.view.tintColor
    }

    /// The color in light mode, as RRGGBB
    private func lightHex(_ color: UIColor) -> String {
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0
        color.resolvedColor(with: UITraitCollection(userInterfaceStyle: .light)).getRed(&red, green: &green, blue: &blue, alpha: nil)
        return [red, green, blue].map { String(format: "%02X", Int(($0 * 255).rounded())) }.joined()
    }
}

final class RecentSearchesTests: XCTestCase {
    func testTheLatestSearchIsFirstOnceAndTheOldestIsForgotten() {
        var stored = ""
        for query in ["oasis", "abba", "Oasis"] { stored = RecentSearches.adding(query, to: stored) }
        XCTAssertEqual(RecentSearches.list(stored), ["Oasis", "abba"])
        for number in 1...RecentSearches.most { stored = RecentSearches.adding("song \(number)", to: stored) }
        XCTAssertEqual(RecentSearches.list(stored).count, RecentSearches.most)
        XCTAssertEqual(RecentSearches.list(stored).last, "song 1")
    }
}

final class SponsorNoticeTests: XCTestCase {
    func testTheSponsorNoticeNamesEverySponsor() {
        XCTAssertEqual(SponsorNoticeModifier.names(["Sam"]), "Sam")
        XCTAssertEqual(SponsorNoticeModifier.names(["Sam", "Kim"]), "Sam and Kim")
        XCTAssertEqual(SponsorNoticeModifier.names(["Sam", "Kim", "Lee"]), "Sam, Kim and Lee")
        let notice = SponsorNotice(names: ["Sam", "Kim"], until: Date(timeIntervalSince1970: 1_800_000_000))
        XCTAssertTrue(SponsorNoticeModifier.message(notice).hasPrefix("Pro has been sponsored for everyone by Sam and Kim, until "))
        let forAccount = SponsorNotice(names: ["Sam"], until: notice.until, isForAccount: true)
        XCTAssertTrue(SponsorNoticeModifier.message(forAccount).hasPrefix("Pro has been sponsored for you by Sam, until "))
        XCTAssertTrue(SponsorNoticeModifier.benefits.hasPrefix("• Sync favorites, playlists, tags and saved searches\n• "))
    }
}

final class TunerAnnouncementsTests: XCTestCase {
    private func reading(_ cents: Double, midi: Int = 45, inTune: Bool = false) -> SharedStubs.TunerReading {
        SharedStubs.TunerReading(hz: 110, targetMidi: midi, cents: cents, stringIndex: nil, inTune: inTune)
    }

    func testOnlyClearChangesAreAnnounced() {
        var announcements = TunerAnnouncements()
        XCTAssertFalse(announcements.announces(nil))
        XCTAssertTrue(announcements.announces(reading(-20)))
        XCTAssertFalse(announcements.announces(reading(-17)))
        XCTAssertTrue(announcements.announces(reading(-14)))
        XCTAssertTrue(announcements.announces(reading(-2, inTune: true)))
        XCTAssertFalse(announcements.announces(reading(2, inTune: true)))
        XCTAssertTrue(announcements.announces(reading(2, midi: 50, inTune: true)))
        // the string played again after silence
        XCTAssertFalse(announcements.announces(nil))
        XCTAssertTrue(announcements.announces(reading(2, midi: 50, inTune: true)))
    }

    /// The plural's number comes second, after the note
    func testReadingsAreSpokenInWords() {
        XCTAssertEqual(reading(-12.4).spoken(useFlats: false, notation: .english), "A2, 12 cents flat")
        XCTAssertEqual(reading(1.2).spoken(useFlats: false, notation: .english), "A2, 1 cent sharp")
        XCTAssertEqual(reading(3, inTune: true).spoken(useFlats: false, notation: .solfege), "La2, in tune")
    }
}
