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

    func testChordRowKeepsNamesApart() {
        let row = TabLineLayout.chordRow([ChordPlacement(column: 0, name: "Cmaj7"), ChordPlacement(column: 2, name: "G")])
        XCTAssertEqual(row, [ChordPlacement(column: 0, name: "Cmaj7"), ChordPlacement(column: 6, name: "G")])
        XCTAssertEqual(TabLineLayout.chordRowText([ChordPlacement(column: 2, name: "Am"), ChordPlacement(column: 8, name: "C")]), "  Am    C")
    }

    func testSegmentsBreakAtWordsAndChords() {
        let line = TabLine(text: "Amazing grace", chords: [ChordPlacement(column: 1, name: "G"), ChordPlacement(column: 8, name: "C")])
        XCTAssertEqual(TabLineLayout.segments(line), [
            LyricSegment(chord: nil, text: "A"),
            LyricSegment(chord: "G", text: "mazing "),
            LyricSegment(chord: "C", text: "grace"),
        ])
    }

    func testChordAtTheEndOfALineGetsItsOwnSegment() {
        let line = TabLine(text: "me", chords: [ChordPlacement(column: 2, name: "D")])
        XCTAssertEqual(TabLineLayout.segments(line).last, LyricSegment(chord: "D", text: ""))
    }

    func testChordLinksRoundTrip() {
        let url = TabLineLayout.chordURL("G/B")
        XCTAssertEqual(TabLineLayout.chordName(in: url), "G/B")
        XCTAssertNil(TabLineLayout.chordName(in: URL(string: "https://tabslite.com")!))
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
    }

    func testNotation() {
        XCTAssertEqual(ChordNotation.german.display("B7"), "H7")
        XCTAssertEqual(ChordNotation.german.display("Bb"), "B")
        XCTAssertEqual(ChordNotation.solfege.display("Am"), "Lam")
        XCTAssertEqual(ChordNotation.english.display("F#m"), "F#m")
    }

    func testAutoscrollCurve() {
        XCTAssertEqual(Autoscroll.delayMs(sliderPosition: 0), 74, accuracy: 0.001)
        XCTAssertEqual(Autoscroll.delayMs(sliderPosition: 0.5), 15, accuracy: 0.001)
        XCTAssertEqual(Autoscroll.delayMs(sliderPosition: 1), 1, accuracy: 0.001)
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

    func testReorderingAPlaylist() {
        let store = FakeStore()
        let playlist = FakePlaylistViewModel(store: store, playlistId: 1)
        let before = playlist.state.songs.map(\.tab.tabId)
        playlist.reorderPlaylistEntry(fromIndex: 0, toIndex: 2)
        XCTAssertEqual(playlist.state.songs.map(\.tab.tabId), [before[1], before[2], before[0]])
        XCTAssertNil(playlist.state.songs.first?.entry.prevEntryId)
        XCTAssertEqual(playlist.state.songs.first?.entry.nextEntryId, playlist.state.songs[1].entry.entryId)
    }

    func testSearchGroupsVersionsBySong() {
        let store = FakeStore()
        store.settings.searchTabTypes = Set(TabType.allCases)
        let search = FakeSearchViewModel(store: store, query: "amazing grace")
        XCTAssertEqual(search.state.results.count, 1)
        XCTAssertEqual(search.state.results[0].typeCounts, [.chords: 2, .ukulele: 1, .tabs: 1])
    }

    func testChordClickOpensItsShapes() {
        let tab = FakeTabViewModel(store: FakeStore(), tabId: "sample-amazing-grace")
        tab.onChordClick(chord: "G")
        XCTAssertEqual(tab.state.chordDetails?.variations.count, 3)
        tab.onChordDetailsDismiss()
        XCTAssertNil(tab.state.chordDetails)
    }

    func testCreateTabInsertsAtTheCursor() {
        let create = FakeCreateTabViewModel(store: FakeStore(), songId: "song-new")
        create.contentUpdated(content: "Hello world", selectionStart: 6, selectionEnd: 6)
        create.insertChord(chord: "G")
        XCTAssertEqual(create.state.content, "Hello {ch:G}world")
        XCTAssertEqual(create.state.selectionStart, 12)
        XCTAssertFalse(create.state.problems.contains(.noContent))
    }
}

final class RouterTests: XCTestCase {
    func testUniversalLinks() {
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/123")!), .tab(tabId: "7567-123"))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/tab/sample-amazing-grace")!), .tab(tabId: "sample-amazing-grace"))
        XCTAssertEqual(Router.route(for: URL(string: "https://tabslite.com/playlist/abc")!), .sharedPlaylist(shareId: "abc"))
        XCTAssertNil(Router.route(for: URL(string: "https://example.com/tab/1")!))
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
}
