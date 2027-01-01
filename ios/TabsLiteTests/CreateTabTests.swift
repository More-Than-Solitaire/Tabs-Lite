import Shared
import SharedStubs
import XCTest
@testable import TabsLite

/// The create tab screen's Swift parts that have to agree with the Kotlin `CreateTabViewModel` they drive
final class CreateTabKotlinAgreementTests: XCTestCase {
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
        ], sections: [SharedStubs.EditorSection(kind: .text, start: 0, end: 1)])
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

/// The Kotlin ViewModels `-fakes` opens, on what's in the `FakeStore`
@MainActor
final class SampleViewModelFactoryTests: XCTestCase {
    private let store = FakeStore()
    private lazy var factory = SampleViewModelFactory(store: store)

    /// Waits until `condition` holds, as the ViewModel loads and saves in the background
    private func waitUntil(_ what: String, _ condition: () -> Bool) async throws {
        for _ in 0..<200 where !condition() { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(condition(), "never \(what)")
    }

    func testANewVersionIsSavedInTheStore() async throws {
        let version = factory.editor(songId: "song-amazing-grace", tabId: "sample-amazing-grace")
        try await waitUntil("loaded the tab") { version.state.tabLoad == .done && version.state.content.contains("sweet the") }
        XCTAssertEqual(version.state.mode, .newVersion)
        try await waitUntil("signed in") { version.state.isSignedIn }
        try await waitUntil("found the song") { version.state.songName == "Amazing Grace" }
        version.insertSectionHeader(name: "Solo")
        version.difficultyUpdated(difficulty: .novice)
        version.tuningUpdated(tuning: .standard)
        version.versionDescriptionUpdated(versionDescription: "With the solo")
        try await waitUntil("could be submitted") { version.state.canSubmit }
        version.submitTab()
        try await waitUntil("submitted") { version.state.submissionStatus == .success }
        let saved = try XCTUnwrap(version.state.createdTabId.flatMap { store.tabs[$0] })
        XCTAssertEqual(saved.status, "private")
        XCTAssertEqual(saved.songName, "Amazing Grace")
        XCTAssertTrue(saved.content.contains("[Solo]"))
        XCTAssertEqual(saved.readers, [SampleData.youUid])
    }

    func testDraftsAreTheStores() async throws {
        store.addDrafts()
        let new = factory.editor(songId: nil)
        try await waitUntil("offered the drafts") { new.state.draftsToOffer == 3 }
        let draft = factory.editor(songId: nil, draft: "new")
        try await waitUntil("opened the draft") { draft.state.isSavedDraft }
        XCTAssertTrue(draft.state.content.contains("Woke up this morning"))
        draft.discardDraft()
        try await waitUntil("deleted the draft") { store.drafts.count == 2 }
        XCTAssertFalse(store.drafts.contains { $0.editor == "new" })
    }

    func testADraftDeletedFromTheListIsPutBack() async throws {
        store.addDrafts()
        let list = factory.drafts()
        try await waitUntil("listed the drafts") { list.state.drafts.map(\.kind) == [.newTab, .newVersion, .fix] }
        list.delete(editor: "new")
        try await waitUntil("deleted the draft") { store.drafts.count == 2 && list.state.userMessage?.action == .undoDelete }
        list.onUserMessageAction(action: .undoDelete)
        try await waitUntil("put the draft back") { store.drafts.first?.editor == "new" && list.state.drafts.count == 3 }
    }

    func testTagsAreRenamedMergedAndDeletedInTheStore() async throws {
        let list = factory.manageTags()
        try await waitUntil("listed the tags") { list.state.tags.map(\.tag) == store.tags && list.state.tags.map(\.songCount) == [2, 2] }
        list.update(tagId: 2, name: "Hard", color: SharedStubs.TagColor.red.rawValue)
        try await waitUntil("renamed the tag") { store.tags.last == SharedStubs.SongTag(tagId: 2, name: "Hard", color: SharedStubs.TagColor.red.rawValue) }
        // the store was changed while the list was open
        store.taggedTabs[2]?.insert("sample-shenandoah")
        let reopened = factory.manageTags()
        try await waitUntil("showed the new song") { reopened.state.tags.last?.songCount == 3 }
        reopened.update(tagId: 2, name: "easy", color: SharedStubs.TagColor.red.rawValue)
        try await waitUntil("merged the tags") { store.tags.map(\.tagId) == [1] && store.taggedTabs == [1: ["sample-amazing-grace", "sample-susanna", "sample-greensleeves", "sample-shenandoah"]] }
        reopened.delete(tagId: 1)
        try await waitUntil("deleted the tag") { store.tags.isEmpty && store.taggedTabs.isEmpty }
    }

    func testAdvancedSettingsAreSavedInTheStore() async throws {
        store.isPlus = true
        store.settings.appTheme = .forceDark
        store.settings.autoscrollButtonOpacity = 0.35
        let settings = factory.advancedSettings()
        try await waitUntil("showed the store's settings") { settings.state.isPlus && settings.state.appTheme == .forceDark && settings.state.hasPlayHistory }
        settings.setPageTurnerMode(mode: .pageDown)
        settings.setKeepPlayHistory(on: false)
        try await waitUntil("saved the settings") { store.settings.pageTurnerMode == .pageDown && !store.settings.keepPlayHistory }
        XCTAssertEqual(store.settings.appTheme, .forceDark)
        XCTAssertEqual(store.settings.autoscrollButtonOpacity, 0.35)
        settings.clearPlayHistory()
        try await waitUntil("cleared the history") { !settings.state.hasPlayHistory }
    }

    func testAFavoriteAddedOnATabShowsOnHomeAndBack() async throws {
        let home = factory.home()
        try await waitUntil("listed the favorites") { !home.state.favorites.songs.isEmpty && home.state.playlists.count == store.playlists.count }
        XCTAssertFalse(home.state.favorites.songs.contains { $0.tab.tabId == "sample-susanna" })
        let tab = factory.tab(tabId: "sample-susanna", openedWithInvite: false, openedFromLink: false)
        try await waitUntil("opened the tab") { tab.state.loadingState == .success }
        tab.onFavoriteButtonClick()
        try await waitUntil("showed the favorite") { home.state.favorites.songs.contains { $0.tab.tabId == "sample-susanna" } }

        let favorite = try XCTUnwrap(home.state.favorites.songs.first { $0.tab.tabId == "sample-susanna" })
        home.removeFavorite(entry: favorite.entry)
        try await waitUntil("removed it from the store") { !store.isFavorite("sample-susanna") }
        try await waitUntil("removed it from the tab") { !tab.state.isFavorite }
    }

    /// Opening the filter crashed, as the tags' IDs couldn't be read
    func testTheFavoritesFilterHasTheTags() async throws {
        let home = factory.home()
        try await waitUntil("listed the favorites") { !home.state.favorites.songs.isEmpty }
        home.openFavoritesFilter()
        try await waitUntil("opened the filter") { home.state.favorites.filter?.tags[1]?.name == "Easy" }
        XCTAssertEqual(home.state.favorites.filter?.playlistTitles[1], "Campfire")
    }

    func testAPlaylistsOrderIsSavedInTheStore() async throws {
        let playlist = factory.playlist(playlistId: 1)
        try await waitUntil("listed the songs") { playlist.state.songs.count == 3 }
        let entries = playlist.state.songs.map(\.entry.entryId)
        XCTAssertEqual(entries, store.playlistTabs(1).map(\.entry.entryId))
        playlist.moveEntry(entryId: entries[0], targetEntryId: entries[2], after: true)
        try await waitUntil("saved the order") { store.playlistTabs(1).map(\.entry.entryId) == [entries[1], entries[2], entries[0]] }
    }

    func testAJoinedPlaylistOpens() async throws {
        let shared = factory.sharedPlaylist(shareId: SampleData.choirPracticeId)
        try await waitUntil("was closed to others") { shared.state.status == .notFound }
        let join = factory.join(target: .playlist, id: SampleData.choirPracticeId, secret: SampleData.inviteSecret)
        try await waitUntil("could join") { join.state.canJoin }
        join.join()
        try await waitUntil("joined") { join.state.status == .joined }
        shared.retry()
        try await waitUntil("opened") { if case .loaded(let playlist, _, _) = shared.state.status { playlist.title == "Choir practice" && playlist.isMember } else { false } }
    }

    func testAJoinedPrivateTabOpens() async throws {
        let tab = factory.tab(tabId: SampleData.invitedTabId, openedWithInvite: true, openedFromLink: true)
        try await waitUntil("asked to join") { tab.state.loadingState == .error(message: .messageTabJoinToOpen) }
        let join = factory.join(target: .tab, id: SampleData.invitedTabId, secret: SampleData.inviteSecret)
        try await waitUntil("suggested the account's name") { join.state.canJoin && join.state.name == "Sam" }
        join.join()
        try await waitUntil("joined") { join.state.status == .joined }
        tab.onReload()
        try await waitUntil("opened") { tab.state.loadingState == .success && tab.state.tab?.tabId == SampleData.invitedTabId }
    }

    func testSomeoneRemovedFromATabLeavesItsReaders() async throws {
        store.isPlus = true
        let sharing = factory.tabSharing(tabId: SampleData.myPrivateTabId)
        try await waitUntil("knew the author") { sharing.state.showsPeople }
        sharing.loadPeople()
        try await waitUntil("listed the people") { sharing.state.people?.map(\.name) == ["Ada", "Grace"] }
        var link: String?
        sharing.createInvite { link = $0 }
        try await waitUntil("made an invite") { link?.contains("/tab/\(SampleData.myPrivateTabId)?invite=") == true }
        sharing.askToRemovePerson(uid: "uid-ada")
        try await waitUntil("found the invite") { sharing.state.confirmingRemoval?.hasLiveInvites == true }
        sharing.onRemovePersonConfirmed(links: .cancel) { _ in XCTFail("the links were cancelled") }
        try await waitUntil("removed Ada") { sharing.state.people?.map(\.name) == ["Grace"] }
        XCTAssertEqual(store.tabs[SampleData.myPrivateTabId]?.readers, [SampleData.youUid, "uid-grace"])
    }

    func testBuyingProAndSigningOutReachTheStore() async throws {
        let account = factory.account()
        try await waitUntil("showed the account") { account.state.signedInEmail == SampleData.youEmail && account.state.passkeys?.count == 1 && account.state.plusPrice == "$8.99" }
        account.subscribe(monthly: false)
        try await waitUntil("bought Pro") { account.state.isPlus && account.state.hasStoreSubscription && store.hasPro }
        account.signOut()
        try await waitUntil("signed out") { !account.state.isSignedIn && !store.isSignedIn }
        XCTAssertFalse(store.hasPro)
    }

    /// What a signed out user did on a tab is done once the popup's ViewModel signed them in
    func testARatingIsGivenOnceSignedIn() async throws {
        store.isSignedIn = false
        let tab = factory.tab(tabId: "sample-amazing-grace", openedWithInvite: false, openedFromLink: false)
        try await waitUntil("opened the tab") { tab.state.loadingState == .success }
        tab.onRate(stars: 4)
        try await waitUntil("asked to sign in") { tab.state.signInPrompt == "sign_in_prompt_rate" }
        let prompt = factory.signInPrompt()
        prompt.signInWithGoogle()
        try await waitUntil("signed in") { prompt.state.isSignedIn }
        try await waitUntil("rated the tab") { tab.state.myRating == 4 }
    }

    func testATabHasItsNoteAndChordShapes() async throws {
        let tab = factory.tab(tabId: "sample-amazing-grace")
        try await waitUntil("showed the note") { tab.state.loadingState == .success && tab.state.myNote == SampleData.notes["sample-amazing-grace"] }
        tab.onChordClick(chord: "G", original: nil)
        try await waitUntil("showed the shapes of G") { Set(tab.state.chordDetails?.variations ?? []) == Set(SampleChords.guitar["G"]!) }
    }

    func testTheTvAndThePhoneCanShowDifferentTabs() async throws {
        store.isPlus = true
        store.isCasting = true
        store.tvTabId = "sample-greensleeves"
        let bar = factory.castBar()
        let tab = factory.tab(tabId: "sample-amazing-grace")
        tab.onScreenShown()
        try await waitUntil("said what's on the TV") { tab.state.castRemoteOnOtherTab?.shownTabId == "sample-greensleeves" }
        tab.onScreenHidden()
        try await waitUntil("showed the bar") { bar.state.isVisible && bar.state.title?.contains("Greensleeves") == true }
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

    func testTunerSettingsAreSavedInTheStore() async throws {
        store.isPlus = true
        let tuner = factory.tuner()
        try await waitUntil("showed Pro") { tuner.state.isPlus }
        tuner.setA4(hz: 432)
        tuner.setMode(newMode: .chromatic)
        tuner.setHapticsEnabled(enabled: false)
        try await waitUntil("saved the settings") { store.settings.tunerA4Hz == 432 && store.settings.tunerMode == .chromatic && !store.settings.tunerHaptics }
    }

    func testTuningsArePickedAndDeletedInTheStore() async throws {
        store.isPlus = true
        let doubleDropD = try XCTUnwrap(store.customTunings.first)
        let picker = factory.tuningPicker(instrument: .guitar)
        try await waitUntil("listed the custom tuning") { picker.state.isPlus && picker.state.customTuningsFor(.guitar) == [doubleDropD] }
        let dadgad = try XCTUnwrap(picker.state.presetsFor(.guitar).first { $0.id == "guitar_dadgad" })
        picker.selectTuning(tuning: dadgad)
        try await waitUntil("picked DADGAD") { store.settings.tuningId == dadgad.id && picker.state.selected == dadgad }
        picker.deleteCustomTuning(tuning: doubleDropD)
        try await waitUntil("deleted the custom tuning") { store.customTunings.isEmpty && picker.state.userMessage?.action == .undoDelete }
        picker.onUserMessageAction(action: .undoDelete)
        try await waitUntil("put it back") { store.customTunings == [doubleDropD] }
    }

    func testSmartScrollTurnsOnOnceSignedIn() async throws {
        store.isSignedIn = false
        let settings = factory.advancedSettings()
        settings.setAutoscrollMode(mode: .followChords)
        try await waitUntil("asked to sign in") { settings.state.asksToSignIn }
        XCTAssertEqual(store.settings.autoscrollMode, .timed)
        let prompt = factory.signInPrompt()
        prompt.signInWithGoogle()
        try await waitUntil("signed in") { prompt.state.isSignedIn }
        try await waitUntil("turned on Smart Scroll") { settings.state.autoscrollMode == .followChords && store.settings.autoscrollMode == .followChords }
    }

    func testTheEditionWithoutProHasNoProSettings() async throws {
        store.proAvailable = false
        store.isPlus = true
        let settings = factory.advancedSettings()
        try await waitUntil("signed in") { settings.state.signedIn }
        XCTAssertFalse(settings.state.showProSettings)
        XCTAssertFalse(settings.state.isPlus)

        let account = factory.account()
        try await waitUntil("said Pro is unavailable") { account.state.hasUnavailablePro }
        XCTAssertFalse(account.state.proAvailable)
        XCTAssertFalse(factory.join(target: .tab, id: SampleData.invitedTabId, secret: SampleData.inviteSecret).state.showSharedByPro)
    }

    func testAnAnswerTakenOutElsewhereLeavesTheOpenList() async throws {
        store.answerSubmissions()
        let list = factory.reviewResponses()
        try await waitUntil("listed the answers") { list.state.responses == store.reviewResponses }
        store.reviewResponses.removeFirst()
        try await waitUntil("took the answer out") { list.state.responses.map(\.outcome) == [.fixApproved] }
    }

    func testSigningOutReachesAnOpenEditor() async throws {
        let new = factory.editor(songId: nil)
        try await waitUntil("signed in") { new.state.isSignedIn }
        store.isSignedIn = false
        try await waitUntil("signed out") { !new.state.isSignedIn }
    }

    func testTheLatestVersionReplacesADraftOfAChangedTab() async throws {
        store.addDrafts()
        store.tabsChangedSinceDrafts = true
        let edit = factory.editor(songId: "song-amazing-grace", editTabId: "sample-amazing-grace", draft: "fix:sample-amazing-grace")
        try await waitUntil("said the tab changed") { edit.state.tabChangedSinceDraft }
        XCTAssertFalse(edit.state.problems.contains(.nothingChanged))
        let revision = edit.state.detailsRevision
        edit.loadLatestVersion()
        try await waitUntil("loaded the tab as it is") { !edit.state.tabChangedSinceDraft && !edit.state.isSavedDraft && edit.state.problems.contains(.nothingChanged) }
        XCTAssertGreaterThan(edit.state.detailsRevision, revision)
        try await waitUntil("deleted the draft") { !store.drafts.contains { $0.kind == .fix } }
    }

    func testSongDetailsThatFailedToLoadAreTriedAgain() async throws {
        store.songLoadFails = true
        let version = factory.editor(songId: "song-amazing-grace", tabId: "sample-amazing-grace")
        try await waitUntil("failed to load the song") { version.state.songLoadFailed && version.state.problems.contains(.songNotLoaded) }
        version.retrySongDetails()
        try await waitUntil("loaded the song") { version.state.songName == "Amazing Grace" }
        XCTAssertFalse(version.state.songLoadFailed)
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
        let content = kotlinContent("[Verse]\nfirst {ch:Am}line that goes on")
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
