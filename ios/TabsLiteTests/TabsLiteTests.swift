import PDFKit
import SharedStubs
import XCTest
@testable import TabsLite

final class TabContentParserTests: XCTestCase {
    func testTabBlockChordsCoverTheCharacterTheyreAbove() {
        let blocks = TabContentParser.parse("[tab]A{ch:G}mazing {ch:C}grace[/tab]")
        XCTAssertEqual(blocks.count, 1)
        let block = blocks[0]
        XCTAssertTrue(block.tab)
        XCTAssertFalse(block.monospace)
        XCTAssertEqual(block.text, "Amazing grace")
        XCTAssertEqual(block.spans, [
            TabSpan(start: 1, end: 2, kind: .chord(name: "G", inline: false)),
            TabSpan(start: 8, end: 9, kind: .chord(name: "C", inline: false)),
        ])
    }

    func testInlineChordsAreWrittenIntoTheText() {
        let blocks = TabContentParser.parse("Strum {ch:Am} slowly")
        XCTAssertEqual(blocks.count, 1)
        XCTAssertFalse(blocks[0].tab)
        XCTAssertEqual(blocks[0].text, "Strum Am\u{00A0} slowly")
        XCTAssertEqual(blocks[0].spans.first, TabSpan(start: 6, end: 8, kind: .chord(name: "Am", inline: true)))
    }

    func testMultiLineTabBlocksAreMonospaced() {
        let blocks = TabContentParser.parse("[tab]e|---0---|\nB|---1---|[/tab]")
        XCTAssertTrue(blocks[0].monospace)
    }

    func testLinksAreFound() {
        let blocks = TabContentParser.parse("More at www.tabslite.com today")
        let links = blocks[0].spans.compactMap { span -> String? in
            if case .link(let url) = span.kind { return url }
            return nil
        }
        XCTAssertEqual(links, ["https://www.tabslite.com"])
    }

    func testBlankLinesBetweenBlocksAreKept() {
        let blocks = TabContentParser.parse("[tab]{ch:G}One[/tab]\n\n[tab]{ch:C}Two[/tab]")
        XCTAssertEqual(blocks.count, 2)
        XCTAssertFalse(blocks[0].spaceBefore)
        XCTAssertTrue(blocks[1].spaceBefore)
    }

    func testTransposeMovesRootsAndBassNotes() {
        XCTAssertEqual(ChordTransposer.transposeChord("G/B", halfSteps: 2, useFlats: false), "A/C#")
        XCTAssertEqual(ChordTransposer.transposeChord("Am7", halfSteps: -2, useFlats: false), "Gm7")
        XCTAssertEqual(ChordTransposer.transposeChord("C", halfSteps: 1, useFlats: true), "Db")
        XCTAssertEqual(ChordTransposer.transposeChord("N.C.", halfSteps: 3, useFlats: false), "N.C.")
        XCTAssertEqual(TabContentParser.transpose("{ch:G} {ch:D}", halfSteps: 2, useFlats: false), "{ch:A} {ch:E}")
    }
}

final class TabLineLayoutTests: XCTestCase {
    func testLinesPlaceChordsByColumn() {
        let block = TabContentParser.parse("[tab]   {ch:Am}      {ch:G}\ne|--0--|[/tab]")[0]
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

    func testNotation() {
        XCTAssertEqual(ChordNotation.german.display("B7"), "H7")
        XCTAssertEqual(ChordNotation.german.display("Bb"), "B")
        XCTAssertEqual(ChordNotation.solfege.display("Am"), "Lam")
        XCTAssertEqual(ChordNotation.english.display("F#m"), "F#m")
        // each part of a slash chord, and A# is B in German as Bb is
        XCTAssertEqual(ChordNotation.german.display("G/B"), "G/H")
        XCTAssertEqual(ChordNotation.german.display("A#m"), "Bm")
        XCTAssertEqual(ChordNotation.solfege.display("D/F#"), "Re/Fa#")
        XCTAssertEqual(ChordNotation.solfege.display("N.C."), "N.C.")
    }

    /// The fake's copy of the speed curve (the app's delay is Kotlin's), and the delay as points per second
    func testAutoscrollSpeed() throws {
        let tab = FakeTabViewModel(store: FakeStore(), tabId: "sample-amazing-grace")
        tab.onAutoscrollSliderValueChange(newValue: 0)
        XCTAssertNil(tab.state.autoscroll.delayMs)
        XCTAssertEqual(Autoscroll.pointsPerSecond(delayMs: nil), 0)
        tab.onAutoscrollSliderValueChange(newValue: 0.0001)
        XCTAssertEqual(try XCTUnwrap(tab.state.autoscroll.delayMs), 78.5, accuracy: 0.05)
        tab.onAutoscrollSliderValueChange(newValue: 0.5)
        XCTAssertEqual(try XCTUnwrap(tab.state.autoscroll.delayMs), 17.2, accuracy: 0.001)
        tab.onAutoscrollSliderValueChange(newValue: 1)
        XCTAssertEqual(try XCTUnwrap(tab.state.autoscroll.delayMs), 1.8, accuracy: 0.001)
        XCTAssertEqual(Autoscroll.pointsPerSecond(delayMs: 15), 1000 / 15 / 2.75, accuracy: 0.001)
    }
}

/// What the header and the menu of easier keys say (`KeyPickerTest` in Kotlin)
final class KeyPickerTests: XCTestCase {
    /// The picker for a song with the chords B, E and F#
    private func picker(key: String = "B", capo: Int = 0, transpose: Int = 0, canChoose: Bool = true, tuning: ChordTuning? = ChordTuning.standard(.guitar)) throws -> KeyPickerState {
        var state = TabUiState()
        let keys = try XCTUnwrap(FakeKeyChoices.of(content: "{ch:B} {ch:E} {ch:F#}", key: key, capo: capo, transpose: transpose, useFlats: false))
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

    func testLyricsWrapBetweenWordsWithTheirChords() {
        let line = TabLine(text: "Amazing grace how", chords: [ChordPlacement(column: 1, name: "G"), ChordPlacement(column: 8, name: "C"), ChordPlacement(column: 17, name: "D")])
        XCTAssertEqual(TabPdfLayout.wrap(line, columns: 10), [
            TabLine(text: "Amazing ", chords: [ChordPlacement(column: 1, name: "G")]),
            TabLine(text: "grace how", chords: [ChordPlacement(column: 0, name: "C"), ChordPlacement(column: 9, name: "D")]),
        ])
        XCTAssertEqual(TabPdfLayout.wrap(TabLine(text: "0123456789abc"), columns: 10).map(\.text), ["0123456789", "abc"])
        XCTAssertEqual(TabPdfLayout.wrap(TabLine(), columns: 10), [TabLine()])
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
        ], notation: .english)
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

final class FakeViewModelTests: XCTestCase {
    func testFavoritingATabShowsInFavorites() {
        let store = FakeStore()
        let home = FakeHomeViewModel(store: store)
        let tab = FakeTabViewModel(store: store, tabId: "sample-susanna")
        XCTAssertFalse(home.state.favorites.songs.contains { $0.tab.tabId == "sample-susanna" })
        tab.onFavoriteButtonClick()
        XCTAssertTrue(tab.state.isFavorite)
        XCTAssertTrue(home.state.favorites.songs.contains { $0.tab.tabId == "sample-susanna" })
    }

    func testTransposeChangesTheChordsShown() {
        let tab = FakeTabViewModel(store: FakeStore(), tabId: "sample-amazing-grace")
        tab.onTransposeUpClick()
        tab.onTransposeUpClick()
        XCTAssertEqual(tab.state.transpose, 2)
        let firstChord = tab.state.chordSequence.events.first?.name
        XCTAssertEqual(firstChord, "A")
    }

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

    func testZoomingStopsFittingSongsOnThePage() {
        let store = FakeStore()
        store.settings.fontSizeSp = 14
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        tab.onFitTextSize(fontSizeSp: 20)
        XCTAssertEqual(tab.state.fontSizeSp, 14, "it isn't on")
        tab.onFitSongOnPageChange(fit: true)
        tab.onFitTextSize(fontSizeSp: 20)
        XCTAssertEqual(tab.state.fontSizeSp, 20)
        XCTAssertEqual(store.settings.fontSizeSp, 14, "the saved size stays")
        tab.onFitTextSize(fontSizeSp: nil)
        XCTAssertTrue(tab.state.songTooLongToFit)
        XCTAssertEqual(tab.state.fontSizeSp, 14)
        tab.onFitTextSize(fontSizeSp: 20)
        tab.onZoom(zoomFactor: 1.5)
        XCTAssertFalse(tab.state.fitSongOnPage)
        XCTAssertEqual(tab.state.fontSizeSp, 30, accuracy: 0.001)
    }

    func testViewModesKeepEveryBlock() {
        let store = FakeStore()
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        let blocks = tab.state.content.count
        XCTAssertEqual(tab.state.availableViewModes, Set(TabViewMode.allCases))
        tab.onViewModeChange(mode: .lyricsOnly)
        XCTAssertEqual(tab.state.content.count, blocks)
        XCTAssertFalse(tab.state.showsChords)
        XCTAssertTrue(tab.state.content.contains { $0.text.hasPrefix("Amazing grace, how sweet the sound") })
        XCTAssertFalse(tab.state.content.contains { block in block.spans.contains { $0.kind.isChord } })
        tab.onViewModeChange(mode: .chordMap)
        XCTAssertEqual(tab.state.content.count, blocks)
        XCTAssertTrue(tab.state.showsChords)
        XCTAssertFalse(tab.state.content.contains { $0.text.contains("Amazing") })
    }

    func testATabWithoutLyricsIsntShownAsLyrics() {
        let store = FakeStore()
        store.settings.viewMode = .lyricsOnly
        store.tabs["sample-susanna"]?.content = "[tab]{ch:G} {ch:C}[/tab]"
        let state = FakeTabViewModel(store: store, tabId: "sample-susanna").state
        XCTAssertEqual(state.viewMode, .default)
        XCTAssertEqual(state.availableViewModes, [.default, .chordMap])
    }

    func testRemovingAFavoriteAndDeletingAPlaylist() throws {
        let store = FakeStore()
        let home = FakeHomeViewModel(store: store)
        let favorite = try XCTUnwrap(home.state.favorites.songs.first)
        home.removeFavorite(entry: favorite.entry)
        XCTAssertFalse(home.state.favorites.songs.contains { $0.entry.entryId == favorite.entry.entryId })

        let playlist = try XCTUnwrap(home.state.playlists.first)
        home.deletePlaylist(playlistId: playlist.playlistId)
        XCTAssertFalse(home.state.playlists.contains { $0.playlistId == playlist.playlistId })
    }

    func testReorderingAPlaylist() {
        let store = FakeStore()
        let playlist = FakePlaylistViewModel(store: store, playlistId: 1)
        let before = playlist.state.songs.map(\.tab.tabId)
        let entries = playlist.state.songs.map(\.entry.entryId)
        playlist.moveEntry(entryId: entries[0], targetEntryId: entries[2], after: true)
        XCTAssertEqual(playlist.state.songs.map(\.tab.tabId), [before[1], before[2], before[0]])
        playlist.moveEntry(entryId: entries[0], targetEntryId: entries[1], after: false)
        XCTAssertEqual(playlist.state.songs.map(\.tab.tabId), [before[0], before[1], before[2]])
        XCTAssertNil(playlist.state.songs.first?.entry.prevEntryId)
        XCTAssertEqual(playlist.state.songs.first?.entry.nextEntryId, playlist.state.songs[1].entry.entryId)
    }

    func testSearchGroupsVersionsBySong() {
        let store = FakeStore()
        store.settings.searchTabTypes = Set(TabType.allCases)
        let search = FakeSearchViewModel(store: store, definition: SearchDefinition(query: "amazing grace"))
        XCTAssertEqual(search.state.results.count, 1)
        XCTAssertEqual(search.state.results[0].typeCounts, [.chords: 2, .ukulele: 1, .tabs: 1])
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

    func testATagsChipIsATintOfItsColor() {
        let light = TagChipColors(hex: "#F76B15", dark: false)
        XCTAssertEqual([light.background, light.text], [0xFCD9C9, 0x632A0B])
        let dark = TagChipColors(hex: "#0090FF", dark: true)
        XCTAssertEqual([dark.background, dark.text], [0x143E69, 0xD4E7FD])
    }

    func testTagColorsAreStoredInCapitalsAndOfferedInTurn() {
        XCTAssertEqual(TagColor.parse("#12abEF"), "#12ABEF")
        for bad in [nil, "", "red", "12ABEF", "#12ABE", "#12ABEFF", "#12ABEG"] { XCTAssertNil(TagColor.parse(bad)) }
        let all = TagColor.allCases.map(\.rawValue)
        XCTAssertEqual(TagColor.suggest(used: []), all[0])
        XCTAssertEqual(TagColor.suggest(used: [all[0], "#123456"]), all[1])
        XCTAssertEqual(TagColor.suggest(used: all + [all[0], all[1]]), all[2])
    }

    func testSearchingByTagFindsOnlyTheSongsWithEveryTag() {
        let store = FakeStore()
        let search = FakeSearchViewModel(store: store, definition: SearchDefinition(tagIds: [1, 2]))
        XCTAssertTrue(search.state.isLocal)
        XCTAssertEqual(search.state.localResults.map(\.id), ["sample-amazing-grace"])
    }

    func testRecentlyPlayedListsTheSongsPlayedLastFirst() {
        let store = FakeStore()
        let search = FakeSearchViewModel(store: store, savedSearchId: 1)
        XCTAssertEqual(search.state.localResults.map(\.id), ["sample-amazing-grace", "sample-greensleeves"])
        XCTAssertFalse(search.state.canSave)

        search.onTypeToggled(type: .chords)

        XCTAssertEqual(search.state.saved?.isChanged, true)
        XCTAssertTrue(search.state.canSave)
    }

    func testFavoritesNotPlayedRecentlyNeedAPlayHistory() {
        let store = FakeStore()
        let home = FakeHomeViewModel(store: store)
        home.sortFavorites(sortBy: .notPlayedRecently)
        XCTAssertEqual(home.state.favorites.sortBy, .notPlayedRecently)
        XCTAssertNotNil(home.state.favorites.lastPlayed?["sample-amazing-grace"])
        XCTAssertFalse(home.state.popular.sortOptions.contains(.notPlayedRecently))

        store.settings.keepPlayHistory = false
        XCTAssertEqual(home.state.favorites.sortBy, .dateAdded)
        XCTAssertNil(home.state.favorites.lastPlayed)
        XCTAssertFalse(home.state.favorites.sortOptions.contains(.notPlayedRecently))
    }

    func testFavoritesMostPlayedSayHowOften() {
        let store = FakeStore()
        let home = FakeHomeViewModel(store: store)
        home.sortFavorites(sortBy: .mostPlayed)
        XCTAssertEqual(home.state.favorites.sortBy, .mostPlayed)
        XCTAssertNil(home.state.favorites.lastPlayed)
        let counts = home.state.favorites.songs.map { home.state.favorites.timesPlayed?[$0.tab.tabId] ?? 0 }
        XCTAssertGreaterThan(counts.first ?? 0, 0)
        XCTAssertEqual(counts, counts.sorted(by: >))
        XCTAssertFalse(home.state.popular.sortOptions.contains(.mostPlayed))

        store.settings.keepPlayHistory = false
        XCTAssertEqual(home.state.favorites.sortBy, .dateAdded)
        XCTAssertNil(home.state.favorites.timesPlayed)
    }

    func testAFavoriteSaysHowOftenItWasPlayed() {
        XCTAssertEqual(L.timesPlayed(12), "Played 12 times in the past year")
        XCTAssertEqual(L.timesPlayed(1), "Played 1 time in the past year")
        XCTAssertEqual(L.timesPlayed(0), "No recorded plays")
    }

    func testAFavoriteSaysWhenItWasLastPlayed() {
        let monthsAgo = Date().addingTimeInterval(-100 * 24 * 3600)
        XCTAssertEqual(L.lastPlayed(monthsAgo, addedAt: 1), "Last played 3 months ago")
        XCTAssertEqual(L.lastPlayed(nil, addedAt: Int64(monthsAgo.timeIntervalSince1970 * 1000)), "No recorded plays · Added 3 months ago")
        XCTAssertEqual(L.lastPlayed(nil, addedAt: 0), "No recorded plays")
    }

    func testPlaylistsAreFilteredByEveryWordTyped() {
        let home = FakeHomeViewModel(store: FakeStore())
        let all = home.state.playlistItems
        home.searchPlaylists(query: "EASY camp")
        XCTAssertEqual(home.state.playlistItems.count, 1)
        XCTAssertEqual(home.state.playlists.map(\.title), ["Campfire"])

        home.searchPlaylists(query: "recently")
        XCTAssertEqual(home.state.playlistItems.count, 1)
        XCTAssertEqual(home.state.playlists, [])
        XCTAssertGreaterThan(home.state.playlistCount, 0)
        XCTAssertEqual(home.state.savedSearchCount, 1)

        home.searchPlaylists(query: " ")
        XCTAssertEqual(home.state.playlistItems, all)
    }

    func testSortingAndFilteringAPlaylistKeepsItsOwnOrder() throws {
        let store = FakeStore()
        let id = try XCTUnwrap(store.playlists.first { $0.title == "Campfire" }).playlistId
        let playlist = FakePlaylistViewModel(store: store, playlistId: id)
        let own = playlist.state.songs
        XCTAssertEqual(playlist.state.list.sortBy, .playlistOrder)
        XCTAssertTrue(playlist.state.canReorder)

        playlist.sort(sortBy: .name)
        XCTAssertEqual(playlist.state.songs, FakeStore.sortSongs(own, by: .name))
        XCTAssertFalse(playlist.state.canReorder)
        playlist.sort(sortBy: .playlistOrder)
        XCTAssertEqual(playlist.state.songs, own)

        playlist.openFilter()
        XCTAssertTrue(playlist.state.canReorder)
        XCTAssertFalse(playlist.state.list.filter?.options[.playlists]?.contains { $0.value == .inPlaylist(id) } ?? false)
        playlist.setFilterText(text: "no such song")
        XCTAssertEqual(playlist.state.songs, [])
        XCTAssertTrue(playlist.state.canExport)
        XCTAssertFalse(playlist.state.canReorder)
        playlist.closeFilter()
        XCTAssertEqual(playlist.state.songs, own)
    }

    func testADeletedSavedSearchCanBeBroughtBack() {
        let store = FakeStore()
        let home = FakeHomeViewModel(store: store)
        let search = FakeSearchViewModel(store: store, savedSearchId: 1)

        search.deleteSaved()
        XCTAssertTrue(search.state.isDeleted)
        XCTAssertEqual(home.state.userMessage?.message, .messageSavedSearchDeleted)
        XCTAssertEqual(home.state.playlistItems.count, home.state.playlists.count)

        home.onUserMessageShown()
        XCTAssertNil(home.state.userMessage)
        home.onUserMessageAction(action: .undoDelete)
        XCTAssertEqual(store.savedSearches.count, 1)
    }

    func testFeedbackFromASavedSearchIsThanked() {
        let search = FakeSearchViewModel(store: FakeStore(), savedSearchId: 1)

        search.sendFeedback(message: "Let me sort these", email: nil)

        XCTAssertEqual(search.state.userMessage?.message, .messageFeedbackSent)
    }

    func testASavedSearchIsDescribedByWhatItLooksFor() {
        let definition = SearchDefinition(query: " oasis ", kinds: [.chords], recent: .played)
        let details = SavedSearchDetails(id: 1, name: "Mine", definition: definition, tagNames: ["Easy"])
        XCTAssertEqual(L.searchDescription(details), "oasis · Played songs · Easy · Chords")
        XCTAssertEqual(L.savedSearchName(nil), "Recently played")
    }

    func testSearchingAllTypesIsForThatSearchOnly() {
        let store = FakeStore()
        store.settings.searchTabTypes = [.chords]
        let search = FakeSearchViewModel(store: store, definition: SearchDefinition(query: "greensleeves"))
        XCTAssertTrue(search.state.results.isEmpty)
        XCTAssertTrue(search.state.canSearchAllTypes)

        search.onSearchAllTypes()

        XCTAssertEqual(search.state.results.count, 1)
        XCTAssertFalse(search.state.canSearchAllTypes)
        XCTAssertEqual(store.settings.searchTabTypes, [.chords])
    }

    func testChordClickOpensItsShapes() {
        let tab = FakeTabViewModel(store: FakeStore(), tabId: "sample-amazing-grace")
        tab.onChordClick(chord: "G")
        XCTAssertEqual(tab.state.chordDetails?.variations.count, 3)
        tab.onChordDetailsDismiss()
        XCTAssertNil(tab.state.chordDetails)
    }

    func testASimplifiedChordsSheetSwitchesToTheOneTheTabHas() {
        let tab = FakeTabViewModel(store: FakeStore(), tabId: "sample-amazing-grace")
        tab.onChordClick(chord: "G", original: "G7")
        XCTAssertEqual(tab.state.chordDetails?.chord, "G")
        tab.onChordDetailsOriginalChange(showOriginal: true)
        XCTAssertEqual(tab.state.chordDetails?.chord, "G7")
        XCTAssertEqual(tab.state.chordDetails?.simplified, SimplifiedChordUiState(simpler: "G", original: "G7", showsOriginal: true))
    }

    func testTheWidthOfThePinnedChordsAppliesToEveryTab() {
        let store = FakeStore()
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        XCTAssertNil(tab.state.chords.pinnedColumns)
        tab.onPinnedChordColumnsChange(columns: 3)
        XCTAssertEqual(FakeTabViewModel(store: store, tabId: "sample-scarborough").state.chords.pinnedColumns, 3)
    }

    func testTheHeightOfThePinnedChordsAppliesToEveryTab() {
        let store = FakeStore()
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        XCTAssertNil(tab.state.chords.pinnedRows)
        tab.onPinnedChordRowsChange(rows: 2)
        XCTAssertEqual(FakeTabViewModel(store: store, tabId: "sample-scarborough").state.chords.pinnedRows, 2)
    }

    func testVersionsAreMarkedWithWhatTheUserHasToDoWithThem() {
        let store = FakeStore()
        store.answerSubmissions()
        let marks = FakeTabViewModel(store: store, tabId: "sample-amazing-grace").state.versionMarks
        XCTAssertEqual(marks["sample-amazing-grace"]?.isFavorite, true)
        XCTAssertEqual(marks["sample-amazing-grace"]?.hasNewResponse, true)
        XCTAssertEqual(marks["sample-amazing-grace"]?.isOwn, false)
        XCTAssertEqual(marks["sample-amazing-grace-tab"]?.hasNewResponse, false)
        XCTAssertEqual(FakeTabViewModel(store: store, tabId: SampleData.myPrivateTabId).state.versionMarks[SampleData.myPrivateTabId]?.isOwn, true)
    }

    /// The first chord tapped says how to open its chart, since a tap doesn't while following
    func testTappingAChordMovesFollowingThere() {
        let tab = FakeTabViewModel(store: FakeStore(), tabId: "sample-amazing-grace")
        tab.onFollowPositionTapped(eventIndex: 3, precision: .near)
        XCTAssertEqual(tab.state.currentChord?.index, 3)
        XCTAssertNil(tab.state.userMessage)
        tab.onFollowPositionTapped(eventIndex: 1, precision: .exact)
        XCTAssertEqual(tab.state.currentChord?.index, 1)
        XCTAssertEqual(tab.state.userMessage?.message, .messageChordFollowTapTip)
        tab.onUserMessageShown()
        tab.onFollowPositionTapped(eventIndex: 2, precision: .exact)
        XCTAssertNil(tab.state.userMessage)
    }

    /// `onZoom` multiplies the current size, as `TabViewModel.onZoom` does, so the screen sends each event's change
    func testPinchZoomDoesNotCompound() {
        let store = FakeStore()
        store.settings.fontSizeSp = 14
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        var pinch = PinchZoom()
        // a pinch reported at 1.1×, 1.2× and 1.5× of where it started ends at 1.5× the size, not 1.98×
        for magnification in [1.1, 1.2, 1.5] { tab.onZoom(zoomFactor: pinch.factor(magnification: magnification)) }
        tab.onZoomFinished()
        XCTAssertEqual(tab.state.fontSizeSp, 21, accuracy: 0.001)

        // the next pinch starts again from 1×
        pinch = PinchZoom()
        tab.onZoom(zoomFactor: pinch.factor(magnification: 0.5))
        XCTAssertEqual(tab.state.fontSizeSp, 10.5, accuracy: 0.001)
    }

    /// The tuner screen starts listening itself; the permission result only records it
    func testTunerPermissionResultDoesNotStartListening() {
        let tuner = FakeTunerViewModel(store: FakeStore())
        tuner.onPermissionResult(granted: true)
        XCTAssertFalse(tuner.isListening)
        tuner.startListening()
        XCTAssertTrue(tuner.isListening)
        tuner.stopListening()
        XCTAssertFalse(tuner.isListening)
    }
}

final class RouterTests: XCTestCase {
    func testUniversalLinks() {
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/123")!), .tab(tabId: "7567-123"))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/sample-amazing-grace")!), .tab(tabId: "sample-amazing-grace"))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/playlist/abc")!), .sharedPlaylist(shareId: "abc"))
        XCTAssertNil(Router.route(for: URL(string: "https://example.com/tab/1")!))
    }

    func testInviteLinksOpenTheJoinFlow() {
        let secret = SampleData.inviteSecret
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/abc?invite=\(secret)")!), .tab(tabId: "abc", invite: secret))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/playlist/p1?invite=\(secret)")!), .sharedPlaylist(shareId: "p1", invite: secret))
        XCTAssertEqual(Router.route(for: URL(string: "tabslite://playlist/p1?invite=\(secret)")!), .sharedPlaylist(shareId: "p1", invite: secret))
        // a secret of the wrong shape is ignored, as SharingRules.parseInviteLink ignores it
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/abc?invite=short")!), .tab(tabId: "abc"))
    }

    func testInviteLinksRoundTrip() {
        let link = SharingRules.inviteLink(target: .tab, id: "a b", secret: SampleData.inviteSecret)
        XCTAssertEqual(link, "https://tabslite.com/tab/a%20b?invite=\(SampleData.inviteSecret)")
        XCTAssertEqual(SharingRules.inviteSecret(in: URL(string: link)!), SampleData.inviteSecret)
    }

    func testJoinNamesAreTidied() {
        XCTAssertEqual(SharingRules.normalizeName("  Ada \n  Lovelace "), "Ada Lovelace")
        XCTAssertFalse(SharingRules.isValidName("   "))
        XCTAssertEqual(SharingRules.normalizeName(String(repeating: "a", count: 150)).count, SharingRules.maxNameLength)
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

        // creating a tab from the settings opens the editor on the tab behind them
        router.push(.createTab(importUri: nil))
        XCTAssertFalse(router.showingSettings)
        XCTAssertEqual(router.paths[.favorites], [.createTab(importUri: nil)])
    }

    func testADraftOpensTheEditorItWasWrittenIn() {
        let router = Router()
        router.showingSettings = true
        router.push(.drafts)
        XCTAssertEqual(router.settingsPath, [.drafts])
        // on the tab behind the settings
        router.openDraft(DraftSummary(editor: "new#2", kind: .newTab))
        XCTAssertFalse(router.showingSettings)
        router.openDraft(DraftSummary(editor: "new:song", kind: .newTab, startedFrom: "song", songId: "song"))
        router.openDraft(DraftSummary(editor: "version:a#3", kind: .newVersion, startedFrom: "a", songId: "song"))
        router.openDraft(DraftSummary(editor: "fix:a", kind: .fix, startedFrom: "a"))
        router.openDraft(DraftSummary(editor: "own:b", kind: .ownTab, startedFrom: "b", songId: "song"))
        XCTAssertEqual(router.paths[.favorites], [
            .createTab(importUri: nil, draft: "new#2"),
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
        let editor = Router()
        editor.push(.createTabContent(songId: "song-1", tabId: nil, editTabId: nil, importUri: nil))
        editor.requestSearch()
        XCTAssertEqual(editor.selectedTab, .favorites)
        XCTAssertFalse(editor.searchRequested)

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

/// The fakes gate the same Tabs Lite Pro features as the Kotlin ViewModels: a free account gets the free value of
/// each Pro setting and its changes are ignored, and a Pro account gets what it chose
final class ProGatingTests: XCTestCase {
    private func store(pro: Bool) -> FakeStore {
        let store = FakeStore()
        store.isPlus = pro
        return store
    }

    func testProInstrumentsAndTuningsFallBackWithoutPro() {
        for pro in [false, true] {
            let store = store(pro: pro)
            store.settings.instrument = .sevenStringGuitar
            store.settings.chordTuning = ChordTuning.standard(.sevenStringGuitar)
            let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
            XCTAssertEqual(tab.state.chords.instrument, pro ? .sevenStringGuitar : .guitar)
            XCTAssertEqual(tab.state.chords.tuning, pro ? ChordTuning.standard(.sevenStringGuitar) : ChordTuning.standard(.guitar))

            store.settings.instrument = .guitar
            let dropD = ChordTuning.all(.guitar).first { $0.nameKey == "tuner_tuning_drop_d" }!
            tab.onTuningSelected(tuning: dropD)
            XCTAssertEqual(tab.state.chords.tuning, pro ? dropD : ChordTuning.standard(.guitar))
        }
    }

    func testSimplifyCustomizingNeedsPro() {
        for pro in [false, true] {
            let tab = FakeTabViewModel(store: store(pro: pro), tabId: "sample-amazing-grace")
            // anyone can open the options
            tab.onSimplifyCustomizeToggled(customize: true)
            XCTAssertTrue(tab.state.chords.simplify.customize)
            tab.onSimplifyQualityToggled(quality: .dom7, keep: false)
            tab.onSimplifyKeepRepeatsToggled(keep: false)
            XCTAssertEqual(tab.state.chords.simplify.kept.contains(.dom7), !pro)
            XCTAssertEqual(tab.state.chords.simplify.keepsRepeats, !pro)
        }
    }

    func testTheUsersPrivateTabIsSubmittedTakenBackPublishedAndDeleted() {
        let store = store(pro: false)
        let tab = FakeTabViewModel(store: store, tabId: SampleData.myPrivateTabId)
        XCTAssertFalse(tab.state.isAdmin)
        tab.onSubmitForReview()
        XCTAssertEqual(tab.state.tab?.status, "pending")
        // only a private tab can be deleted
        tab.onDeleteTab()
        XCTAssertFalse(tab.state.isTabDeleted)
        tab.onCancelReview()
        XCTAssertEqual(tab.state.tab?.isPrivate, true)
        tab.onDeleteTab()
        XCTAssertTrue(tab.state.isTabDeleted)
        XCTAssertNil(store.tabs[SampleData.myPrivateTabId])
        XCTAssertFalse(store.isFavorite(SampleData.myPrivateTabId))

        // someone else's can't be
        let other = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        other.onDeleteTab()
        XCTAssertFalse(other.state.isTabDeleted)
    }

    func testAdminModeIsOnlyForAdminsAndOffAtFirst() {
        for admin in [false, true] {
            let store = store(pro: false)
            store.hasAdminRole = admin
            let settings = FakeAdvancedSettingsViewModel(store: store)
            XCTAssertEqual(settings.state.showAdminMode, admin)
            XCTAssertFalse(settings.state.adminMode)
            settings.setAdminMode(on: true)
            XCTAssertEqual(settings.state.adminMode, admin)
        }
    }

    func testPlayHistoryCanBeTurnedOffAndCleared() {
        let settings = FakeAdvancedSettingsViewModel(store: store(pro: false))
        XCTAssertTrue(settings.state.keepPlayHistory)
        settings.setKeepPlayHistory(on: false)
        XCTAssertFalse(settings.state.keepPlayHistory)
        XCTAssertTrue(settings.state.hasPlayHistory)
        settings.clearPlayHistory()
        XCTAssertFalse(settings.state.hasPlayHistory)
    }

    func testImmersiveModeIsFreeWhileAutoscrollingAndNeedsProForAlways() {
        for pro in [false, true] {
            let store = store(pro: pro)
            let settings = FakeAdvancedSettingsViewModel(store: store)
            let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
            XCTAssertEqual(tab.state.immersiveMode, .whileAutoscrolling)
            settings.setImmersiveMode(mode: .always)
            XCTAssertEqual(tab.state.immersiveMode, pro ? .always : .whileAutoscrolling)
            settings.setImmersiveMode(mode: .off)
            XCTAssertEqual(tab.state.immersiveMode, .off)
        }
    }

    func testSmartScrollSignedOutAsksToSignInFirst() {
        let store = FakeStore()
        store.signedInEmail = nil
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        XCTAssertTrue(tab.state.autoscroll.offersFollowChords)
        tab.onAutoscrollButtonClick()
        tab.onAutoscrollModeChange(mode: .followChords)
        XCTAssertEqual(tab.state.signInPrompt, "smart_scroll_sign_in_prompt")
        XCTAssertTrue(tab.state.autoscroll.paused)
        XCTAssertEqual(tab.state.autoscroll.mode, .timed)
        let prompt = FakeSignInPromptViewModel(store: store)
        prompt.onDismiss()
        tab.onSignInPromptClosed()
        XCTAssertNil(tab.state.signInPrompt)
        XCTAssertEqual(tab.state.autoscroll.mode, .timed)
        XCTAssertFalse(tab.state.autoscroll.paused)

        tab.onAutoscrollModeChange(mode: .followChords)
        prompt.signInWithGoogle()
        XCTAssertEqual(tab.state.autoscroll.mode, .followChords)
    }

    func testPageTurnerPressWithoutProSaysItNeedsPro() {
        for pro in [false, true] {
            let store = store(pro: pro)
            let settings = FakeAdvancedSettingsViewModel(store: store)
            settings.setPageTurnerMode(mode: .pageDown)
            XCTAssertEqual(settings.state.pageTurnerMode, pro ? .pageDown : .autoscroll)
            let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
            XCTAssertEqual(tab.state.pageTurnerMode, pro ? .pageDown : .off)
            XCTAssertEqual(tab.state.pageTurnerNeedsPro, !pro)
            if !pro {
                tab.onPageTurnerNeedsPro()
                XCTAssertEqual(tab.state.userMessage?.action, .getPro)
                XCTAssertEqual(tab.state.userMessage?.secondaryAction, .turnOffPageTurner)
            }
            tab.onUserMessageAction(action: .turnOffPageTurner)
            XCTAssertEqual(settings.state.pageTurnerMode, .off)
            XCTAssertFalse(tab.state.pageTurnerNeedsPro)
        }
    }

    func testTunerReferencePitchAndProTuningsNeedPro() {
        for pro in [false, true] {
            let store = store(pro: pro)
            let tuner = FakeTunerViewModel(store: store)
            tuner.setA4(hz: 432)
            XCTAssertEqual(tuner.state.a4Hz, pro ? 432 : Note.defaultA4Hz)

            let picker = FakeTuningPickerViewModel(store: store)
            let dadgad = TuningPresets.all.first { $0.id == "guitar_dadgad" }!
            picker.selectTuning(tuning: dadgad)
            XCTAssertEqual(picker.state.selected.id, pro ? "guitar_dadgad" : "guitar_standard")
            XCTAssertEqual(picker.state.customTunings.allSatisfy { !$0.isAvailable(isPlus: false) }, true)
        }
    }

    func testASavedProTuningFallsBackToAFreeOne() {
        XCTAssertEqual(TuningPresets.current(savedId: "guitar_open_g", customTunings: [], isPlus: false).id, "guitar_standard")
        XCTAssertEqual(TuningPresets.current(savedId: "ukulele_low_g", customTunings: [], isPlus: false).id, "ukulele_standard")
        XCTAssertEqual(TuningPresets.current(savedId: "cello_standard", customTunings: [], isPlus: false).id, "guitar_standard")
        XCTAssertEqual(TuningPresets.current(savedId: "cello_standard", customTunings: [], isPlus: true).id, "cello_standard")
    }

    func testSharingAPlaylistNeedsPro() {
        for pro in [false, true] {
            let store = store(pro: pro)
            store.sharedSyncIds = []
            let playlist = FakePlaylistViewModel(store: store, playlistId: 1)
            playlist.share { _ in }
            XCTAssertEqual(playlist.state.shareLink != nil, pro)
        }
    }

    func testInvitingPeopleNeedsPro() {
        for pro in [false, true] {
            let sharing = FakeTabSharingViewModel(store: store(pro: pro), tabId: SampleData.myPrivateTabId)
            var created: String?
            sharing.createInvite { created = $0 }
            XCTAssertEqual(created != nil, pro)
            XCTAssertEqual(sharing.state.message?.message, pro ? nil : .messageInviteProNeeded)
        }
    }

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

    func testProCostsEightNinetyNineAYearOrNinetyNineCentsAMonth() {
        let account = FakeAccountViewModel(store: store(pro: false), billing: FakeStoreBilling())
        XCTAssertEqual(account.state.plusPrice, "$8.99")
        XCTAssertEqual(account.state.plusMonthlyPrice, "$0.99")
    }
}

/// Sharing with people on the fakes, which follow the shared ViewModels: joining with an invite, and the owner
/// seeing and removing who has access
final class SharingTests: XCTestCase {
    func testJoiningAPrivateTabOpensIt() {
        let store = FakeStore()
        let tab = FakeTabViewModel(store: store, tabId: SampleData.invitedTabId, openedWithInvite: true)
        XCTAssertEqual(tab.state.loadingState, .error(message: .messageTabJoinToOpen))
        let join = FakeJoinViewModel(store: store, target: .tab, id: SampleData.invitedTabId, secret: SampleData.inviteSecret)
        XCTAssertEqual(join.state.name, "Sam")
        XCTAssertTrue(join.state.canJoin)
        join.join()
        XCTAssertEqual(join.state.status, .joined)
        XCTAssertEqual(tab.state.loadingState, .success)
    }

    func testAnExpiredInviteSaysSo() {
        let join = FakeJoinViewModel(store: FakeStore(), target: .tab, id: SampleData.invitedTabId, secret: "expired" + String(repeating: "x", count: 36))
        join.join()
        XCTAssertEqual(join.state.status, .failed(message: .messageInviteExpired))
    }

    func testJoiningNeedsANameAndAnAccount() {
        let store = FakeStore()
        let join = FakeJoinViewModel(store: store, target: .playlist, id: "choir-practice", secret: SampleData.inviteSecret)
        join.onNameChange(name: "  ")
        XCTAssertFalse(join.state.canJoin)
        store.signedInEmail = nil
        join.onNameChange(name: "Sam")
        XCTAssertFalse(join.state.canJoin)
    }

    func testAPlaylistSharedWithTheUserLocksTabsTheyCantOpen() {
        let shared = FakeSharedPlaylistViewModel(store: FakeStore(), shareId: "band-setlist")
        guard case .loaded(let playlist, let locked, _) = shared.state.status else { return XCTFail("not loaded") }
        XCTAssertTrue(playlist.isMember)
        XCTAssertEqual(locked, ["sample-wade-water"])
    }

    func testASharedPlaylistIsSortedAndFiltered() {
        let shared = FakeSharedPlaylistViewModel(store: FakeStore(), shareId: "band-list")
        let own = shared.state.list.songs.map(\.tab.tabId)
        XCTAssertEqual(own, SampleData.sharedPlaylist.entries.map(\.tabId))
        shared.sort(sortBy: .name)
        XCTAssertEqual(shared.state.list.songs.last?.tab.songName, "Scarborough Fair")
        XCTAssertTrue(shared.state.hasMoreFilters)

        shared.openFilter()
        shared.setFilterText(text: "susanna")
        XCTAssertEqual(shared.state.list.songs.map(\.tab.tabId), ["sample-susanna"])
        XCTAssertNil(shared.state.list.filter?.options[.kind])
        shared.setFilterText(text: "")
        shared.downloadDetails()
        XCTAssertFalse(shared.state.hasMoreFilters)
        XCTAssertNotNil(shared.state.list.filter?.options[.kind])
        shared.closeFilter()
        shared.sort(sortBy: .playlistOrder)
        XCTAssertEqual(shared.state.list.songs.map(\.tab.tabId), own)
    }

    func testTheAuthorSeesAndRemovesPeople() {
        let store = FakeStore()
        let sharing = FakeTabSharingViewModel(store: store, tabId: SampleData.myPrivateTabId)
        XCTAssertTrue(sharing.state.isAuthor)
        XCTAssertNil(sharing.state.people)
        sharing.loadPeople()
        XCTAssertEqual(sharing.state.people?.map(\.name), ["Ada", "Grace"])
        sharing.askToRemovePerson(uid: "uid-ada")
        XCTAssertEqual(sharing.state.confirmingRemoval?.person.name, "Ada")
        sharing.onRemovePersonDismissed()
        XCTAssertNil(sharing.state.confirmingRemoval)
        XCTAssertEqual(sharing.state.people?.count, 2)
        sharing.askToRemovePerson(uid: "uid-ada")
        sharing.onRemovePersonConfirmed(links: .keep) { _ in XCTFail("the links were kept") }
        XCTAssertEqual(sharing.state.people?.map(\.name), ["Grace"])
        XCTAssertFalse(store.tabs[SampleData.myPrivateTabId]!.readers.contains("uid-ada"))
    }

    func testThePlaylistOwnerSeesAndRemovesMembers() {
        let store = FakeStore()
        let playlist = FakePlaylistViewModel(store: store, playlistId: 2)
        XCTAssertEqual(playlist.state.memberCount, 2)
        playlist.loadPeople()
        playlist.askToRemoveMember(uid: "uid-ben")
        playlist.onRemoveMemberConfirmed(links: .keep) { _ in XCTFail("the links were kept") }
        XCTAssertEqual(playlist.state.people?.map(\.uid), ["uid-grace"])
        XCTAssertEqual(playlist.state.memberCount, 1)
    }
}

/// What the edition without Pro (the `TabsLiteFree` target, `Edition.FREE`) shows, on the fakes with
/// `proAvailable` off, against the full edition's (`FreeEditionTest.kt`)
final class EditionTests: XCTestCase {
    /// A subscriber's account, whose Pro only works in the full edition
    private func store(pro: Bool) -> FakeStore {
        let store = FakeStore()
        store.isPlus = true
        store.proAvailable = pro
        return store
    }

    func testAccountSaysProIsUnavailable() {
        for pro in [false, true] {
            let state = FakeAccountViewModel(store: store(pro: pro)).state
            XCTAssertTrue(state.isSignedIn)
            XCTAssertEqual(state.proAvailable, pro)
            XCTAssertEqual(state.isPlus, pro)
            XCTAssertEqual(state.hasUnavailablePro, !pro)
            XCTAssertEqual(FakeHomeViewModel(store: store(pro: pro)).state.proAvailable, pro)
        }
        let free = store(pro: false)
        free.isPlus = false
        XCTAssertFalse(FakeAccountViewModel(store: free).state.hasUnavailablePro)
    }

    func testProFeaturesAreLeftOut() {
        let store = store(pro: false)
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace").state
        XCTAssertFalse(tab.castAvailable)
        XCTAssertTrue(tab.showRating)
        XCTAssertFalse(tab.chords.instrumentOptions.contains { $0.isPlus })
        XCTAssertFalse(tab.chords.tuningOptions.contains { $0.isPlus })
        XCTAssertFalse(tab.chords.simplify.showCustomize)
        XCTAssertFalse(FakeTunerViewModel(store: store).state.showA4)
        XCTAssertFalse(FakeAdvancedSettingsViewModel(store: store).state.showProSettings)

        let picker = FakeTuningPickerViewModel(store: store).state
        XCTAssertFalse(picker.showCustomTunings)
        XCTAssertFalse(picker.shows(TunerInstrument.mandolin))
        XCTAssertTrue(picker.presetsFor(.guitar).allSatisfy { !$0.isPlus })
        XCTAssertFalse(picker.presetsFor(.guitar).isEmpty)
        XCTAssertEqual(picker.customTuningsFor(.guitar), [])
    }

    func testSharingWithoutProOnlyOpensWhatOthersShare() {
        for pro in [false, true] {
            let store = store(pro: pro)
            XCTAssertEqual(FakePlaylistViewModel(store: store, playlistId: store.playlists[0].playlistId).state.canShare, pro)
            XCTAssertEqual(FakeSharedPlaylistViewModel(store: store, shareId: "folk-night").state.showSharedByPro, pro)
            let join = FakeJoinViewModel(store: store, target: .tab, id: SampleData.invitedTabId, secret: SampleData.inviteSecret)
            XCTAssertEqual(join.state.showSharedByPro, pro)
            join.join()
            XCTAssertEqual(join.state.status, .joined)
        }
    }
}
