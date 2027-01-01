import UIKit
import XCTest

/// The main flows through the app, on the fake ViewModels and sample data (`-fakes`), so they don't depend on
/// the network. `ios/scripts/screenshots.sh` covers the app on the real backends.
final class MainFlowsUITests: XCTestCase {
    private var app: XCUIApplication!

    /// How long to wait for something to appear: CI's iPad simulator can take several seconds to answer each
    /// query (and the app doesn't always report being idle there), so 10 seconds can mean only one or two tries
    private static let wait: TimeInterval = 30

    private var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
    }

    override func tearDown() {
        XCUIDevice.shared.orientation = .portrait
    }

    private func launch(_ arguments: String...) {
        app.launchArguments = ["-fakes"] + arguments
        app.launch()
    }

    private func text(containing fragment: String) -> XCUIElement {
        app.staticTexts.containing(NSPredicate(format: "label CONTAINS[c] %@", fragment)).firstMatch
    }

    func testTabBarShowsEveryPage() {
        launch()
        // iPad (iPadOS 18's tab bar at the top) shows the tabs as buttons named for their icons, with the last ones
        // behind "Next Page" when they don't fit; iPhone has a tab bar
        let icons = ["heart", "flame", "music.note.list", "tuningfork", "magnifyingglass"]
        for (index, icon) in icons.enumerated() {
            // the search tab has a button of its own beside the others, named Search
            let named = NSPredicate(format: "identifier == %@ OR (%@ == 'magnifyingglass' AND label == 'Search')", icon, icon)
            let item = isPad ? app.buttons.matching(named).firstMatch : app.tabBars.buttons.element(boundBy: index)
            if isPad, !item.waitForExistence(timeout: 5), app.buttons["Next Page"].exists {
                app.buttons["Next Page"].tap()
            }
            XCTAssertTrue(item.waitForExistence(timeout: Self.wait), "no tab for \(icon)")
            item.tap()
        }
    }

    /// The buttons above the keyboard type where the cursor is, and only the favorites that match stay
    func testFindingAFavorite() throws {
        try XCTSkipIf(isPad)
        launch("-tab", "favorites")
        let filter = app.buttons["Filter"].firstMatch
        XCTAssertTrue(filter.waitForExistence(timeout: Self.wait))
        filter.tap()
        let field = app.textFields["Find in Favorites"].firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: Self.wait))
        field.typeText("scarborough")
        waitUntilGone(text(containing: "Shenandoah"))
        XCTAssertTrue(text(containing: "Scarborough").exists)
        // past the edge of the screen, and only a list scrolls by itself to what's tapped
        let phrase = app.buttons["Exact phrase"].firstMatch
        let row = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: app.frame.width * 0.8, dy: phrase.frame.midY))
        row.press(forDuration: 0.05, thenDragTo: row.withOffset(CGVector(dx: -app.frame.width * 0.6, dy: 0)))
        phrase.tap()
        field.typeText("fair")
        XCTAssertEqual(field.value as? String, "scarborough \"fair\"")
        keepScreenshot("favorites-filter")
        app.buttons["Cancel"].firstMatch.tap()
        XCTAssertTrue(text(containing: "Shenandoah").waitForExistence(timeout: Self.wait))
    }

    /// A tag made in the sheet is on the song after Done
    func testTaggingASong() {
        launch("-route", "tabslite://tab/sample-shenandoah", "-openSheet", "tags")
        let field = app.textFields["Find or create a tag"].firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: Self.wait))
        field.tap()
        field.typeText("Campfire")
        app.buttons["New tag"].firstMatch.tap()
        let teal = app.buttons["Teal"].firstMatch
        XCTAssertTrue(teal.waitForExistence(timeout: Self.wait))
        teal.tap()
        keepScreenshot("tag-color")
        app.buttons["Create"].firstMatch.tap()
        waitUntilGone(teal)
        keepScreenshot("tags")
        // the keyboard has a Done of its own, which leaves the sheet open
        app.navigationBars.buttons["Done"].firstMatch.tap()
        waitUntilGone(field)
        let tags = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Tags: Campfire")).firstMatch
        XCTAssertTrue(tags.waitForExistence(timeout: Self.wait))
    }

    /// The toolbar for picked songs isn't under the tab bar, which comes back when picking ends
    func testPickedSongsToolbarInFavoritesCanBeTapped() {
        launch("-tab", "favorites")
        pickSong("Shenandoah")
        checkPickedSongsToolbar(["Playlists", "Tags", "Remove from favorites"], screenshot: "favorites-song-picked")
    }

    func testPickedSongsToolbarInAPlaylistCanBeTapped() {
        launch("-tab", "playlists", "-route", "tabslite://myplaylist/1")
        // not a favorite, so the toolbar has all its buttons
        pickSong("Oh! Susanna")
        checkPickedSongsToolbar(["Add to favorites", "Playlists", "Tags", "Remove from playlist"], screenshot: "playlist-song-picked")
    }

    /// Popular has the same rows as Favorites, whose names have room while songs are picked
    func testPickingASongInPopular() {
        launch("-tab", "popular")
        pickSong("Amazing Grace")
        keepScreenshot("popular-song-picked")
    }

    /// Starts picking songs in the list on the screen, with this one, whose row stays a few lines high
    private func pickSong(_ name: String) {
        let edit = app.buttons["Edit"].firstMatch
        XCTAssertTrue(edit.waitForExistence(timeout: Self.wait))
        let song = text(containing: name)
        XCTAssertTrue(song.waitForExistence(timeout: Self.wait), "\(name) isn't in the list")
        edit.tap()
        XCTAssertTrue(app.buttons["Done"].firstMatch.waitForExistence(timeout: Self.wait))
        song.tap()
        // a name squeezed beside the rating has a line for each letter or two, hundreds of points in all
        XCTAssertTrue(waitUntil { song.frame.height < 150 }, "\(name) is \(song.frame.height) points high")
    }

    /// Checks the toolbar for picked songs has these buttons beside Clear and all can be tapped, then clears the pick and stops picking
    private func checkPickedSongsToolbar(_ names: [String], screenshot: String) {
        let clear = app.buttons["Clear selection"].firstMatch
        XCTAssertTrue(clear.waitForExistence(timeout: Self.wait), "picking a song didn't show the toolbar")
        // other buttons have these names too, like the Playlists tab, so only those beside Clear count
        func covered() -> [String] {
            (["Clear selection"] + names).filter { name in
                !app.buttons.matching(NSPredicate(format: "label == %@", name)).allElementsBoundByIndex
                    .contains { abs($0.frame.midY - clear.frame.midY) < 30 && $0.isHittable }
            }
        }
        // the toolbar and the tab bar are animated
        let canBeTapped = waitUntil { covered().isEmpty }
        keepScreenshot(screenshot)
        XCTAssertTrue(canBeTapped, "can't be tapped: \(covered())")
        if !isPad { XCTAssertFalse(tabBarIsShown) }
        clear.tap()
        waitUntilGone(clear)
        app.buttons["Done"].firstMatch.tap()
        XCTAssertTrue(waitUntil { tabBarIsShown }, "the tab bar didn't come back")
        keepScreenshot(screenshot + "-done")
    }

    /// Whether the condition became true before the time ran out
    private func waitUntil(_ condition: () -> Bool) -> Bool {
        let deadline = Date().addingTimeInterval(Self.wait)
        while !condition() {
            if Date() > deadline { return false }
            Thread.sleep(forTimeInterval: 0.5)
        }
        return true
    }

    /// Whether the tab bar's Popular tab can be tapped (an iPad's tab bar has buttons named for their icons)
    private var tabBarIsShown: Bool {
        let popular = app.buttons.matching(NSPredicate(format: "identifier == 'flame' OR label == 'Popular'")).firstMatch
        return popular.exists && popular.isHittable
    }

    /// Frets are typed into the staff on a keyboard, which hides the fret pad until it's asked for
    func testFretsAreTypedOnAKeyboard() {
        launch("-fretPad", "-route", "tabslite://create/song-greensleeves/sample-greensleeves")
        let clearNote = app.buttons["Clear note"].firstMatch
        XCTAssertTrue(clearNote.waitForExistence(timeout: Self.wait))
        app.typeKey("7", modifierFlags: [])
        let hidden = text(containing: "fret pad hidden")
        XCTAssertTrue(hidden.waitForExistence(timeout: Self.wait), "the key didn't reach the staff")
        XCTAssertFalse(clearNote.exists)
        keepScreenshot("fret-typed-on-a-keyboard")
        app.buttons["Show"].firstMatch.tap()
        XCTAssertTrue(clearNote.waitForExistence(timeout: Self.wait))
    }

    /// Presses Esc in an app launched with `-backquoteIsEscape`, as the simulator doesn't pass on the real one
    private func pressEscape() { app.typeKey("`", modifierFlags: []) }

    /// Picking songs, ⌘A takes all of them and Esc stops
    func testAKeyboardPicksSongs() {
        launch("-backquoteIsEscape", "-tab", "favorites")
        XCTAssertTrue(app.buttons["Edit"].firstMatch.waitForExistence(timeout: Self.wait), "the favorites never loaded")
        app.buttons["Edit"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Done"].firstMatch.waitForExistence(timeout: Self.wait))
        // the simulator can lose a shortcut that's the first key an app gets, so type one that does nothing here
        app.typeKey("7", modifierFlags: [])
        app.typeKey("a", modifierFlags: .command)
        let selected = text(containing: " selected")
        XCTAssertTrue(selected.waitForExistence(timeout: Self.wait))
        keepScreenshot("all-songs-selected")
        pressEscape()
        waitUntilGone(selected)
        XCTAssertTrue(app.buttons["Edit"].firstMatch.waitForExistence(timeout: Self.wait))
    }

    func testEscapeGoesBackFromAPlaylist() {
        launch("-backquoteIsEscape", "-tab", "playlists", "-route", "tabslite://myplaylist/1")
        let edit = app.buttons["Edit"].firstMatch
        XCTAssertTrue(edit.waitForExistence(timeout: Self.wait))
        pressEscape()
        waitUntilGone(edit)
    }

    /// Esc closes a tab, whose page turner has the keyboard
    func testEscapeClosesATab() throws {
        // on an iPad the tab is beside the list
        try XCTSkipIf(isPad)
        launch("-backquoteIsEscape", "-tab", "favorites", "-route", "tabslite://tab/sample-amazing-grace")
        let simplify = app.buttons["Simplify"].firstMatch
        XCTAssertTrue(simplify.waitForExistence(timeout: Self.wait))
        pressEscape()
        waitUntilGone(simplify)
    }

    /// Waits until the song's first verse starts at an x for which `isRight` is true
    private func waitForVerse(_ isRight: @escaping (CGFloat) -> Bool) {
        let verse = text(containing: "Verse")
        let moved = NSPredicate { _, _ in verse.exists && isRight(verse.frame.minX) }
        let result = XCTWaiter().wait(for: [XCTNSPredicateExpectation(predicate: moved, object: nil)], timeout: Self.wait)
        XCTAssertEqual(result, .completed, "the song starts at \(verse.frame.minX)")
    }

    /// On an iPad in landscape with the list hidden there's room for two columns, and fitting the song shows all of it
    func testASongInColumnsFitsOnThePage() throws {
        try XCTSkipUnless(isPad)
        XCUIDevice.shared.orientation = .landscapeLeft
        launch("-columns", "2", "-route", "tabslite://entry/1")
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: Self.wait))
        app.buttons["Hide the list"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Show the list"].firstMatch.waitForExistence(timeout: Self.wait))
        waitForVerse { $0 < 100 }
        keepScreenshot("ipad-two-columns")
        app.buttons["Show the list"].firstMatch.tap()
        waitForVerse { $0 > 300 }
        launch("-columns", "2", "-fitSong", "-route", "tabslite://entry/1")
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: Self.wait))
        app.buttons["Hide the list"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Show the list"].firstMatch.waitForExistence(timeout: Self.wait))
        waitForVerse { $0 < 100 }
        keepScreenshot("ipad-two-columns-fitted")
    }

    /// Turning on Fit song on page sizes the song, and says so when it's too long
    func testFittingTheSongFromTheSheet() throws {
        try XCTSkipIf(isPad)
        launch("-openSheet", "textAndLayout", "-route", "tabslite://tab/sample-amazing-grace")
        let fit = app.switches["Fit song on page"].firstMatch
        XCTAssertTrue(fit.waitForExistence(timeout: Self.wait))
        // the middle of the row does nothing, only the switch itself
        fit.coordinate(withNormalizedOffset: CGVector(dx: 0.92, dy: 0.5)).tap()
        expectation(for: NSPredicate(format: "value == %@", "1"), evaluatedWith: fit)
        waitForExpectations(timeout: Self.wait)
        keepScreenshot("text-and-layout")
        app.buttons["Done"].firstMatch.tap()
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: Self.wait))
        keepScreenshot("fitted-song")
    }

    /// Picking an easier key from the one under the title transposes the tab and says the capo for the original key
    func testPickingAnEasierKey() {
        launch("-route", "tabslite://tab/sample-when-the-saints")
        let key = app.buttons["tab-key"].firstMatch
        XCTAssertTrue(key.waitForExistence(timeout: Self.wait))
        XCTAssertEqual(key.label, "Key: B · Easier: A")
        key.tap()
        let easier = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Key of A (-2)")).firstMatch
        XCTAssertTrue(easier.waitForExistence(timeout: Self.wait))
        keepScreenshot("easier-keys")
        easier.tap()
        waitUntilGone(easier)
        XCTAssertEqual(key.label, "Key: A · Capo 2 for B")
        keepScreenshot("easier-key-picked")
    }

    /// The menu's view modes leave out the chords, and say which one is chosen
    func testShowingOnlyTheLyrics() throws {
        // CI's iPad simulator can close a menu before its submenu is found
        try XCTSkipIf(isPad)
        launch("-route", "tabslite://tab/sample-amazing-grace")
        let simplify = app.buttons["Simplify"].firstMatch
        XCTAssertTrue(simplify.waitForExistence(timeout: Self.wait))
        app.navigationBars.buttons["More"].firstMatch.tap()
        let viewMode = app.buttons["View mode: Chords and lyrics"].firstMatch
        XCTAssertTrue(viewMode.waitForExistence(timeout: Self.wait))
        viewMode.tap()
        let lyricsOnly = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Lyrics only")).firstMatch
        XCTAssertTrue(lyricsOnly.waitForExistence(timeout: Self.wait))
        keepScreenshot("view-modes")
        lyricsOnly.tap()
        waitUntilGone(simplify)
        XCTAssertTrue(text(containing: "Verse").exists)
        keepScreenshot("lyrics-only")
    }

    func testSettingsOpenFromTheGearAndClose() {
        launch()
        let settings = app.buttons["Settings"].firstMatch
        XCTAssertTrue(settings.waitForExistence(timeout: Self.wait), "Favorites has no Settings button")
        settings.tap()
        let advanced = app.buttons["Advanced settings"].firstMatch
        XCTAssertTrue(advanced.waitForExistence(timeout: Self.wait), "the settings didn't open")
        app.buttons["Done"].firstMatch.tap()
        waitUntilGone(advanced)
    }

    /// With the bars hidden and the autoscroll button invisible, tapping the tab brings them back, which is the only
    /// way to stop
    func testTappingTheTabShowsTheHiddenAutoscrollButton() throws {
        // they hide again after 4 seconds, which can pass before the CI iPad simulator answers a query
        try XCTSkipIf(isPad)
        launch("-pro", "-hiddenAutoscroll", "-route", "tabslite://tab/sample-amazing-grace")
        let play = app.buttons["Play"].firstMatch
        XCTAssertTrue(play.waitForExistence(timeout: Self.wait))
        let button = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: play.frame.midX, dy: play.frame.midY))
        play.tap()
        let back = app.navigationBars.buttons.firstMatch
        expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: back)
        waitForExpectations(timeout: Self.wait)

        // tapped by its place: looking for the pause button takes CI's simulator longer than it stays. While it's
        // hidden, a tap there goes through to the tab, so this only pauses if the first tap showed it.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.8)).tap()
        button.tap()
        XCTAssertTrue(play.waitForExistence(timeout: Self.wait), "tapping the tab didn't show the pause button")
    }

    /// On an iPad in landscape: the tab beside the list, then with the list hidden to play
    func testTheListBesideTheTabHides() throws {
        try XCTSkipUnless(isPad)
        XCUIDevice.shared.orientation = .landscapeLeft
        launch("-route", "tabslite://entry/1")
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: Self.wait))
        keepScreenshot("ipad-landscape-list-and-tab")
        app.buttons["Hide the list"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Show the list"].firstMatch.waitForExistence(timeout: Self.wait))
        keepScreenshot("ipad-landscape-tab")
    }

    func testSearchResultLeadsToItsVersions() {
        launch("-route", "tabslite://search/amazing%20grace")
        let song = app.staticTexts["Amazing Grace"].firstMatch
        XCTAssertTrue(song.waitForExistence(timeout: Self.wait))
        song.tap()
        let versions = text(containing: "good for beginners")
        // the iPad simulator can drop a tap while the app is still settling, so tap once more if nothing opened
        if !versions.waitForExistence(timeout: Self.wait), song.exists {
            song.tap()
        }
        XCTAssertTrue(versions.waitForExistence(timeout: Self.wait))
    }

    /// Search leaves out the kinds of tab that aren't picked, which are all but chords at first
    func testASongWithOnlyTabsIsFoundBySearchingAllKinds() {
        launch("-route", "tabslite://search/greensleeves")
        let searchAll = app.buttons["Search all kinds of tab"]
        XCTAssertTrue(searchAll.waitForExistence(timeout: Self.wait))
        keepScreenshot("search-no-results")
        searchAll.tap()
        let song = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "Greensleeves")).firstMatch
        XCTAssertTrue(song.waitForExistence(timeout: Self.wait))
        keepScreenshot("search-all-kinds")
    }

    /// On a playlist that isn't shared yet: one that is opens its share sheet, with Pro or not
    func testSharingAPlaylistSaysItNeedsPro() {
        launch("-tab", "playlists", "-route", "tabslite://myplaylist/3")
        let more = app.navigationBars.buttons["More"].firstMatch
        XCTAssertTrue(more.waitForExistence(timeout: Self.wait))
        more.tap()
        let share = app.buttons["Share playlist"].firstMatch
        XCTAssertTrue(share.waitForExistence(timeout: Self.wait))
        share.tap()
        expectProNeeded("Sharing playlists needs Tabs Lite Pro.", screenshot: "pro-needed-share")
    }

    /// Signed out, a star asks to sign in, and the rating is given once the user has
    func testRatingSignedOutSignsInFirst() {
        launch("-signedOut", "-route", "tabslite://tab/sample-amazing-grace")
        let details = app.buttons["tab-details"].firstMatch
        XCTAssertTrue(details.waitForExistence(timeout: Self.wait))
        details.tap()
        let stars = app.buttons["Rate 4 stars"].firstMatch
        XCTAssertTrue(stars.waitForExistence(timeout: Self.wait))
        stars.tap()
        let google = app.buttons["Sign in with Google"].firstMatch
        XCTAssertTrue(google.waitForExistence(timeout: Self.wait))
        keepScreenshot("sign-in-to-rate")
        google.tap()
        waitUntilGone(google)
        XCTAssertTrue(stars.waitForExistence(timeout: Self.wait))
        XCTAssertTrue(stars.isSelected, "the rating wasn't given after signing in")
    }

    /// Signed out, a note is saved on the device, and the popup that offers to sync it can be told not to ask again
    func testNoteSignedOutCanStayOnTheDevice() {
        launch("-signedOut", "-route", "tabslite://tab/sample-susanna")
        let details = app.buttons["tab-details"].firstMatch
        XCTAssertTrue(details.waitForExistence(timeout: Self.wait))
        details.tap()
        let add = app.buttons["Add note"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: Self.wait))
        add.tap()
        let field = app.descendants(matching: .any).matching(NSPredicate(format: "placeholderValue == %@", "Only you can see this note")).firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: Self.wait))
        field.tap()
        field.typeText("Capo 2")
        app.buttons["Save"].firstMatch.tap()
        let onDevice = app.buttons["Save only on this device"].firstMatch
        XCTAssertTrue(onDevice.waitForExistence(timeout: Self.wait))
        keepScreenshot("note-signed-out")
        onDevice.tap()
        waitUntilGone(onDevice)
        // the note is a button, which hides the text in it
        let note = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", "Capo 2")).firstMatch
        XCTAssertTrue(note.waitForExistence(timeout: Self.wait))
    }

    /// The menu that picks the instrument can't show the alert itself, so the sheet it's in does
    func testAProInstrumentSaysItNeedsPro() {
        launch("-route", "tabslite://tab/sample-amazing-grace", "-openChord", "G")
        let settings = app.buttons["Chord settings"].firstMatch
        XCTAssertTrue(settings.waitForExistence(timeout: Self.wait))
        settings.tap()
        let instruments = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Instrument")).firstMatch
        XCTAssertTrue(instruments.waitForExistence(timeout: Self.wait))
        instruments.tap()
        let tenorBanjo = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Tenor banjo")).firstMatch
        XCTAssertTrue(tenorBanjo.waitForExistence(timeout: Self.wait))
        tenorBanjo.tap()
        expectProNeeded("This instrument needs Tabs Lite Pro.", screenshot: "pro-needed-instrument")
    }

    /// Checks for the alert that says `message`, and that Get Pro in it opens the account screen
    private func expectProNeeded(_ message: String, screenshot: String) {
        XCTAssertTrue(app.alerts.staticTexts[message].waitForExistence(timeout: Self.wait))
        keepScreenshot(screenshot)
        app.alerts.buttons["Get Pro"].tap()
        XCTAssertTrue(app.navigationBars.matching(NSPredicate(format: "identifier BEGINSWITH %@", "Account")).firstMatch.waitForExistence(timeout: Self.wait))
    }

    func testTabLinkShowsTheTab() {
        launch("-route", "tabslite://tab/sample-amazing-grace")
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: Self.wait))
    }

    /// From the settings: a draft can be deleted and put back, and opens where it was left
    func testDraftsAreListedDeletedAndOpened() {
        launch("-drafts", "-tab", "settings")
        let link = app.buttons["settings-drafts"].firstMatch
        for _ in 0..<4 where !(link.waitForExistence(timeout: 5) && link.isHittable) { app.swipeUp() }
        link.tap()
        let draft = text(containing: "Woke up this morning")
        XCTAssertTrue(draft.waitForExistence(timeout: Self.wait), "the drafts didn't open")
        keepScreenshot("drafts")
        app.buttons["Delete draft: No song picked yet"].firstMatch.tap()
        waitUntilGone(draft)
        app.buttons["Undo"].firstMatch.tap()
        XCTAssertTrue(draft.waitForExistence(timeout: Self.wait), "the draft wasn't put back")
        draft.tap()
        XCTAssertTrue(text(containing: "carrying on from your saved draft").waitForExistence(timeout: Self.wait), "the draft didn't open")
    }

    /// A draft of a tab that has changed since can be replaced with the tab as it is now, once the user says so
    func testLoadingTheLatestVersionOfADraftsTab() {
        launch("-drafts", "-tabChangedSinceDraft", "-route", "tabslite://settings/drafts")
        let draft = text(containing: "Fix to a tab")
        XCTAssertTrue(draft.waitForExistence(timeout: Self.wait), "the drafts didn't open")
        draft.tap()
        let load = app.buttons["Load latest version"].firstMatch
        XCTAssertTrue(load.waitForExistence(timeout: Self.wait), "the draft didn't say its tab changed")
        keepScreenshot("editor-tab-changed")
        load.tap()
        let discard = app.buttons["Discard"].firstMatch
        XCTAssertTrue(discard.waitForExistence(timeout: Self.wait), "it didn't ask first")
        keepScreenshot("editor-load-latest")
        discard.tap()
        waitUntilGone(load)
    }

    /// The review sheet loads the song's details again after they failed to load
    func testRetryingTheSongsDetails() {
        launch("-songLoadFails", "-route", "tabslite://create/song-amazing-grace/sample-amazing-grace")
        let review = app.buttons["Review and submit"].firstMatch
        XCTAssertTrue(review.waitForExistence(timeout: Self.wait))
        review.tap()
        let tryAgain = app.buttons["Try again"].firstMatch
        XCTAssertTrue(tryAgain.waitForExistence(timeout: Self.wait))
        keepScreenshot("editor-song-not-loaded")
        tryAgain.tap()
        waitUntilGone(tryAgain)
    }

    /// The song's other kinds of tab are in closed sections under the versions of the tab's own kind
    func testVersionsOfOtherKindsCanBeOpened() {
        launch("-route", "tabslite://tab/sample-amazing-grace", "-openSheet", "versions")
        XCTAssertTrue(app.staticTexts["Chords (3)"].firstMatch.waitForExistence(timeout: Self.wait))
        XCTAssertTrue(app.staticTexts["Version 1 · Ukulele"].firstMatch.exists)
        app.staticTexts["Guitar tabs (1)"].firstMatch.tap()
        XCTAssertTrue(text(containing: "Intermediate").waitForExistence(timeout: Self.wait))
        keepScreenshot("versions")
    }

    func testAnArtistsSongsStartWithASearchForThem() {
        launch("-route", "tabslite://tab/sample-scarborough")
        let artist = app.buttons["Traditional"].firstMatch
        XCTAssertTrue(artist.waitForExistence(timeout: Self.wait))
        artist.tap()
        let field = app.searchFields.matching(NSPredicate(format: "value == %@", "artist:\"Traditional\"")).firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: Self.wait))
        XCTAssertTrue(text(containing: "Shenandoah").waitForExistence(timeout: Self.wait))
        keepScreenshot("artist-songs")
    }

    /// The next song replaces the one showing, in the same place in the navigation stack
    func testNextShowsThePlaylistsNextSong() {
        // Favorites: Amazing Grace, then Scarborough Fair, by what their descriptions say
        launch("-route", "tabslite://entry/1")
        XCTAssertTrue(text(containing: "Simple open chords").waitForExistence(timeout: Self.wait))
        app.buttons["Next"].firstMatch.tap()
        XCTAssertTrue(text(containing: "Dorian feel").waitForExistence(timeout: Self.wait), "the next song didn't open")
        XCTAssertFalse(text(containing: "Simple open chords").exists)
    }

    /// In landscape the pinned chords go down the side, and dragging their edge makes them more chords wide
    func testPinnedChordsAreResizedInLandscape() throws {
        // an iPad shows the tab beside the list, which leaves it too narrow for them to go down the side
        try XCTSkipIf(isPad)
        XCUIDevice.shared.orientation = .landscapeLeft
        launch("-pinChords", "-route", "tabslite://tab/sample-amazing-grace")
        let handle = app.descendants(matching: .any).matching(identifier: "pinned-chords-width").firstMatch
        XCTAssertTrue(handle.waitForExistence(timeout: Self.wait), "the pinned chords aren't at the side")
        XCTAssertEqual(handle.value as? String, "1 chord wide")
        keepScreenshot("pinned-chords-landscape")

        // a chord and the space beside it are 68 points
        let start = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        start.press(forDuration: 0.2, thenDragTo: start.withOffset(CGVector(dx: -136, dy: 0)))
        expectation(for: NSPredicate(format: "value == %@", "3 chords wide"), evaluatedWith: handle)
        waitForExpectations(timeout: Self.wait)
        keepScreenshot("pinned-chords-landscape-wide")

        // the tab still scrolls beside them. Dragged on the tab itself: `swipeUp()` did nothing on iOS 26,
        // where the tab bar floats over the middle of the screen.
        let description = text(containing: "Simple open chords")
        let top = description.frame.minY
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.7))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.2)))
        XCTAssertLessThan(description.frame.minY, top - 50, "the tab didn't scroll")
        keepScreenshot("pinned-chords-landscape-scrolled")

        // dragged shut, past the last chord, they're unpinned (ANDROID-71)
        let edge = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        edge.press(forDuration: 0.2, thenDragTo: edge.withOffset(CGVector(dx: 250, dy: 0)))
        expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: handle)
        waitForExpectations(timeout: Self.wait)
    }

    /// Dragging the edge of the chords pinned above the tab makes them more rows tall
    func testPinnedChordsAreResizedInPortrait() throws {
        // an iPad in the simulator can be in either orientation, and there's room for more rows
        try XCTSkipIf(isPad)
        launch("-pinChords", "-route", "tabslite://tab/sample-amazing-grace")
        let handle = app.descendants(matching: .any).matching(identifier: "pinned-chords-height").firstMatch
        XCTAssertTrue(handle.waitForExistence(timeout: Self.wait), "the pinned chords aren't above the tab")
        XCTAssertEqual(handle.value as? String, "1 row")

        // a chord and the space below it are 100 points
        let start = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        start.press(forDuration: 0.2, thenDragTo: start.withOffset(CGVector(dx: 0, dy: 100)))
        expectation(for: NSPredicate(format: "value == %@", "2 rows"), evaluatedWith: handle)
        waitForExpectations(timeout: Self.wait)
        keepScreenshot("pinned-chords-two-rows")

        // dragged shut, they're unpinned
        let edge = handle.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        edge.press(forDuration: 0.2, thenDragTo: edge.withOffset(CGVector(dx: 0, dy: -210)))
        expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: handle)
        waitForExpectations(timeout: Self.wait)
    }

    /// While following chords, a tap on a chord goes there, and a long press lists the line's chords to open
    func testTappingAChordMovesTheFollowedPosition() throws {
        // the panel covers less of an iPad, whose tab is laid out otherwise
        try XCTSkipIf(isPad)
        launch("-chordCalibration", "calibrating", "-route", "tabslite://tab/sample-amazing-grace")
        allowMicrophoneIfAsked()
        XCTAssertTrue(text(containing: "Now: G").waitForExistence(timeout: Self.wait), "the calibration panel isn't shown")
        let chord = app.descendants(matching: .any).matching(NSPredicate(format: "label == 'C' AND (elementType == %lu OR elementType == %lu)", XCUIElement.ElementType.link.rawValue, XCUIElement.ElementType.button.rawValue)).firstMatch
        XCTAssertTrue(chord.waitForExistence(timeout: Self.wait), "the tab's chords can't be tapped")
        chord.tap()
        XCTAssertTrue(text(containing: "Now: C").waitForExistence(timeout: Self.wait), "the tap didn't move the position")
        XCTAssertTrue(text(containing: "Long press a chord").waitForExistence(timeout: Self.wait), "nothing says how to open a chord")
        keepScreenshot("follow-tapped-chord")

        chord.press(forDuration: 1.5)
        let chart = app.collectionViews.buttons["D"].firstMatch
        XCTAssertTrue(chart.waitForExistence(timeout: Self.wait), "the long press didn't list the line's chords")
        keepScreenshot("follow-chord-menu")
        chart.tap()
        XCTAssertTrue(app.navigationBars["D"].waitForExistence(timeout: Self.wait), "the chord's chart didn't open")
    }

    /// Opening a sheet lays the tab out again, which must not go on forever
    func testASheetOpensOverThePinnedChordsInLandscape() throws {
        try XCTSkipIf(isPad)
        XCUIDevice.shared.orientation = .landscapeLeft
        launch("-pinChords", "-route", "tabslite://tab/sample-amazing-grace", "-openSheet", "simplify")
        XCTAssertTrue(app.sliders.firstMatch.waitForExistence(timeout: Self.wait), "the simplify sheet didn't open")
    }

    /// Text that wraps draws the dots under its simplified chords itself, which mustn't keep them from being tapped
    func testASimplifiedChordInPlainTextOpensItsSheet() throws {
        try XCTSkipIf(isPad)
        launch("-simplifyLevel", "0", "-route", "tabslite://tab/sample-scarborough")
        XCTAssertTrue(text(containing: "arpeggios").waitForExistence(timeout: Self.wait))
        keepScreenshot("simplified-chord-in-text")
        // "Fingerpick the A arpeggios" comes after every line of lyrics
        let chords = app.links.matching(NSPredicate(format: "label == 'A'"))
        XCTAssertGreaterThan(chords.count, 0, "no links for the simplified chords")
        chords.element(boundBy: chords.count - 1).tap()
        XCTAssertTrue(app.buttons["Am · In the tab"].waitForExistence(timeout: Self.wait), "the chord sheet didn't open")
    }

    /// Screenshots CI uploads with the others (`ios.yml`), for what `screenshots.sh` can't do, like turning the phone
    private func keepScreenshot(_ name: String) {
        // the screen's, since the app's is cut off when the phone is turned
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    /// A playlist's row on the Playlists page (`SampleData`'s "Campfire"), whose label has its title and
    /// description. `-tab` opens the page directly, so this works with the iPhone's tab bar and the iPad's sidebar.
    private func campfireRow(containing fragment: String = "Campfire") -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS[c] %@ AND label CONTAINS[c] %@", "Campfire", fragment)).firstMatch
    }

    /// Opens a playlist and checks it shows its title and description, then that opening it, Edit and Done, and
    /// going back leave them as they were. The fake playlist's state arrives a moment after the screen opens, as
    /// the real ViewModel's does, so fields seeded from the empty first state would save over the playlist.
    func testPlaylistOpensFromThePlaylistsPage() {
        launch("-tab", "playlists")
        let row = campfireRow()
        XCTAssertTrue(row.waitForExistence(timeout: Self.wait), "the Campfire playlist isn't on the Playlists page")
        row.tap()

        let title = app.textFields.matching(NSPredicate(format: "value == %@", "Campfire")).firstMatch
        XCTAssertTrue(title.waitForExistence(timeout: Self.wait), "the playlist's title isn't shown")
        let description = app.descendants(matching: .any).matching(NSPredicate(format: "value == %@", "Easy songs everyone knows")).firstMatch
        XCTAssertTrue(description.waitForExistence(timeout: Self.wait), "the playlist's description isn't shown")

        let edit = app.navigationBars.buttons["Edit"]
        XCTAssertTrue(edit.waitForExistence(timeout: Self.wait))
        edit.tap()
        app.navigationBars.buttons["Done"].tap()
        XCTAssertTrue(title.waitForExistence(timeout: Self.wait), "Edit and Done changed the playlist's title")

        app.navigationBars.buttons["Playlists"].firstMatch.tap()
        XCTAssertTrue(campfireRow(containing: "Easy songs everyone knows").waitForExistence(timeout: Self.wait), "opening the playlist changed its title or description")
    }

    /// Only the playlist's songs that match what's typed stay, until Cancel shows them all again
    func testFindingASongInAPlaylist() {
        launch("-tab", "playlists")
        let row = campfireRow()
        XCTAssertTrue(row.waitForExistence(timeout: Self.wait))
        row.tap()
        let title = app.textFields.matching(NSPredicate(format: "value == %@", "Campfire")).firstMatch
        XCTAssertTrue(title.waitForExistence(timeout: Self.wait))
        app.navigationBars.buttons["Filter"].firstMatch.tap()
        let field = app.textFields["Find in this playlist"].firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: Self.wait))
        field.typeText("grace")
        XCTAssertTrue(text(containing: "Amazing Grace").waitForExistence(timeout: Self.wait))
        keepScreenshot("playlist-filter")

        field.typeText("x")
        XCTAssertTrue(app.staticTexts["No songs match"].firstMatch.waitForExistence(timeout: Self.wait))
        app.buttons["Cancel"].firstMatch.tap()
        XCTAssertTrue(title.waitForExistence(timeout: Self.wait), "Cancel didn't bring the title back")
        XCTAssertTrue(text(containing: "Amazing Grace").exists)
    }

    /// Only the playlists that match what's typed stay, until Cancel shows them all again
    func testFindingAPlaylist() {
        launch("-tab", "playlists")
        let filter = app.buttons["Filter"].firstMatch
        XCTAssertTrue(filter.waitForExistence(timeout: Self.wait), "the Playlists page has no Filter button")
        filter.tap()
        let field = app.textFields["Search playlists"].firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: Self.wait))
        field.typeText("easy")
        let wedding = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Wedding set")).firstMatch
        waitUntilGone(wedding)
        XCTAssertTrue(campfireRow().exists)
        keepScreenshot("playlists-filter")

        field.typeText("x")
        XCTAssertTrue(app.staticTexts["No playlists match your search."].firstMatch.waitForExistence(timeout: Self.wait))
        keepScreenshot("playlists-filter-no-results")

        app.buttons["Cancel"].firstMatch.tap()
        XCTAssertTrue(wedding.waitForExistence(timeout: Self.wait), "Cancel didn't show every playlist again")
        XCTAssertFalse(field.exists)
    }

    /// Recently played opens from the Playlists page, and deleting it can be undone there
    func testDeletingRecentlyPlayedCanBeUndone() {
        launch("-tab", "playlists")
        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Recently played")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: Self.wait), "Recently played isn't on the Playlists page")
        keepScreenshot("playlists-with-saved-search")
        row.tap()
        XCTAssertTrue(app.staticTexts["Amazing Grace"].firstMatch.waitForExistence(timeout: Self.wait), "the song played last isn't listed")

        app.navigationBars.buttons["More options"].firstMatch.tap()
        app.buttons["Delete"].firstMatch.tap()
        let confirm = app.alerts.buttons["Delete"].firstMatch
        XCTAssertTrue(confirm.waitForExistence(timeout: Self.wait), "deleting doesn't ask first")
        confirm.tap()

        let undo = app.buttons["Undo"].firstMatch
        XCTAssertTrue(undo.waitForExistence(timeout: Self.wait), "deleting can't be undone")
        waitUntilGone(row)
        undo.tap()
        XCTAssertTrue(row.waitForExistence(timeout: Self.wait), "Undo didn't bring it back")
    }

    /// While casting, the toolbar leaves room for the title, so favoriting and adding to a playlist are in the menu
    func testCastRemoteHasFavoriteAndPlaylistsInItsMenu() {
        launch("-pro", "-casting", "-route", "tabslite://tab/sample-amazing-grace")
        let menu = app.buttons["More"].firstMatch
        XCTAssertTrue(menu.waitForExistence(timeout: Self.wait))
        XCTAssertFalse(app.navigationBars.buttons["Playlists"].exists)
        menu.tap()
        let remove = app.buttons["Remove from favorites"]
        XCTAssertTrue(remove.waitForExistence(timeout: Self.wait))
        XCTAssertTrue(app.buttons["Playlists"].exists)
        remove.tap()
        waitUntilGone(remove)
        menu.tap()
        XCTAssertTrue(app.buttons["Add to favorites"].waitForExistence(timeout: Self.wait))
    }

    /// The Cast button's picker connects to a TV browser with the code it shows, and closes
    func testCastsToATvBrowserWithItsCode() {
        launch("-pro", "-route", "tabslite://tab/sample-amazing-grace")
        let cast = app.buttons["castButton"].firstMatch
        XCTAssertTrue(cast.waitForExistence(timeout: Self.wait))
        cast.tap()
        let code = app.textFields["castCode"]
        XCTAssertTrue(code.waitForExistence(timeout: Self.wait))
        XCTAssertTrue(app.buttons["Bedroom"].exists)
        code.tap()
        code.typeText("ABC234")
        app.buttons["Connect"].tap()
        waitUntilGone(code)
        XCTAssertTrue(text(containing: "Showing on TV").waitForExistence(timeout: Self.wait))
    }

    /// The message offering to calibrate chord following opens the calibration panel
    func testMessageOffersToCalibrateChordFollowing() throws {
        // the message hides after 10 seconds, which can pass before the CI iPad simulator answers a query
        try XCTSkipIf(isPad)
        launch("-chordCalibration", "offered", "-route", "tabslite://tab/sample-amazing-grace")
        let calibrate = app.buttons["Calibrate"]
        XCTAssertTrue(calibrate.waitForExistence(timeout: Self.wait), "the message doesn't offer to calibrate")
        calibrate.tap()
        allowMicrophoneIfAsked()
        XCTAssertTrue(app.buttons["Next chord"].waitForExistence(timeout: Self.wait), "the calibration panel didn't open")
    }

    /// The calibration panel's Done finishes once there are enough chord changes
    func testCalibratingChordFollowing() {
        launch("-chordCalibration", "calibrating", "-route", "tabslite://tab/sample-amazing-grace")
        allowMicrophoneIfAsked()
        let next = app.buttons["Next chord"]
        XCTAssertTrue(next.waitForExistence(timeout: Self.wait), "the calibration panel isn't shown")
        keepScreenshot("chord-calibration")
        let done = app.buttons["Done"]
        XCTAssertFalse(done.isEnabled, "Done is enabled before there's enough to calibrate from")
        // the fakes start two chord changes in, and need six
        for _ in 0..<4 {
            next.tap()
            // or too little is heard of each chord to calibrate from
            Thread.sleep(forTimeInterval: 1)
        }
        // it also needs 20 seconds of sound, which a debug build doesn't hear much faster
        XCTAssertTrue(text(containing: "Tap Done").waitForExistence(timeout: 2 * Self.wait))
        XCTAssertTrue(done.isEnabled)
        done.tap()
        // the fakes' microphone only hears noise
        XCTAssertTrue(text(containing: "improve chord following").waitForExistence(timeout: Self.wait))
        XCTAssertFalse(next.exists)
    }

    /// Following chords asks for the microphone, unless the simulator already allowed it
    private func allowMicrophoneIfAsked() {
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
    }

    // MARK: sharing with people

    /// `SampleData.inviteSecret`: the fakes' invite secret
    private let inviteSecret = "fakeInviteSecret0123456789abcdefghijklmnopq"

    private func waitUntilGone(_ element: XCUIElement) {
        expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: element)
        waitForExpectations(timeout: Self.wait)
    }

    func testInviteLinkJoinsAPrivateTab() {
        launch("-route", "tabslite://tab/sample-river-pray?invite=\(inviteSecret)")
        let join = app.buttons["join-button"]
        XCTAssertTrue(join.waitForExistence(timeout: Self.wait))
        // the name starts as the account's
        XCTAssertEqual(app.textFields["join-name"].value as? String, "Sam")
        join.tap()
        waitUntilGone(join)
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: Self.wait))
    }

    func testClosedJoinSheetReopensFromThePlaylist() {
        launch("-route", "tabslite://playlist/c4010000000000000000000000000006?invite=\(inviteSecret)")
        let join = app.buttons["join-button"]
        XCTAssertTrue(join.waitForExistence(timeout: Self.wait))
        app.buttons["Close"].firstMatch.tap()
        waitUntilGone(join)
        // the playlist can't be read until the user joins it
        let reopen = app.buttons["Join"]
        XCTAssertTrue(reopen.waitForExistence(timeout: Self.wait))
        reopen.tap()
        XCTAssertTrue(join.waitForExistence(timeout: Self.wait))
        join.tap()
        XCTAssertTrue(text(containing: "Choir practice").waitForExistence(timeout: Self.wait))
    }

    func testAuthorRemovesSomeoneFromAPrivateTab() {
        launch("-pro", "-route", "tabslite://tab/sample-wayfaring-stranger", "-openSheet", "shareTab")
        let ada = app.buttons["Remove Ada"]
        XCTAssertTrue(ada.waitForExistence(timeout: Self.wait))
        XCTAssertTrue(app.buttons["Remove Grace"].exists)
        ada.tap()
        // it asks first
        let remove = app.buttons["Remove"]
        XCTAssertTrue(remove.waitForExistence(timeout: Self.wait))
        remove.tap()
        waitUntilGone(ada)
        XCTAssertTrue(app.buttons["Remove Grace"].exists)
    }

    /// The author's private tab is submitted once they've confirmed, and the review can be cancelled
    func testSubmittingAPrivateTabForReview() {
        launch("-route", "tabslite://tab/sample-wayfaring-stranger")
        let submit = app.buttons["tab-submit"].firstMatch
        XCTAssertTrue(submit.waitForExistence(timeout: Self.wait))
        keepScreenshot("own-private-tab")
        submit.tap()
        let confirm = app.alerts.buttons["Submit for review"].firstMatch
        XCTAssertTrue(confirm.waitForExistence(timeout: Self.wait), "it didn't ask first")
        keepScreenshot("own-tab-submit")
        confirm.tap()
        let cancelReview = app.buttons["Cancel review"].firstMatch
        XCTAssertTrue(cancelReview.waitForExistence(timeout: Self.wait))
        keepScreenshot("own-tab-under-review")
        cancelReview.tap()
        XCTAssertTrue(submit.waitForExistence(timeout: Self.wait))
        app.buttons["tab-status"].firstMatch.tap()
        XCTAssertTrue(app.alerts["Private tab"].waitForExistence(timeout: Self.wait))
        keepScreenshot("own-tab-info")
    }

    func testAnAdminPublishesTheirPrivateTab() {
        launch("-admin", "-route", "tabslite://tab/sample-wayfaring-stranger")
        let publish = app.buttons["tab-submit"].firstMatch
        XCTAssertTrue(publish.waitForExistence(timeout: Self.wait))
        XCTAssertEqual(publish.label, "Publish")
        keepScreenshot("own-tab-admin")
        publish.tap()
        let confirm = app.alerts.buttons["Publish"].firstMatch
        XCTAssertTrue(confirm.waitForExistence(timeout: Self.wait), "it didn't ask first")
        confirm.tap()
        waitUntilGone(app.buttons["tab-status"].firstMatch)
    }

    /// Deleting a private tab from the menu asks first, then closes its screen
    func testDeletingAPrivateTab() throws {
        // CI's iPad simulator can close a menu before its submenu is found
        try XCTSkipIf(isPad)
        launch("-route", "tabslite://tab/sample-wayfaring-stranger")
        let status = app.buttons["tab-status"].firstMatch
        XCTAssertTrue(status.waitForExistence(timeout: Self.wait))
        app.navigationBars.buttons["More"].firstMatch.tap()
        let edit = app.buttons["Edit tab"].firstMatch
        XCTAssertTrue(edit.waitForExistence(timeout: Self.wait))
        edit.tap()
        let delete = app.buttons["Delete tab"].firstMatch
        XCTAssertTrue(delete.waitForExistence(timeout: Self.wait))
        keepScreenshot("own-tab-menu")
        delete.tap()
        let confirm = app.alerts.buttons["Delete tab"].firstMatch
        XCTAssertTrue(confirm.waitForExistence(timeout: Self.wait), "it didn't ask first")
        keepScreenshot("own-tab-delete")
        confirm.tap()
        waitUntilGone(status)
        XCTAssertFalse(text(containing: "Wayfaring").exists)
    }

    func testPlaylistShareSheetListsWhoItsSharedWith() {
        launch("-pro", "-tab", "playlists", "-route", "tabslite://myplaylist/2", "-openSheet", "sharePlaylist")
        let ben = app.buttons["Remove Ben"]
        XCTAssertTrue(ben.waitForExistence(timeout: Self.wait))
        ben.tap()
        // it asks first
        let remove = app.buttons["Remove"]
        XCTAssertTrue(remove.waitForExistence(timeout: Self.wait))
        remove.tap()
        waitUntilGone(ben)
        XCTAssertTrue(app.buttons["Remove Grace"].exists)
    }
}
