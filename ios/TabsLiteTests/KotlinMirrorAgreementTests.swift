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
        assertSameCases(Shared.SongDetails.self, SharedStubs.SongDetails.self)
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
