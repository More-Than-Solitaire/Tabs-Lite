import UIKit
import XCTest

/// The main flows through the app, on the fake ViewModels and sample data (`-fakes`), so they don't depend on
/// the network. `ios/scripts/screenshots.sh` covers the app on the real backends.
///
/// Launching takes about 10 seconds and each tap 1 to 3, so a test goes through several screens, and only checks what the unit
/// tests can't: that the screens open and what's on them can be used.
final class MainFlowsUITests: XCTestCase {
    private var app: XCUIApplication!

    /// How long to wait for something to appear: CI's iPad simulator can take several seconds to answer each
    /// query (and the app doesn't always report being idle there), so 10 seconds can mean only one or two tries
    private static let wait: TimeInterval = 30

    private var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    /// The tests that run on an iPad: the ones about its own layouts, or where the tab bar, toolbars, and lists beside
    /// tabs differ. The others only repeat there what they check on the iPhone.
    private static let iPadTests: Set<Selector> = [
        #selector(testTabBarShowsEveryPageAndTheSettings),
        #selector(testPlaylistIsFoundFilteredAndPickedFrom),
        #selector(testSearchLeadsToATabAndItsArtist),
        #selector(testTheListBesideTheTab),
    ]

    override func setUpWithError() throws {
        if isPad, let test = invocation?.selector, !Self.iPadTests.contains(test) {
            throw XCTSkip("Only run on an iPhone")
        }
        continueAfterFailure = false
        app = XCUIApplication()
    }

    override func tearDown() {
        XCUIDevice.shared.orientation = .portrait
    }

    // MARK: lists of songs

    func testTabBarShowsEveryPageAndTheSettings() {
        launch()
        tap(app.buttons["Settings"].firstMatch, "Favorites has no Settings button")
        let advanced = app.buttons["Advanced settings"].firstMatch
        waitFor(advanced, "the settings didn't open")
        app.buttons["Done"].firstMatch.tap()
        waitUntilGone(advanced, "the settings didn't close")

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
            tap(item, "no tab for \(icon)")
        }
    }

    /// Favorites are found by what's typed, where the buttons above the keyboard type too, and picked, all of them with ⌘A
    /// until Esc. Then one opens, followed by the next, and Esc closes it, though its page turner has the keyboard.
    func testFavoritesAreFoundPickedAndPlayed() {
        launch("-backquoteIsEscape", "-tab", "favorites")
        let filter = app.buttons["Filter"].firstMatch
        tap(filter, "Favorites has no Filter button")
        let field = app.textFields["Find in Favorites"].firstMatch
        waitFor(field, "the filter didn't open")
        field.typeText("scarborough")
        waitUntilGone(text(containing: "Shenandoah"), "a song that doesn't match is still listed")
        XCTAssertTrue(text(containing: "Scarborough").exists, "the song that matches isn't listed")
        // past the edge of the screen, and only a list scrolls by itself to what's tapped
        let phrase = app.buttons["Exact phrase"].firstMatch
        let row = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: app.frame.width * 0.8, dy: phrase.frame.midY))
        row.press(forDuration: 0.05, thenDragTo: row.withOffset(CGVector(dx: -app.frame.width * 0.6, dy: 0)))
        phrase.tap()
        field.typeText("fair")
        XCTAssertEqual(field.value as? String, "scarborough \"fair\"", "Exact phrase didn't type quotes around the cursor")
        keepScreenshot("favorites-filter")
        app.buttons["Cancel"].firstMatch.tap()

        pickSong("Shenandoah")
        checkPickedSongsToolbar(["Playlists", "Tags", "Remove from favorites"], screenshot: "favorites-song-picked")
        // the simulator can lose a shortcut that's the first key an app gets, so type one that does nothing here
        app.typeKey("7", modifierFlags: [])
        app.typeKey("a", modifierFlags: .command)
        waitFor(text(containing: "5 selected"), "⌘A didn't pick every song")
        keepScreenshot("all-songs-selected")
        pressEscape()
        waitFor(app.buttons["Edit"].firstMatch, "Esc didn't stop picking songs")
        XCTAssertTrue(waitUntil { tabBarIsShown }, "the tab bar didn't come back")

        tap(text(containing: "Amazing Grace"), "Amazing Grace isn't in Favorites")
        // the songs are told apart by what their descriptions say
        waitFor(text(containing: "Simple open chords"), "the song didn't open")
        keepScreenshot("tab-in-playlist")
        let next = app.buttons["Next"].firstMatch
        tap(next, "the song has no button for the next one")
        waitFor(text(containing: "Dorian feel"), "the next song didn't open")
        pressEscape()
        waitUntilGone(next, "Esc didn't close the tab")
        waitFor(filter, "Esc didn't go back to Favorites")
    }

    /// Only the playlists that match what's typed stay. Then opens one, whose songs are found the same way and picked, and
    /// checks that all of it, and going back with Esc, leave its title and description as they were. The playlist's state
    /// arrives a moment after the screen opens, so fields seeded from the empty first state would save over the playlist.
    func testPlaylistIsFoundFilteredAndPickedFrom() {
        launch("-backquoteIsEscape", "-tab", "playlists")
        tap(app.buttons["Filter"].firstMatch, "the Playlists page has no Filter button")
        let field = app.textFields["Search playlists"].firstMatch
        waitFor(field, "the filter didn't open")
        field.typeText("easy")
        let wedding = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Wedding set")).firstMatch
        waitUntilGone(wedding, "a playlist that doesn't match is still listed")
        keepScreenshot("playlists-filter")
        app.buttons["Cancel"].firstMatch.tap()
        waitFor(wedding, "Cancel didn't show every playlist again")

        tap(campfireRow(), "the Campfire playlist isn't on the Playlists page")
        let title = app.textFields.matching(NSPredicate(format: "value == %@", "Campfire")).firstMatch
        waitFor(title, "the playlist's title isn't shown")
        tap(app.navigationBars.buttons["Filter"].firstMatch, "the playlist has no Filter button")
        let songField = app.textFields["Find in this playlist"].firstMatch
        waitFor(songField, "the playlist's filter didn't open")
        songField.typeText("grace")
        waitUntilGone(text(containing: "Oh! Susanna"), "a song that doesn't match is still listed")
        XCTAssertTrue(text(containing: "Amazing Grace").exists, "the song that matches isn't listed")
        keepScreenshot("playlist-filter")
        app.buttons["Cancel"].firstMatch.tap()

        // not a favorite, so the toolbar has all its buttons
        pickSong("Oh! Susanna")
        let clear = checkPickedSongsToolbar(["Add to favorites", "Playlists", "Tags", "Remove from playlist"], screenshot: "playlist-song-picked")
        clear.tap()
        waitUntilGone(clear, "Clear selection didn't clear it")
        app.buttons["Done"].firstMatch.tap()
        XCTAssertTrue(waitUntil { tabBarIsShown }, "the tab bar didn't come back")
        keepScreenshot("playlist-song-picked-done")
        waitFor(title, "the playlist's title changed")

        pressEscape()
        waitUntilGone(title, "Esc didn't go back")
        waitFor(campfireRow(containing: "Easy songs everyone knows"), "opening the playlist changed its title or description")
    }

    /// Recently played can be deleted once the user says so, and put back. Then sharing a playlist that isn't shared yet says it
    /// needs Pro: one that is opens its share sheet, with Pro or not.
    func testDeletingAPlaylistIsUndoneAndSharingOneNeedsPro() {
        launch("-tab", "playlists")
        let recent = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Recently played")).firstMatch
        waitFor(recent, "Recently played isn't on the Playlists page")
        keepScreenshot("playlists-with-saved-search")
        recent.tap()
        waitFor(app.staticTexts["Amazing Grace"].firstMatch, "the song played last isn't listed")
        app.navigationBars.buttons["More options"].firstMatch.tap()
        tap(app.buttons["Delete"].firstMatch, "the menu has no Delete")
        tap(app.alerts.buttons["Delete"].firstMatch, "deleting doesn't ask first")
        let undo = app.buttons["Undo"].firstMatch
        waitFor(undo, "deleting can't be undone")
        waitUntilGone(recent, "it wasn't deleted")
        undo.tap()
        waitFor(recent, "Undo didn't bring it back")

        tap(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Wedding set")).firstMatch, "Wedding set isn't on the Playlists page")
        tap(app.navigationBars.buttons["More"].firstMatch, "the playlist has no menu")
        tap(app.buttons["Share playlist"].firstMatch, "the menu has no Share playlist")
        expectProNeeded("Sharing playlists needs Tabs Lite Pro.", screenshot: "pro-needed-share")
    }

    /// Search leaves out the kinds of tab that aren't picked, which are all but chords at first, until it's asked for all of
    /// them. A result leads to the song's versions, a version to its tab, and the tab's artist to a search for their songs.
    func testSearchLeadsToATabAndItsArtist() {
        launch("-route", "tabslite://search/greensleeves")
        let searchAll = app.buttons["Search all kinds of tab"]
        waitFor(searchAll, "nothing offers to search all kinds of tab")
        keepScreenshot("search-no-results")
        searchAll.tap()
        let song = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "Greensleeves")).firstMatch
        waitFor(song, "the song wasn't found among all kinds of tab")
        keepScreenshot("search-all-kinds")
        song.tap()
        let version = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", "version 1")).firstMatch
        // the iPad simulator can drop a tap while the app is still settling, so tap once more if nothing opened
        if !version.waitForExistence(timeout: Self.wait), song.exists { song.tap() }
        waitFor(version, "the song's versions didn't open")
        // what's after this is the same on an iPad
        if isPad { return }

        version.tap()
        tap(app.buttons["Traditional"].firstMatch, "the tab didn't open, or doesn't say who the song is by")
        waitFor(app.searchFields.matching(NSPredicate(format: "value == %@", "artist:\"Traditional\"")).firstMatch, "the artist didn't open a search for them")
        waitFor(text(containing: "Shenandoah"), "the search didn't find the artist's other songs")
        keepScreenshot("artist-songs")
    }

    /// On an iPad in landscape: the tab beside the list, then with the list hidden, which leaves room for two columns. The next
    /// song replaces the one showing, in the same place in the navigation stack.
    func testTheListBesideTheTab() throws {
        try XCTSkipUnless(isPad)
        XCUIDevice.shared.orientation = .landscapeLeft
        launch("-columns", "2", "-fitSong", "-route", "tabslite://entry/1")
        waitForVerse { $0 > 300 }
        keepScreenshot("ipad-landscape-list-and-tab")
        app.buttons["Hide the list"].firstMatch.tap()
        let show = app.buttons["Show the list"].firstMatch
        waitFor(show, "the list didn't hide")
        waitForVerse { $0 < 100 }
        keepScreenshot("ipad-two-columns-fitted")
        show.tap()
        waitForVerse { $0 > 300 }

        // Favorites: Amazing Grace, then Scarborough Fair, by what their descriptions say
        XCTAssertTrue(text(containing: "Simple open chords").exists, "the first song isn't the one open")
        app.buttons["Next"].firstMatch.tap()
        waitFor(text(containing: "Dorian feel"), "the next song didn't open")
        XCTAssertFalse(text(containing: "Simple open chords").exists, "the first song is still open")
    }

    // MARK: a tab

    /// Picking an easier key transposes the tab, its song is fitted on the page from the sheet, and the menu's view modes leave
    /// out the chords
    func testChangingHowATabIsShown() {
        launch("-route", "tabslite://tab/sample-when-the-saints")
        let key = app.buttons["tab-key"].firstMatch
        waitFor(key, "the tab doesn't say its key")
        XCTAssertEqual(key.label, "Key: B · Easier: A")
        key.tap()
        let easier = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Key of A (-2)")).firstMatch
        waitFor(easier, "the easier keys didn't open")
        keepScreenshot("easier-keys")
        easier.tap()
        waitUntilGone(easier, "picking a key didn't close the list")
        XCTAssertEqual(key.label, "Key: A · Capo 2 for B")
        keepScreenshot("easier-key-picked")

        let menu = app.navigationBars.buttons["More"].firstMatch
        menu.tap()
        tap(app.buttons["Text and layout"].firstMatch, "the menu has no Text and layout")
        let fit = app.switches["Fit song on page"].firstMatch
        waitFor(fit, "the text and layout sheet didn't open")
        // the middle of the row does nothing, only the switch itself
        fit.coordinate(withNormalizedOffset: CGVector(dx: 0.92, dy: 0.5)).tap()
        XCTAssertTrue(waitUntil { fit.value as? String == "1" }, "the switch didn't turn on")
        keepScreenshot("text-and-layout")
        app.buttons["Done"].firstMatch.tap()
        waitUntilGone(fit, "the text and layout sheet didn't close")
        waitFor(text(containing: "Verse"), "the fitted song isn't shown")
        keepScreenshot("fitted-song")

        menu.tap()
        tap(app.buttons["View mode: Chords and lyrics"].firstMatch, "the menu doesn't say the view mode")
        let lyricsOnly = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Lyrics only")).firstMatch
        waitFor(lyricsOnly, "the view modes didn't open")
        keepScreenshot("view-modes")
        lyricsOnly.tap()
        waitUntilGone(app.buttons["Simplify"].firstMatch, "the lyrics alone still have chords to simplify")
        XCTAssertTrue(text(containing: "Verse").exists, "the lyrics aren't shown")
        keepScreenshot("lyrics-only")
    }

    /// The song's other kinds of tab are in closed sections under the versions of the tab's own kind, and replace the tab when
    /// picked. A tag made in the tags sheet is on the song after Done.
    func testSwitchingVersionsAndTaggingASong() {
        launch("-route", "tabslite://tab/sample-amazing-grace")
        tap(app.buttons["tab-versions"].firstMatch, "the tab has no button for its versions")
        let chords = app.staticTexts["Chords (3)"].firstMatch
        waitFor(chords, "the versions didn't open")
        app.staticTexts["Guitar tabs (1)"].firstMatch.tap()
        let guitarTab = text(containing: "Intermediate")
        waitFor(guitarTab, "the section of guitar tabs didn't open")
        keepScreenshot("versions")
        guitarTab.tap()
        waitUntilGone(chords, "picking a version didn't close the list")
        waitUntilGone(text(containing: "Simple open chords"), "the version picked didn't replace the tab")

        app.navigationBars.buttons["More"].firstMatch.tap()
        tap(app.buttons["Tags"].firstMatch, "the menu has no Tags")
        let field = app.textFields["Find or create a tag"].firstMatch
        tap(field, "the tags didn't open")
        field.typeText("Campfire")
        app.buttons["New tag"].firstMatch.tap()
        let teal = app.buttons["Teal"].firstMatch
        tap(teal, "a new tag can't be given a color")
        keepScreenshot("tag-color")
        app.buttons["Create"].firstMatch.tap()
        waitUntilGone(teal, "the tag wasn't made")
        keepScreenshot("tags")
        // the keyboard has a Done of its own, which leaves the sheet open
        app.navigationBars.buttons["Done"].firstMatch.tap()
        waitUntilGone(field, "the tags didn't close")
        waitFor(app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Tags: Campfire")).firstMatch, "the tag isn't on the song")
    }

    /// Text that wraps draws the dots under its simplified chords itself, which mustn't keep them from being tapped. The menu in the
    /// chord's sheet that picks the instrument can't show the alert that one needs Pro itself, so the sheet does.
    func testASimplifiedChordInTextOpensItsSheetWhoseInstrumentsNeedPro() {
        launch("-simplifyLevel", "0", "-route", "tabslite://tab/sample-scarborough")
        waitFor(text(containing: "arpeggios"), "the tab didn't open")
        keepScreenshot("simplified-chord-in-text")
        // "Fingerpick the A arpeggios" comes after every line of lyrics
        let chords = app.links.matching(NSPredicate(format: "label == 'A'"))
        let count = chords.count
        XCTAssertGreaterThan(count, 0, "no links for the simplified chords")
        chords.element(boundBy: count - 1).tap()
        waitFor(app.buttons["Am · In the tab"], "the chord sheet didn't open")

        tap(app.buttons["Chord settings"].firstMatch, "the chord sheet has no settings")
        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Instrument")).firstMatch, "the settings have no instrument")
        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Tenor banjo")).firstMatch, "the instruments didn't open")
        expectProNeeded("This instrument needs Tabs Lite Pro.", screenshot: "pro-needed-instrument")
    }

    /// Dragging the edge of the pinned chords shows more of them: above the tab, and in landscape down its side, where a sheet
    /// opens over them and the tab still scrolls. Dragged shut, they're unpinned.
    func testPinnedChordsAreResizedAndUnpinned() {
        launch("-pinChords", "-route", "tabslite://tab/sample-amazing-grace")
        let bottom = app.descendants(matching: .any).matching(identifier: "pinned-chords-height").firstMatch
        waitFor(bottom, "the pinned chords aren't above the tab")
        XCTAssertEqual(bottom.value as? String, "1 row")
        // a chord and the space below it are 100 points
        drag(bottom, by: CGVector(dx: 0, dy: 100))
        XCTAssertTrue(waitUntil { bottom.value as? String == "2 rows" }, "dragging didn't add a row")
        keepScreenshot("pinned-chords-two-rows")

        XCUIDevice.shared.orientation = .landscapeLeft
        let side = app.descendants(matching: .any).matching(identifier: "pinned-chords-width").firstMatch
        waitFor(side, "the pinned chords aren't at the side in landscape")
        XCTAssertEqual(side.value as? String, "1 chord wide")
        keepScreenshot("pinned-chords-landscape")

        // opening a sheet lays the tab out again, which went on forever beside the pinned chords
        app.buttons["Simplify"].firstMatch.tap()
        let slider = app.sliders.firstMatch
        waitFor(slider, "the simplify sheet didn't open")
        app.navigationBars.buttons["Done"].firstMatch.tap()
        waitUntilGone(slider, "the simplify sheet didn't close")

        // a chord and the space beside it are 68 points
        drag(side, by: CGVector(dx: -136, dy: 0))
        XCTAssertTrue(waitUntil { side.value as? String == "3 chords wide" }, "dragging didn't add chords")
        keepScreenshot("pinned-chords-landscape-wide")

        // Dragged on the tab itself: `swipeUp()` did nothing on iOS 26, where the tab bar floats over the middle of the screen.
        let description = text(containing: "Simple open chords")
        let top = description.frame.minY
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.7))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.2)))
        XCTAssertLessThan(description.frame.minY, top - 50, "the tab didn't scroll")

        // past the last chord (ANDROID-71)
        drag(side, by: CGVector(dx: 250, dy: 0))
        waitUntilGone(side, "dragging them shut didn't unpin them")
    }

    /// The message offering to calibrate chord following opens the calibration panel. While following, a tap on a chord goes
    /// there, and a long press lists the line's chords to open. Done finishes once there are enough chord changes.
    func testCalibratingChordFollowing() {
        launch("-chordCalibration", "offered", "-route", "tabslite://tab/sample-amazing-grace")
        tap(app.buttons["Calibrate"], "the message doesn't offer to calibrate")
        allowMicrophoneIfAsked()
        waitFor(text(containing: "Now: G"), "the calibration panel didn't open")
        keepScreenshot("chord-calibration")
        let done = app.buttons["Done"]
        XCTAssertFalse(done.isEnabled, "Done is enabled before there's enough to calibrate from")

        let chord = app.descendants(matching: .any).matching(NSPredicate(format: "label == 'C' AND (elementType == %lu OR elementType == %lu)", XCUIElement.ElementType.link.rawValue, XCUIElement.ElementType.button.rawValue)).firstMatch
        tap(chord, "the tab's chords can't be tapped")
        waitFor(text(containing: "Now: C"), "the tap didn't move the position")
        let tip = text(containing: "Long press a chord")
        waitFor(tip, "nothing says how to open a chord")
        keepScreenshot("follow-tapped-chord")
        // it covers the panel's buttons until it's tapped
        tip.tap()
        waitUntilGone(tip, "the tip didn't close")

        chord.press(forDuration: 1.5)
        let chart = app.collectionViews.buttons["D"].firstMatch
        waitFor(chart, "the long press didn't list the line's chords")
        keepScreenshot("follow-chord-menu")
        chart.tap()
        let chartBar = app.navigationBars["D"]
        waitFor(chartBar, "the chord's chart didn't open")
        chartBar.buttons["Done"].tap()
        waitUntilGone(chartBar, "the chord's chart didn't close")

        // it needs six chord changes
        let next = app.buttons["Next chord"]
        for _ in 0..<6 { next.tap() }
        XCTAssertTrue(done.isEnabled, "Done isn't enabled after enough chord changes")
        done.tap()
        waitFor(text(containing: "tuned to your playing"), "it doesn't say that calibrating finished")
        XCTAssertFalse(next.exists, "the calibration panel didn't close")
    }

    /// With the bars hidden and the autoscroll button invisible, tapping the tab brings them back, which is the only way to
    /// stop. Then the Cast button's picker connects to a TV browser with the code it shows; while casting, the toolbar leaves
    /// room for the title, so favoriting and adding to a playlist are in the menu.
    func testAutoscrollingWithHiddenControlsThenCasting() {
        launch("-pro", "-hiddenAutoscroll", "-route", "tabslite://tab/sample-amazing-grace")
        let play = app.buttons["Play"].firstMatch
        waitFor(play, "the tab has no autoscroll button")
        let button = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: play.frame.midX, dy: play.frame.midY))
        play.tap()
        waitUntilGone(app.navigationBars.buttons.firstMatch, "the bars didn't hide")
        // tapped by its place: looking for the pause button takes CI's simulator longer than it stays. While it's
        // hidden, a tap there goes through to the tab, so this only pauses if the first tap showed it.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.8)).tap()
        button.tap()
        waitFor(play, "tapping the tab didn't show the pause button")

        tap(app.buttons["castButton"].firstMatch, "the tab has no Cast button")
        let code = app.textFields["castCode"]
        tap(code, "the picker has no field for a TV browser's code")
        XCTAssertTrue(app.buttons["Bedroom"].exists, "the picker doesn't list the TVs")
        code.typeText("ABC234")
        app.buttons["Connect"].tap()
        waitUntilGone(code, "connecting didn't close the picker")
        waitFor(text(containing: "Showing on TV"), "the remote doesn't say the tab is on the TV")

        XCTAssertFalse(app.navigationBars.buttons["Playlists"].exists, "the toolbar leaves no room for the title")
        let menu = app.navigationBars.buttons["More"].firstMatch
        menu.tap()
        let remove = app.buttons["Remove from favorites"]
        waitFor(remove, "the menu has no Remove from favorites")
        XCTAssertTrue(app.buttons["Playlists"].exists, "the menu has no Playlists")
        remove.tap()
        waitUntilGone(remove, "the menu didn't close")
        menu.tap()
        waitFor(app.buttons["Add to favorites"], "the song is still a favorite")
    }

    /// Signed out, a note is saved on the device once the popup that offers to sync it is told to. A star asks to sign in, and the
    /// rating is given once the user has.
    func testNoteAndRatingSignedOut() {
        launch("-signedOut", "-route", "tabslite://tab/sample-susanna")
        tap(app.buttons["tab-details"].firstMatch, "the tab has no Details button")
        tap(app.buttons["Add note"].firstMatch, "the details have no button to add a note")
        let field = app.descendants(matching: .any).matching(NSPredicate(format: "placeholderValue == %@", "Only you can see this note")).firstMatch
        tap(field, "the note didn't open")
        field.typeText("Capo 2")
        app.buttons["Save"].firstMatch.tap()
        let onDevice = app.buttons["Save only on this device"].firstMatch
        waitFor(onDevice, "nothing offers to save the note on this device")
        keepScreenshot("note-signed-out")
        onDevice.tap()
        waitUntilGone(onDevice, "the popup didn't close")
        // the note is a button, which hides the text in it
        waitFor(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", "Capo 2")).firstMatch, "the note isn't on the tab")

        let stars = app.buttons["Rate 4 stars"].firstMatch
        tap(stars, "the details have no stars to rate with")
        let google = app.buttons["Sign in with Google"].firstMatch
        waitFor(google, "rating didn't ask to sign in")
        keepScreenshot("sign-in-to-rate")
        google.tap()
        waitUntilGone(google, "signing in didn't close the popup")
        waitFor(stars, "signing in didn't go back to the tab")
        XCTAssertTrue(waitUntil { stars.isSelected }, "the rating wasn't given after signing in")
    }

    // MARK: writing tabs

    /// A draft of a tab that has changed since can be replaced with the tab as it is now, once the user says so
    func testLoadingTheLatestVersionOfADraftsTab() {
        launch("-drafts", "-tabChangedSinceDraft", "-route", "tabslite://settings/drafts")
        let draft = text(containing: "Fix to a tab")
        waitFor(draft, "the drafts didn't open")
        keepScreenshot("drafts")
        draft.tap()
        let load = app.buttons["Load latest version"].firstMatch
        waitFor(load, "the draft didn't say its tab changed")
        keepScreenshot("editor-tab-changed")
        load.tap()
        let discard = app.buttons["Discard"].firstMatch
        waitFor(discard, "it didn't ask first")
        keepScreenshot("editor-load-latest")
        discard.tap()
        waitUntilGone(load, "the latest version didn't load")
    }

    /// Frets are typed into the staff on a keyboard, which hides the fret pad until it's asked for. The review sheet loads the
    /// song's details again after they failed to load.
    func testTypingFretsAndRetryingTheSongsDetails() {
        launch("-fretPad", "-songLoadFails", "-route", "tabslite://create/song-greensleeves/sample-greensleeves")
        let clearNote = app.buttons["Clear note"].firstMatch
        waitFor(clearNote, "the fret pad didn't open")
        app.typeKey("7", modifierFlags: [])
        waitFor(text(containing: "fret pad hidden"), "the key didn't reach the staff")
        XCTAssertFalse(clearNote.exists, "typing didn't hide the fret pad")
        keepScreenshot("fret-typed-on-a-keyboard")
        app.buttons["Show"].firstMatch.tap()
        waitFor(clearNote, "Show didn't bring the fret pad back")

        app.buttons["Review and submit"].firstMatch.tap()
        let tryAgain = app.buttons["Try again"].firstMatch
        waitFor(tryAgain, "the review doesn't say the song's details are missing")
        keepScreenshot("editor-song-not-loaded")
        tryAgain.tap()
        waitUntilGone(tryAgain, "the song's details didn't load")
    }

    // MARK: sharing with people

    /// The author of a private tab takes someone's access away, submits it and cancels the review, and deletes it, which closes
    /// its screen. All but cancelling asks first.
    func testSharingSubmittingAndDeletingAPrivateTab() {
        launch("-pro", "-route", "tabslite://tab/sample-wayfaring-stranger", "-openSheet", "shareTab")
        let ada = app.buttons["Remove Ada"]
        tap(ada, "the share sheet doesn't list who the tab is shared with")
        tap(app.buttons["Remove"], "removing someone didn't ask first")
        waitUntilGone(ada, "Ada wasn't removed")
        XCTAssertTrue(app.buttons["Remove Grace"].exists, "Grace was removed too")
        app.buttons["Close"].firstMatch.tap()

        let submit = app.buttons["tab-submit"].firstMatch
        waitFor(submit, "the private tab can't be submitted")
        keepScreenshot("own-private-tab")
        submit.tap()
        let confirm = app.alerts.buttons["Submit for review"].firstMatch
        waitFor(confirm, "submitting didn't ask first")
        keepScreenshot("own-tab-submit")
        confirm.tap()
        let cancelReview = app.buttons["Cancel review"].firstMatch
        waitFor(cancelReview, "the tab wasn't submitted")
        keepScreenshot("own-tab-under-review")
        cancelReview.tap()
        waitFor(submit, "the review wasn't cancelled")

        app.navigationBars.buttons["More"].firstMatch.tap()
        tap(app.buttons["Edit tab"].firstMatch, "the menu has no Edit tab")
        let delete = app.buttons["Delete tab"].firstMatch
        waitFor(delete, "the menu has no Delete tab")
        keepScreenshot("own-tab-menu")
        delete.tap()
        let confirmDelete = app.alerts.buttons["Delete tab"].firstMatch
        waitFor(confirmDelete, "deleting didn't ask first")
        keepScreenshot("own-tab-delete")
        confirmDelete.tap()
        waitUntilGone(submit, "the deleted tab's screen didn't close")
        XCTAssertFalse(text(containing: "Wayfaring").exists, "the deleted tab is still listed")
    }

    /// An invite link asks to join the playlist, which can't be read until the user does, even after they close that
    func testClosedJoinSheetReopensFromThePlaylist() {
        launch("-route", "tabslite://playlist/c4010000000000000000000000000006?invite=\(inviteSecret)")
        let join = app.buttons["join-button"]
        waitFor(join, "the invite link didn't ask to join")
        XCTAssertEqual(app.textFields["join-name"].value as? String, "Sam", "the name doesn't start as the account's")
        app.buttons["Close"].firstMatch.tap()
        waitUntilGone(join, "the join sheet didn't close")
        tap(app.buttons["Join"], "the playlist doesn't offer to join")
        tap(join, "the join sheet didn't open again")
        waitFor(text(containing: "Choir practice"), "the playlist didn't open after joining")
    }

    // MARK: helpers

    /// `SampleData.inviteSecret`: the fakes' invite secret
    private let inviteSecret = "fakeInviteSecret0123456789abcdefghijklmnopq"

    /// Starts the app again on the fakes, with these launch arguments (`LaunchArguments`)
    private func launch(_ arguments: String...) {
        app.launchArguments = ["-fakes", "-noAnimations"] + arguments
        app.launch()
    }

    /// The first text with `fragment` in it, in any case
    private func text(containing fragment: String) -> XCUIElement {
        app.staticTexts.containing(NSPredicate(format: "label CONTAINS[c] %@", fragment)).firstMatch
    }

    /// Fails with `message` if the element doesn't appear. Looks once before waiting, since `waitForExistence` only looks after
    /// a second, which was a good part of the tests' time.
    private func waitFor(_ element: XCUIElement, _ message: String, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(element.exists || element.waitForExistence(timeout: Self.wait), message, file: file, line: line)
    }

    /// Taps the element once it appears, or fails with `message`
    private func tap(_ element: XCUIElement, _ message: String, file: StaticString = #filePath, line: UInt = #line) {
        waitFor(element, message, file: file, line: line)
        element.tap()
    }

    /// Fails with `message` if the element doesn't go away
    private func waitUntilGone(_ element: XCUIElement, _ message: String, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(waitUntil { !element.exists }, message, file: file, line: line)
    }

    /// Whether the condition became true before the time ran out
    private func waitUntil(_ condition: () -> Bool) -> Bool {
        let deadline = Date().addingTimeInterval(Self.wait)
        while !condition() {
            if Date() > deadline { return false }
            Thread.sleep(forTimeInterval: 0.25)
        }
        return true
    }

    /// Drags from the middle of the element
    private func drag(_ element: XCUIElement, by offset: CGVector) {
        let start = element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        start.press(forDuration: 0.2, thenDragTo: start.withOffset(offset))
    }

    /// Presses Esc in an app launched with `-backquoteIsEscape`, as the simulator doesn't pass on the real one
    private func pressEscape() { app.typeKey("`", modifierFlags: []) }

    /// Waits until the song's first verse starts at an x for which `isRight` is true
    private func waitForVerse(_ isRight: (CGFloat) -> Bool, file: StaticString = #filePath, line: UInt = #line) {
        let verse = text(containing: "Verse")
        let moved = waitUntil { verse.exists && isRight(verse.frame.minX) }
        XCTAssertTrue(moved, "the song isn't where it should be", file: file, line: line)
    }

    /// Starts picking songs in the list on the screen, with this one, whose row stays a few lines high
    private func pickSong(_ name: String) {
        let song = text(containing: name)
        waitFor(song, "\(name) isn't in the list")
        tap(app.buttons["Edit"].firstMatch, "the list has no Edit button")
        waitFor(app.buttons["Done"].firstMatch, "Edit didn't start picking songs")
        song.tap()
        // a name squeezed beside the rating has a line for each letter or two, hundreds of points in all
        XCTAssertTrue(waitUntil { song.frame.height < 150 }, "\(name) is too high")
    }

    /// Checks the toolbar for picked songs has these buttons beside Clear, which it returns, and that all can be tapped, not under
    /// the tab bar
    @discardableResult
    private func checkPickedSongsToolbar(_ names: [String], screenshot: String) -> XCUIElement {
        let clear = app.buttons["Clear selection"].firstMatch
        waitFor(clear, "picking a song didn't show the toolbar")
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
        XCTAssertTrue(canBeTapped, "some of the toolbar's buttons can't be tapped")
        if !isPad { XCTAssertFalse(tabBarIsShown, "the tab bar is over the toolbar") }
        return clear
    }

    /// Whether the tab bar's Popular tab can be tapped (an iPad's tab bar has buttons named for their icons)
    private var tabBarIsShown: Bool {
        let popular = app.buttons.matching(NSPredicate(format: "identifier == 'flame' OR label == 'Popular'")).firstMatch
        return popular.exists && popular.isHittable
    }

    /// A playlist's row on the Playlists page (`SampleData`'s "Campfire"), whose label has its title and description
    private func campfireRow(containing fragment: String = "Campfire") -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS[c] %@ AND label CONTAINS[c] %@", "Campfire", fragment)).firstMatch
    }

    /// Checks for the alert that says `message`, and that Get Pro in it opens the account screen
    private func expectProNeeded(_ message: String, screenshot: String) {
        waitFor(app.alerts.staticTexts[message], "nothing says it needs Pro")
        keepScreenshot(screenshot)
        app.alerts.buttons["Get Pro"].tap()
        waitFor(app.navigationBars.matching(NSPredicate(format: "identifier BEGINSWITH %@", "Account")).firstMatch, "Get Pro didn't open the account screen")
    }

    /// Following chords asks for the microphone, unless the simulator already allowed it
    private func allowMicrophoneIfAsked() {
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
    }

    /// Screenshots CI uploads with the others (`ios.yml`), for what `screenshots.sh` can't do, like turning the phone
    private func keepScreenshot(_ name: String) {
        // the screen's, since the app's is cut off when the phone is turned
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
