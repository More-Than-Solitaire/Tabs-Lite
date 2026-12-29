import Shared
import SharedStubs
import XCTest
@testable import TabsLite

/// The Swift mirrors of Kotlin enums, messages and small rules are kept by hand. These fail when one falls out of
/// step with the Kotlin it mirrors, which the adapters would otherwise map to the wrong value without an error.
final class KotlinMirrorAgreementTests: XCTestCase {
    /// `sameCase(in:)` maps a Kotlin enum to its mirror by position, so each pair needs the same cases in the same
    /// order. Add a pair here when adding a mirror enum.
    func testMirrorEnumsHaveTheKotlinCasesInOrder() {
        assertSameCases(Shared.ArtistMatch.self, SharedStubs.ArtistMatch.self)
        assertSameCases(Shared.AutoscrollMode.self, SharedStubs.AutoscrollMode.self)
        assertSameCases(Shared.CastCodeError.self, SharedStubs.CastCodeError.self)
        assertSameCases(Shared.ChordCommonness.self, SharedStubs.ChordCommonness.self)
        assertSameCases(Shared.ChordFollowStatus.self, SharedStubs.ChordFollowStatus.self)
        assertSameCases(Shared.ChordNotation.self, SharedStubs.ChordNotation.self)
        assertSameCases(Shared.ChordQuality.self, SharedStubs.ChordQuality.self)
        assertSameCases(Shared.DraftKind.self, SharedStubs.DraftKind.self)
        assertSameCases(Shared.FilterGroup.self, SharedStubs.FilterGroup.self)
        assertSameCases(Shared.Finger.self, SharedStubs.Finger.self)
        assertSameCases(Shared.FixLimit.self, SharedStubs.FixLimit.self)
        assertSameCases(Shared.FolderImportState.Stage.self, SharedStubs.FolderImportState.Stage.self)
        assertSameCases(Shared.FontStyle.self, SharedStubs.FontStyle.self)
        assertSameCases(Shared.NoteState.self, SharedStubs.NoteState.self)
        assertSameCases(Shared.Instrument.self, SharedStubs.Instrument.self)
        assertSameCases(Shared.OwnFixStatus.self, SharedStubs.OwnFixStatus.self)
        assertSameCases(Shared.InviteLinksChoice.self, SharedStubs.InviteLinksChoice.self)
        assertSameCases(Shared.ImmersiveMode.self, SharedStubs.ImmersiveMode.self)
        assertSameCases(Shared.PageTurnerMode.self, SharedStubs.PageTurnerMode.self)
        assertSameCases(Shared.PlaylistExportFormat.self, SharedStubs.PlaylistExportFormat.self)
        assertSameCases(Shared.PlaylistExportState.Stage.self, SharedStubs.PlaylistExportState.Stage.self)
        assertSameCases(Shared.PlaylistsSortBy.self, SharedStubs.PlaylistsSortBy.self)
        assertSameCases(Shared.Recent.self, SharedStubs.Recent.self)
        assertSameCases(Shared.ReviewOutcome.self, SharedStubs.ReviewOutcome.self)
        assertSameCases(Shared.SeekPrecision.self, SharedStubs.SeekPrecision.self)
        assertSameCases(Shared.SearchTextButton.self, SharedStubs.SearchTextButton.self)
        assertSameCases(Shared.SongGenre.self, SharedStubs.SongGenre.self)
        assertSameCases(Shared.SortBy.self, SharedStubs.SortBy.self)
        assertSameCases(Shared.NewTabKind.self, SharedStubs.NewTabKind.self)
        assertSameCases(Shared.SubmitProblem.self, SharedStubs.SubmitProblem.self)
        assertSameCases(Shared.TabDifficulty.self, SharedStubs.TabDifficulty.self)
        assertSameCases(Shared.TabFileFormat.self, SharedStubs.TabFileFormat.self)
        assertSameCases(Shared.TabLoad.self, SharedStubs.TabLoad.self)
        assertSameCases(Shared.TabTuning.self, SharedStubs.TabTuning.self)
        assertSameCases(Shared.TabType.self, SharedStubs.TabType.self)
        assertSameCases(Shared.SongColumns.self, SharedStubs.SongColumns.self)
        assertSameCases(Shared.TabViewMode.self, SharedStubs.TabViewMode.self)
        assertSameCases(Shared.ThemeSelection.self, SharedStubs.ThemeSelection.self)
        assertSameCases(Shared.TunerInstrument.self, SharedStubs.TunerInstrument.self)
        assertSameCases(Shared.TunerMode.self, SharedStubs.TunerMode.self)
        assertSameCases(Shared.UserMessage.Action.self, SharedStubs.UserMessage.Action.self)
    }

    /// A Kotlin `Message` without a `MessageKey` would be shown as "couldn't load tab"
    func testEveryKotlinMessageHasAKey() {
        for message in Shared.Message.allCases {
            XCTAssertNotNil(SharedStubs.MessageKey(rawValue: message.key), message.key)
        }
    }

    func testSavedSearchNamesAreAsLongAsKotlins() {
        XCTAssertEqual(SharedStubs.SavedSearchDetails.maxNameLength, Int(Shared.SavedSearch.companion.MAX_NAME_LENGTH))
    }

    func testTagNamesFollowKotlinsRules() {
        XCTAssertEqual(SharedStubs.SongTag.maxNameLength, Int(Shared.SongTag.companion.MAX_NAME_LENGTH))
        for name in ["Campfire", "  needs   work ", "", "'", "Ñandú's", "Йога", String(repeating: "ab ", count: 15), String(repeating: "😀", count: 20)] {
            XCTAssertEqual(SharedStubs.SongTag.cleanName(name), Shared.SongTag.companion.cleanName(name: name), name)
            XCTAssertEqual(SharedStubs.SongTag.key(name), Shared.SongTag.companion.key(name: name), name)
        }
    }

    func testTagColorsAreKotlins() {
        XCTAssertEqual(SharedStubs.TagColor.allCases.map(\.rawValue), Shared.TagColor.allCases.map(\.hex))
        for hex in SharedStubs.TagColor.allCases.map(\.rawValue) + ["not a color", "#000000", "#FFFFFF", "#00FF00", "#123ABC", "#FF00FF"] {
            for dark in [true, false] {
                let here = SharedStubs.TagChipColors(hex: hex, dark: dark)
                let kotlin = Shared.TagChipColors.companion.of(hex: hex, dark: dark)
                XCTAssertEqual([here.background, here.text], [Int(kotlin.background), Int(kotlin.text)], hex)
            }
        }
    }

    func testSearchTextButtonsTypeWhatKotlinsDo() {
        let fields: [(String, Range<Int>)] = [("", 0..<0), ("let it be", 0..<9), ("let it be", 4..<4), ("oasis wonder", 0..<5), ("a \"b\" c", 2..<5), ("artist:", 7..<7)]
        for button in Shared.SearchTextButton.allCases {
            for (text, selection) in fields {
                let kotlin = button.type(text: text, selectionStart: Int32(selection.lowerBound), selectionEnd: Int32(selection.upperBound))
                let mirror = button.sameCase(in: SharedStubs.SearchTextButton.self).type(in: text, selection: selection)
                XCTAssertEqual(mirror.text, kotlin.text, "\(button) \(text)")
                XCTAssertEqual(mirror.cursor, Int(kotlin.cursor), "\(button) \(text)")
            }
        }
    }

    func testProInstrumentsAreKotlins() {
        for instrument in Shared.Instrument.allCases {
            XCTAssertEqual(instrument.sameCase(in: SharedStubs.Instrument.self).isPlus, instrument.isPlus, "\(instrument)")
        }
        for instrument in Shared.TunerInstrument.allCases {
            XCTAssertEqual(instrument.sameCase(in: SharedStubs.TunerInstrument.self).isPlus, instrument.isPlus, "\(instrument)")
        }
    }

    func testNewTabKindsAndTuningsAreKotlins() {
        for kind in Shared.NewTabKind.allCases {
            let stub = kind.sameCase(in: SharedStubs.NewTabKind.self)
            XCTAssertEqual(stub.instrumentId, kind.instrumentId, "\(kind)")
            XCTAssertEqual(stub.type.serverName, kind.type.serverName, "\(kind)")
            XCTAssertEqual(Set(stub.tunings.map(\.notes)), Set(kind.tunings.map(\.notes)), "\(kind)")
            XCTAssertEqual(stub.tunings.first?.notes, kind.tunings.first?.notes, "\(kind)")
        }
        for tuning in Shared.TabTuning.allCases {
            XCTAssertEqual(tuning.sameCase(in: SharedStubs.TabTuning.self).strings, tuning.strings, "\(tuning)")
        }
    }

    func testTabKindsAreKotlins() {
        let types = ["Chords", "Tabs", "Ukulele Chords", "Bass Tabs", "Drum Tabs", "Guitar Pro", ""]
        let instruments: [String?] = [nil, "", "guitar", "ukulele", "bass", "drums", "piano"]
        for type in types {
            for instrument in instruments {
                let kotlin = Shared.TabType.companion.of(type: type, instrument: instrument)
                XCTAssertEqual(SharedStubs.TabType.of(type, instrument: instrument), kotlin?.sameCase(in: SharedStubs.TabType.self), "\(type) \(instrument ?? "nil")")
            }
        }
    }

    func testTheLastSimplifyLevelIsKotlins() {
        XCTAssertEqual(SharedStubs.SimplifyChordsUiState.originalLevel, Int(Shared.ChordProfile.companion.ORIGINAL_LEVEL))
    }

    func testCalibrationNeedsKotlinsChordChanges() {
        XCTAssertEqual(SharedStubs.ChordCalibrationUiState().minChordChanges, Int(Shared.ChordCalibrationRecording.companion.MIN_CHORD_CHANGES))
    }

    func testPinnedChordLayoutIsKotlins() {
        let kotlin = Shared.TabPageLayout.shared
        for (width, height) in [(852.0, 393.0), (393.0, 852.0), (800.0, 800.0), (1194.0, 834.0)] {
            XCTAssertEqual(SharedStubs.TabPageLayout.isLandscape(width: width, height: height), kotlin.isLandscape(widthDp: Float(width), heightDp: Float(height)))
            XCTAssertEqual(SharedStubs.TabPageLayout.chordsInRail(width: width, height: height), kotlin.chordsInRail(widthDp: Float(width), heightDp: Float(height)))
            let smallest = min(width, height)
            XCTAssertEqual(SharedStubs.TabPageLayout.maxChordRailColumns(smallestWidth: smallest), Int(kotlin.maxChordRailColumns(smallestScreenWidthDp: Float(smallest))))
        }
        for height in [600, 700, 900] {
            XCTAssertEqual(
                SharedStubs.TabPageLayout.chordRailColumns(maxColumns: 2, oneColumnHeight: height, availableHeight: 700),
                Int(kotlin.chordRailColumns(maxColumns: 2, oneColumnHeight: Int32(height), availableHeight: 700))
            )
        }
        for width in [0.0, 100, 259, 260, 500] {
            for count in [0, 2, 10] {
                XCTAssertEqual(
                    SharedStubs.TabPageLayout.widestChordRail(availableWidth: width, chordWidth: 56, gap: 12, chordCount: count),
                    Int(kotlin.widestChordRail(availableWidth: Float(width), chordWidth: 56, gap: 12, chordCount: Int32(count))),
                    "\(width) \(count)"
                )
            }
        }
        for distance in [-500.0, -60, -50, -40, 0, 40, 50, 60, 500] {
            XCTAssertEqual(
                SharedStubs.TabPageLayout.draggedChordRailColumns(startColumns: 2, distance: distance, columnWidth: 100, widest: 4),
                Int(kotlin.draggedChordRailColumns(startColumns: 2, distance: Float(distance), columnWidth: 100, widest: 4)),
                "\(distance)"
            )
            XCTAssertEqual(
                SharedStubs.TabPageLayout.draggedPinnedChordRows(startRows: 2, distance: distance, rowHeight: 100, tallest: 3),
                Int(kotlin.draggedPinnedChordRows(startRows: 2, distance: Float(distance), rowHeight: 100, tallest: 3)),
                "\(distance)"
            )
        }
        for count in [0, 1, 5, 7] {
            for height in [0.0, 100, 211, 212, 500] {
                XCTAssertEqual(
                    SharedStubs.TabPageLayout.tallestPinnedChords(availableHeight: height, rowHeight: 100, gap: 12, chordCount: count),
                    Int(kotlin.tallestPinnedChords(availableHeight: Float(height), rowHeight: 100, gap: 12, chordCount: Int32(count))),
                    "\(height) \(count)"
                )
            }
            for rows in 0...4 {
                XCTAssertEqual(
                    SharedStubs.TabPageLayout.pinnedChordsPerRow(rows: rows, chordCount: count),
                    Int(kotlin.pinnedChordsPerRow(rows: Int32(rows), chordCount: Int32(count))),
                    "\(rows) \(count)"
                )
            }
        }
    }

    func testTheChordAtATapIsKotlins() {
        let places = [(1, 0), (1, 9), (3, 4)]
        let kotlin = Shared.ChordSequence(
            events: places.enumerated().map { index, place in
                Shared.ChordEvent(
                    index: Int32(index), blockIndex: Int32(place.0), charOffset: Int32(place.1), name: "G",
                    root: 7, bass: nil, pitchClasses: [KotlinInt(int: 7)], line: Int32(place.0)
                )
            },
            sectionStarts: []
        )
        let mirror = SharedStubs.ChordSequence(kotlin)
        for block in 0...4 {
            for offset in [0, 4, 8, 9, 20] {
                XCTAssertEqual(
                    mirror.eventAt(blockIndex: block, charOffset: offset)?.index,
                    kotlin.eventAt(blockIndex: Int32(block), charOffset: Int32(offset)).map { Int($0.index) },
                    "\(block) \(offset)"
                )
            }
        }
    }

    func testEasierKeysOfTheSampleSongsAreKotlins() {
        // the fakes don't port what limits transposing tablature
        for tab in SharedStubs.SampleData.tabs where tab.tabType == .chords {
            for transpose in [0, 3, -5, 12] {
                for useFlats in [true, false] {
                    let kotlin = Shared.KeyChoices.companion.of(
                        content: tab.content, key: tab.tonalityName, capo: Int32(tab.capo), transpose: Int32(transpose), useFlats: useFlats, simplify: nil
                    ).map(SharedStubs.KeyChoices.init)
                    let fake = SharedStubs.FakeKeyChoices.of(content: tab.content, key: tab.tonalityName, capo: tab.capo, transpose: transpose, useFlats: useFlats)
                    XCTAssertEqual(fake, kotlin, "\(tab.tabId) \(transpose)")
                }
            }
        }
    }

    func testTheSameKeyIsKotlins() throws {
        let kotlin = try XCTUnwrap(Shared.KeyChoices.companion.of(content: "{ch:B}", key: "B", capo: 0, transpose: 0, useFlats: false, simplify: nil)).written
        for steps in [-12, -5, 0, 7, 12, 24] {
            let other = kotlin.doCopy(transpose: Int32(steps), key: "B", chords: [], harderChords: [], capo: 0)
            XCTAssertEqual(SharedStubs.KeyChoice(kotlin).isSameKey(as: SharedStubs.KeyChoice(other)), kotlin.isSameKeyAs(other: other), "\(steps)")
        }
    }

    func testCastScrollFollowingIsKotlins() {
        let kotlin = Shared.CastScrollFollower(graceMs: 1_000, caughtUpBlocks: 0.5, maxGuessMs: 400)
        let swift = SharedStubs.CastScrollFollower(graceMs: 1_000, caughtUpBlocks: 0.5, maxGuessMs: 400)
        // the TV autoscrolls, jumps, the user scrolls, the TV lags then catches up, and stops
        let tv: [(position: Double, ms: Int, autoscrolling: Bool)] = [
            (1, 0, true), (1.1, 100, true), (1.21, 210, true), (5, 300, true), (5.1, 400, true),
        ]
        func check(_ ms: Int, _ step: String) {
            let expected = kotlin.target(nowMs: Int64(ms)).map { Double($0.floatValue) }
            let actual = swift.target(nowMs: Double(ms))
            XCTAssertEqual(actual == nil, expected == nil, step)
            if let expected, let actual { XCTAssertEqual(actual, expected, accuracy: 0.001, step) }
            XCTAssertEqual(swift.leading, kotlin.leading, step)
        }
        for update in tv {
            kotlin.onTvPosition(position: Float(update.position), nowMs: Int64(update.ms), autoscrolling: update.autoscrolling)
            swift.onTvPosition(update.position, nowMs: Double(update.ms), autoscrolling: update.autoscrolling)
            check(update.ms + 50, "tv \(update.position)")
            check(update.ms + 900, "tv \(update.position), later")
        }
        kotlin.onUserScrolled(position: 9, nowMs: 500)
        swift.onUserScrolled(9, nowMs: 500)
        check(500, "user")
        for (position, ms) in [(5.2, 550), (9.1, 700), (9.2, 800)] {
            kotlin.onTvPosition(position: Float(position), nowMs: Int64(ms), autoscrolling: false)
            swift.onTvPosition(position, nowMs: Double(ms), autoscrolling: false)
            check(ms, "after the user, \(position)")
        }
    }

    func testChordPickerListsAreKotlins() {
        XCTAssertEqual(SharedStubs.CommonChords.roots, Shared.CommonChords.shared.ROOTS)
        XCTAssertEqual(SharedStubs.CommonChords.kinds, Shared.CommonChords.shared.KINDS)
    }

    func testAlmostInTuneIsKotlins() {
        XCTAssertEqual(SharedStubs.TunerReading.almostInTuneCents, Shared.TunerReading.companion.ALMOST_IN_TUNE_CENTS)
        for cents in [0.0, 4.9, 5.0, 5.1, 9.0, -5.0, -5.1, -20.0] {
            for inTune in [false, true] {
                let kotlin = Shared.TunerReading(hz: 110, targetMidi: 45, cents: cents, stringIndex: nil, inTune: inTune)
                let mirror = SharedStubs.TunerReading(hz: 110, targetMidi: 45, cents: cents, stringIndex: nil, inTune: inTune)
                XCTAssertEqual(mirror.almostInTune, kotlin.almostInTune, "\(cents) \(inTune)")
            }
        }
    }

    /// Compares case names, ignoring how each side writes them (`VERY_COMMON`, `veryCommon`), and that Kotlin/Native
    /// exports `NEW` as `theNew`, since `new` is an Objective-C method name
    private func assertSameCases<Kotlin: CaseIterable, Mirror: CaseIterable>(
        _ kotlin: Kotlin.Type, _ mirror: Mirror.Type, file: StaticString = #filePath, line: UInt = #line
    ) {
        func names<Enum: CaseIterable>(_ type: Enum.Type) -> [String] {
            type.allCases.map { String(describing: $0).lowercased().replacingOccurrences(of: "_", with: "") }
                .map { $0 == "thenew" ? "new" : $0 }
        }
        XCTAssertEqual(names(kotlin), names(mirror), "\(mirror) doesn't have the cases of the Kotlin enum", file: file, line: line)
    }
}
