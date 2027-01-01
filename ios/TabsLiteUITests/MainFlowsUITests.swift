import UIKit
import XCTest

/// The main flows through the app, on the fake ViewModels and sample data (`-fakes`), so they don't depend on
/// the network. `ios/scripts/screenshots.sh` covers the app on the real backends, and the screens these don't pass.
///
/// Launching takes about 10 seconds and each tap 1 to 3, so a test goes through several screens, opening other links without
/// launching again (`openNextRoute`), and only checks what the unit tests can't: that the screens open and what's on them can be
/// used. What the shared Kotlin code does (what's found, saved, or needs Pro) is tested in Kotlin, and what the fakes do isn't worth
/// testing.
///
/// A PR only runs `testMainScreens`. The others run nightly, and by hand on a branch that changes what they check.
final class MainFlowsUITests: XCTestCase {
    private var app: XCUIApplication!

    /// How long to wait for something to appear: CI's iPad simulator can take several seconds to answer each
    /// query (and the app doesn't always report being idle there), so 10 seconds can mean only one or two tries
    private static let wait: TimeInterval = 30

    /// The screen `testMainScreens` is on, which its failures start with; empty in the other tests
    private var screen = ""

    private var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    /// The tests that run on an iPad: the ones about its own layouts, or where the tab bar, toolbars, and lists beside
    /// tabs differ. The others only repeat there what they check on the iPhone.
    private static let iPadTests: Set<Selector> = [
        #selector(testTabBarAndSearchLeadToATabAndItsArtist),
        #selector(testPlaylistsAreFoundPickedFromDeletedAndShared),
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

    override func record(_ issue: XCTIssue) {
        var issue = issue
        if !screen.isEmpty { issue.compactDescription = "On \(screen): \(issue.compactDescription)" }
        super.record(issue)
    }

    // MARK: on PRs

    /// Every main screen opens and shows what it's for, in one launch, with a screenshot of each for the PR (`ios.yml` runs it by this
    /// name). Keep it to that and the simplest actions: a failure hides what's after it, and a retry starts again from the first screen.
    func testMainScreens() {
        launch(
            "-fretPad", "-laterRoutes",
            """
            tabslite://create/song-amazing-grace/sample-amazing-grace tabslite://create/song-greensleeves/sample-greensleeves \
            tabslite://tab/sample-greensleeves tabslite://tab/sample-wayfaring-stranger \
            tabslite://playlist/ba4d0000000000000000000000000005
            """
        )
        screen = "Favorites"
        waitFor(text(containing: "Wayfaring Stranger"), "it shows no songs")
        keepScreenshot("01-favorites")
        pickSong("Shenandoah")
        checkPickedSongsToolbar(["Playlists", "Tags", "Remove from favorites"], screenshot: "favorites-song-picked")
        app.buttons["Done"].firstMatch.tap()
        XCTAssertTrue(waitUntil { tabBarIsShown }, "the tab bar didn't come back after picking songs")

        screen = "Settings"
        tap(app.buttons["Settings"].firstMatch, "Favorites has no button for it")
        let account = app.buttons["Account & Pro"].firstMatch
        waitFor(account, "it didn't open")
        keepScreenshot("13-settings")
        account.tap()
        screen = "Account"
        waitFor(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Subscribe for")).firstMatch, "it has no prices")
        keepScreenshot("15-account")
        app.navigationBars["Account & Pro"].buttons.firstMatch.tap()
        screen = "Advanced settings"
        tap(app.buttons["Advanced settings"].firstMatch, "the settings have no row for it")
        let advancedBar = app.navigationBars["Advanced settings"]
        waitFor(advancedBar, "it didn't open")
        keepScreenshot("14-advanced-settings")
        advancedBar.buttons.firstMatch.tap()
        waitUntilGone(advancedBar, "it didn't close")
        app.navigationBars["Settings"].buttons["Done"].firstMatch.tap()
        waitUntilGone(account, "the settings didn't close")

        // in the tab bar's order
        let tabs = app.tabBars.buttons
        screen = "Popular"
        tap(tabs.element(boundBy: 1), "the tab bar has no button for it")
        keepScreenshotOfTab("flame")

        screen = "Playlists"
        tap(tabs.element(boundBy: 2), "the tab bar has no button for it")
        waitFor(campfireRow(), "it has no playlists")
        keepScreenshot("playlists-with-saved-search")
        campfireRow().tap()
        screen = "a playlist"
        waitFor(text(containing: "Oh! Susanna"), "it didn't open, or shows no songs")
        keepScreenshot("07-playlist")
        text(containing: "Amazing Grace").tap()
        screen = "a playlist's tab"
        waitFor(app.buttons["Next song in playlist"].firstMatch, "it has no buttons for the playlist's other songs")
        waitFor(text(containing: "Simple open chords"), "the song didn't open")
        keepScreenshot("34-tab-in-playlist")
        app.navigationBars.buttons.firstMatch.tap()
        XCTAssertTrue(waitUntil { tabBarIsShown }, "it didn't close")

        screen = "a playlist with a long title"
        app.navigationBars["Campfire"].buttons.firstMatch.tap()
        tap(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Sunday practice")).firstMatch, "it isn't on the Playlists page")
        waitFor(text(containing: "Greensleeves"), "it didn't open, or shows no songs")
        keepScreenshot("playlist-long-title")
        tap(listMenu, "it has no menu")
        tap(app.buttons["Delete"].firstMatch, "the menu has no Delete")
        confirmDelete("Delete playlist?", screenshot: "playlist-delete-question")
        XCTAssertTrue(waitUntil { self.campfireRow().exists }, "deleting the playlist didn't go back to the others")

        screen = "the tuner"
        tap(tabs.element(boundBy: 3), "the tab bar has no button for it")
        keepScreenshotOfTab("tuningfork")

        screen = "Search"
        tap(tabs.element(boundBy: 4), "the tab bar has no button for it")
        keepScreenshotOfTab("magnifyingglass")
        let field = app.searchFields.firstMatch
        tap(field, "it has no field")
        field.typeText("amazing grace\n")
        screen = "the search results"
        waitFor(app.buttons["Save search"].firstMatch, "they didn't open")
        let song = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Amazing Grace")).firstMatch
        waitFor(song, "the song wasn't found")
        keepScreenshot("09-search")
        song.tap()
        screen = "a song's versions"
        let version = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", "version 1")).firstMatch
        waitFor(version, "they didn't open")
        keepScreenshot("10-song-versions")
        version.tap()

        screen = "a tab"
        let simplify = app.buttons["Simplify"].firstMatch
        waitFor(simplify, "it didn't open")
        waitFor(text(containing: "Simple open chords"), "it has no description")
        keepScreenshot("04-tab")
        let chord = app.descendants(matching: .any).matching(NSPredicate(format: "label == 'C' AND (elementType == %lu OR elementType == %lu)", XCUIElement.ElementType.link.rawValue, XCUIElement.ElementType.button.rawValue)).firstMatch
        tap(chord, "its chords can't be tapped")
        let chart = app.navigationBars["C"]
        waitFor(chart, "the chord's chart didn't open")
        keepScreenshot("chord-chart")
        chart.buttons["Done"].tap()
        waitUntilGone(chart, "the chord's chart didn't close")
        app.navigationBars.buttons["More"].firstMatch.tap()
        let layout = app.buttons["Text and layout"].firstMatch
        waitFor(layout, "its menu didn't open")
        // it came up a second after the menu did, and only once something had been typed
        XCTAssertFalse(app.keyboards.firstMatch.waitForExistence(timeout: 2), "the keyboard opened under its menu")
        keepScreenshot("tab-menu")
        layout.tap()
        let layoutBar = app.navigationBars["Text and layout"]
        waitFor(layoutBar, "the text and layout sheet didn't open")
        keepScreenshot("text-and-layout")
        layoutBar.buttons["Done"].tap()
        waitUntilGone(layoutBar, "the text and layout sheet didn't close")

        // where the chords are pinned at the side, unless the user unpins them
        screen = "a tab in landscape"
        XCUIDevice.shared.orientation = .landscapeLeft
        let side = app.descendants(matching: .any).matching(identifier: "pinned-chords-width").firstMatch
        waitFor(side, "its chords aren't pinned at the side")
        keepScreenshot("pinned-chords-landscape")
        tap(chord, "its chords can't be tapped")
        let panel = app.descendants(matching: .any).matching(identifier: "chord-panel").firstMatch
        waitFor(panel, "the chord's chart didn't open beside the tab")
        keepScreenshot("chord-chart-landscape")
        panel.buttons["Close"].firstMatch.tap()
        waitUntilGone(panel, "the chord's chart didn't close")
        waitFor(side, "the pinned chords didn't come back")
        // opening a sheet lays the tab out again, which went on forever beside the pinned chords
        simplify.tap()
        let slider = app.sliders.firstMatch
        waitFor(slider, "the simplify sheet didn't open")
        keepScreenshot("18-simplify-landscape")
        app.navigationBars.buttons["Done"].firstMatch.tap()
        waitUntilGone(slider, "the simplify sheet didn't close")
        // past the last chord (ANDROID-71)
        drag(side, by: CGVector(dx: 250, dy: 0))
        waitUntilGone(side, "dragging the pinned chords shut didn't unpin them")
        XCUIDevice.shared.orientation = .portrait

        screen = "the tab editor"
        openNextRoute()
        let submit = app.buttons["Review and submit"].firstMatch
        waitFor(submit, "it didn't open")
        waitFor(app.buttons["Em"].firstMatch, "it doesn't have the tab's chords")
        keepScreenshot("16-visual-editor")
        submit.tap()
        waitFor(app.navigationBars.matching(NSPredicate(format: "identifier BEGINSWITH %@", "Ready to")).firstMatch, "the review didn't open")
        keepScreenshot("editor-review")

        screen = "the tab editor's fret pad"
        openNextRoute()
        waitFor(app.buttons["Clear note"].firstMatch, "it didn't open")
        keepScreenshot("17-fret-pad")

        screen = "a tab with tablature"
        openNextRoute()
        waitFor(text(containing: "open strings ring"), "it didn't open")
        keepScreenshot("06-tablature")

        screen = "the user's private tab"
        openNextRoute()
        waitFor(app.buttons["tab-submit"].firstMatch, "it didn't open, or can't be submitted")
        keepScreenshot("22-private-tab")

        screen = "a playlist shared with the user"
        openNextRoute()
        waitFor(text(containing: "Band setlist"), "it didn't open")
        waitFor(text(containing: "Scarborough Fair"), "it shows no songs")
        keepScreenshot("23-playlist-shared-with-you")
    }

    // MARK: lists of songs

    /// The tab bar opens every page. Then search leaves out the kinds of tab that aren't picked, which are all but chords at first, until
    /// it's asked for all of them. A result leads to the song's versions, a version to its tab, and its artist to a search for their songs.
    func testTabBarAndSearchLeadToATabAndItsArtist() {
        launch("-laterRoutes", "tabslite://search/greensleeves")
        waitFor(text(containing: "Wayfaring Stranger"), "Favorites shows no songs")
        keepScreenshot("01-favorites")
        tap(app.buttons["Settings"].firstMatch, "Favorites has no Settings button")
        let advanced = app.buttons["Advanced settings"].firstMatch
        waitFor(advanced, "the settings didn't open")
        keepScreenshot("13-settings")
        if !isPad {
            advanced.tap()
            let advancedBar = app.navigationBars["Advanced settings"]
            waitFor(advancedBar, "the advanced settings didn't open")
            keepScreenshot("14-advanced-settings")
            advancedBar.buttons.firstMatch.tap()
            waitUntilGone(advancedBar, "the advanced settings didn't close")
            checkFeedbackAsksBeforeDiscarding()
        }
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
            if !isPad { keepScreenshotOfTab(icon) }
        }

        openNextRoute()
        let searchAll = app.buttons["Search all kinds of tab"]
        waitFor(searchAll, "nothing offers to search all kinds of tab")
        keepScreenshot("search-no-results")
        searchAll.tap()
        let song = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "Greensleeves")).firstMatch
        waitFor(song, "the song wasn't found among all kinds of tab")
        keepScreenshot("09-search")
        song.tap()
        let version = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", "version 1")).firstMatch
        // the iPad simulator can drop a tap while the app is still settling, so tap once more if nothing opened
        if !version.waitForExistence(timeout: Self.wait), song.exists { song.tap() }
        waitFor(version, "the song's versions didn't open")
        keepScreenshot("10-song-versions")
        // what's after this is the same on an iPad
        if isPad { return }

        version.tap()
        let artist = app.buttons["Traditional"].firstMatch
        waitFor(artist, "the tab didn't open, or doesn't say who the song is by")
        keepScreenshot("06-tablature")
        artist.tap()
        waitFor(app.searchFields.matching(NSPredicate(format: "value == %@", "artist:\"Traditional\"")).firstMatch, "the artist didn't open a search for them")
        waitFor(text(containing: "Shenandoah"), "the search shows no songs")
        keepScreenshot("artist-songs")
    }

    /// Writes feedback from the settings, which neither a swipe nor Cancel throws away without asking
    private func checkFeedbackAsksBeforeDiscarding() {
        tap(app.buttons["Send feedback"].firstMatch, "the settings have no row for feedback")
        let bar = app.navigationBars["Send feedback"]
        waitFor(bar, "the feedback form didn't open")
        let field = app.descendants(matching: .any).matching(NSPredicate(format: "placeholderValue == %@", "What happened?")).firstMatch
        tap(field, "the feedback form has no field")
        field.typeText("A chord is wrong")
        bar.swipeDown(velocity: .fast)
        bar.buttons["Cancel"].tap()
        let discard = app.buttons["Discard"].firstMatch
        waitFor(discard, "closing the feedback form didn't ask first")
        keepScreenshot("feedback-discard")
        discard.tap()
        waitUntilGone(bar, "the feedback form didn't close")
    }

    /// The buttons above the keyboard type in the field that finds favorites too. Songs are picked, all of them with ⌘A, until
    /// Esc. Then one opens, and Esc closes it, though its page turner has the keyboard.
    func testFavoritesAreFoundPickedAndPlayed() {
        launch("-backquoteIsEscape", "-tab", "favorites")
        openFilterFromMenu()
        let field = app.searchFields["Find in Favorites"].firstMatch
        waitFor(field, "the filter didn't open")
        field.typeText("scarborough")
        // past the edge of the screen, and only a list scrolls by itself to what's tapped
        let phrase = app.buttons["Exact phrase"].firstMatch
        let row = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: app.frame.width * 0.8, dy: phrase.frame.midY))
        row.press(forDuration: 0.05, thenDragTo: row.withOffset(CGVector(dx: -app.frame.width * 0.6, dy: 0)))
        phrase.tap()
        field.typeText("fair")
        XCTAssertEqual(field.value as? String, "scarborough \"fair\"", "Exact phrase didn't type quotes around the cursor")
        waitFor(text(containing: "1 of 5"), "the filter doesn't say one favorite matches")
        keepScreenshot("favorites-filter", moves: true)
        closeSearch()

        pickSong("Shenandoah")
        checkPickedSongsToolbar(["Playlists", "Tags", "Remove from favorites"], screenshot: "favorites-song-picked")
        // the simulator can lose a shortcut that's the first key an app gets, so type one that does nothing here
        app.typeKey("7", modifierFlags: [])
        app.typeKey("a", modifierFlags: .command)
        waitFor(text(containing: "5 selected"), "⌘A didn't pick every song")
        keepScreenshot("all-songs-selected")
        pressEscape()
        waitFor(listMenu, "Esc didn't stop picking songs")
        XCTAssertTrue(waitUntil { tabBarIsShown }, "the tab bar didn't come back")

        tap(text(containing: "Amazing Grace"), "Amazing Grace isn't in Favorites")
        let description = text(containing: "Simple open chords")
        waitFor(description, "the song didn't open")
        // a page turner's key, and then Esc, after a sheet had the screen
        app.navigationBars.buttons["More"].firstMatch.tap()
        tap(app.buttons["Text and layout"].firstMatch, "the tab's menu didn't open")
        let layoutBar = app.navigationBars["Text and layout"]
        waitFor(layoutBar, "the text and layout sheet didn't open")
        layoutBar.buttons["Done"].tap()
        waitUntilGone(layoutBar, "the text and layout sheet didn't close")
        let needsPro = text(containing: "Page turner support is a Pro feature")
        // the tab looks once a second whether the sheet is gone
        XCTAssertTrue(waitUntil {
            app.typeKey(.downArrow, modifierFlags: [])
            return needsPro.waitForExistence(timeout: 1)
        }, "a page turner's key didn't reach the tab")
        pressEscape()
        waitUntilGone(description, "Esc didn't close the tab")
        waitFor(listMenu, "Esc didn't go back to Favorites")
    }

    /// The filters of the Playlists page and of a playlist open and close, and the playlist's songs can be picked and played in order. Also
    /// checks that all of it, and going back with Esc, leave its title and description as they were. The playlist's state
    /// arrives a moment after the screen opens, so fields seeded from the empty first state would save over the playlist.
    /// Then Recently played is deleted once the user says so, and put back, and sharing a playlist that isn't shared yet says it needs
    /// Pro: one that is opens its share sheet, with Pro or not.
    func testPlaylistsAreFoundPickedFromDeletedAndShared() {
        launch("-backquoteIsEscape", "-tab", "playlists")
        // the same on an iPad, where CI's simulator takes most of a minute to show the keyboard the first time
        if !isPad {
            let field = app.searchFields["Search playlists"].firstMatch
            if !field.exists || !field.isHittable { app.collectionViews.firstMatch.swipeDown() }
            tap(field, "pulling the list down shows no search field")
            field.typeText("easy")
            keepScreenshot("playlists-filter", moves: true)
            closeSearch()
        }

        tap(campfireRow(), "the Campfire playlist isn't on the Playlists page")
        let title = app.navigationBars["Campfire"]
        waitFor(title, "the playlist's title isn't shown")
        if !isPad {
            openFilterFromMenu()
            let songField = app.searchFields["Find in this playlist"].firstMatch
            waitFor(songField, "the playlist's filter didn't open")
            songField.typeText("grace")
            keepScreenshot("playlist-filter", moves: true)
            closeSearch()
        }

        // not a favorite, so the toolbar has all its buttons
        pickSong("Oh! Susanna", with: "Select or move songs")
        checkPickedSongsToolbar(["Add to favorites", "Playlists", "Tags", "Remove from playlist"], screenshot: "playlist-song-picked")
        app.buttons["Done"].firstMatch.tap()
        XCTAssertTrue(waitUntil { tabBarIsShown }, "the tab bar didn't come back")
        keepScreenshot("07-playlist")
        waitFor(title, "the playlist's title changed")

        if !isPad {
            tap(text(containing: "Home on the Range"), "Home on the Range isn't in the playlist")
            tap(app.buttons["Next song in playlist"].firstMatch, "the song has no button for the next one")
            let description = text(containing: "Simple open chords")
            waitFor(description, "the next song didn't open")
            keepScreenshot("34-tab-in-playlist")
            pressEscape()
            waitUntilGone(description, "Esc didn't close the tab")
            waitFor(title, "Esc didn't go back to the playlist")

            text(containing: "Oh! Susanna").press(forDuration: 1.5)
            let favorite = app.buttons["Add to favorites"].firstMatch
            waitFor(favorite, "the song's menu doesn't add it to Favorites")
            keepScreenshot("playlist-song-menu")
            favorite.tap()
            waitFor(text(containing: "Added to favorites"), "nothing says the song was added to Favorites")

            text(containing: "Home on the Range").swipeLeft()
            let remove = app.buttons["Remove from playlist"].firstMatch
            // a long enough swipe removes the song by itself
            if remove.waitForExistence(timeout: 2) { remove.tap() }
            let undo = app.buttons["Undo"].firstMatch
            waitFor(undo, "nothing offers to put the song back")
            keepScreenshot("playlist-song-removed")
            undo.tap()
            waitFor(text(containing: "Home on the Range"), "Undo didn't put the song back")

            tap(listMenu, "the playlist has no menu")
            tap(app.buttons["Edit title and description"].firstMatch, "the menu doesn't change the title")
            let titleField = app.textFields.matching(NSPredicate(format: "value == %@", "Campfire")).firstMatch
            waitFor(titleField, "the sheet doesn't have the title")
            keepScreenshot("playlist-details")
            app.buttons["Cancel"].firstMatch.tap()
            waitUntilGone(titleField, "Cancel didn't close the sheet")
        }

        pressEscape()
        waitUntilGone(title, "Esc didn't go back")
        waitFor(campfireRow(containing: "Easy songs everyone knows"), "opening the playlist changed its title or description")

        // the rest is the same on an iPad
        if isPad { return }
        let recent = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Recently played")).firstMatch
        waitFor(recent, "Recently played isn't on the Playlists page")
        keepScreenshot("playlists-with-saved-search")
        recent.tap()
        waitFor(text(containing: "Greensleeves"), "Recently played didn't open, or shows no songs")
        keepScreenshot("09b-saved-search")
        tap(app.navigationBars.buttons["More options"].firstMatch, "Recently played has no menu")
        tap(app.buttons["Delete"].firstMatch, "the menu has no Delete")
        tap(app.alerts.buttons["Delete"].firstMatch, "deleting doesn't ask first")
        let undo = app.buttons["Undo"].firstMatch
        waitFor(undo, "deleting can't be undone")
        waitUntilGone(recent, "it wasn't deleted")
        undo.tap()
        waitFor(recent, "Undo didn't bring it back")

        let sunday = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Sunday practice")).firstMatch
        waitFor(sunday, "Sunday practice isn't on the Playlists page")
        sunday.swipeLeft()
        tap(app.buttons["Delete"].firstMatch, "swiping a playlist doesn't offer to delete it")
        confirmDelete("Delete playlist?", screenshot: "playlist-row-delete-question")
        waitUntilGone(sunday, "the playlist wasn't deleted")

        tap(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Wedding set")).firstMatch, "Wedding set isn't on the Playlists page")
        tap(app.navigationBars.buttons["Share playlist"].firstMatch, "the playlist has no Share button")
        expectProNeeded("Sharing playlists needs Tabs Lite Pro.", screenshot: "pro-needed-share")
        waitFor(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Subscribe for")).firstMatch, "the account screen has no prices")
        keepScreenshot("15-account")
    }

    /// iOS ending the app in the background, which the simulator only does when asked
    func testTheAppOpensOnTheScreenItWasLeftOn() {
        launch("-restoreScreens", "-route", "tabslite://myplaylist/1")
        tap(text(containing: "Amazing Grace"), "the playlist didn't open")
        waitFor(app.buttons["Next song in playlist"].firstMatch, "the song didn't open")
        XCUIDevice.shared.press(.home)
        XCTAssertTrue(app.wait(for: .runningBackground, timeout: Self.wait) || app.state == .runningBackgroundSuspended, "the app is still in front")
        // iOS saves the window's state a moment after the app leaves the front
        Thread.sleep(forTimeInterval: 3)
        app.terminate()

        launch("-restoreScreens")
        waitFor(app.buttons["Next song in playlist"].firstMatch, "the song didn't open again")
        keepScreenshot("restored-song")
        app.navigationBars.buttons.firstMatch.tap()
        waitFor(text(containing: "Oh! Susanna"), "the playlist isn't under the song")
    }

    /// On an iPad in landscape: the tab beside the list, then with the list hidden, which leaves room for two columns. The next
    /// song replaces the one showing, in the same place in the navigation stack.
    func testTheListBesideTheTab() throws {
        try XCTSkipUnless(isPad)
        XCUIDevice.shared.orientation = .landscapeLeft
        launch("-columns", "2", "-fitSong", "-route", "tabslite://entry/13")
        waitForVerse { $0 > 300 }
        keepScreenshot("ipad-landscape-list-and-tab")
        app.buttons["Hide the list"].firstMatch.tap()
        let show = app.buttons["Show the list"].firstMatch
        waitFor(show, "the list didn't hide")
        waitForVerse { $0 < 100 }
        keepScreenshot("ipad-two-columns-fitted")
        show.tap()
        waitForVerse { $0 > 300 }

        // Campfire's second song, which isn't in the list of favorites, then its third by what its description says
        XCTAssertTrue(text(containing: "Home on the Range").exists, "the first song isn't the one open")
        app.buttons["Next song in playlist"].firstMatch.tap()
        waitFor(text(containing: "Simple open chords"), "the next song didn't open")
        XCTAssertFalse(text(containing: "Home on the Range").exists, "the first song is still open")

        // the editor covers both columns, and is left for them
        // opened from the song's menu, not a link, which would close the song first; the list's bar has a More button too
        let songBar = app.navigationBars.containing(NSPredicate(format: "label == %@", "Hide the list")).firstMatch
        songBar.buttons["More"].firstMatch.tap()
        tap(app.buttons["Edit tab"].firstMatch, "the menu has no Edit tab")
        tap(app.buttons["New version"].firstMatch, "it didn't ask what to make of the tab")
        let editor = app.navigationBars["New version"].firstMatch
        waitFor(editor, "the editor didn't open")
        XCTAssertEqual(editor.frame.width, app.windows.firstMatch.frame.width, accuracy: 1, "the editor doesn't cover the window")
        keepScreenshot("ipad-landscape-editor")
        editor.buttons["Cancel"].firstMatch.tap()
        waitUntilGone(editor, "the editor didn't close")
        waitFor(text(containing: "Simple open chords"), "the song isn't there any more")
    }

    // MARK: a tab

    /// Signed out, the popup that offers to sync a note opens once the note's sheet has closed, and can keep it on the device. On another
    /// tab, picking an easier key transposes it, its song is fitted on the page from the sheet, and the menu's view modes leave out the chords.
    /// An invite link asks to sign in on its join sheet. Last, a Pro setting signs in to an account with Pro in its popup, and is then applied.
    func testNoteSignedOutThenChangingHowATabIsShown() {
        let invite = "tabslite://playlist/c4010000000000000000000000000006?invite=\(inviteSecret)"
        launch("-signedOut", "-pro", "-route", "tabslite://tab/sample-susanna", "-laterRoutes", "tabslite://tab/sample-when-the-saints \(invite) tabslite://settings/advanced tabslite://tv?code=BCDFGHJK")
        tap(app.buttons["Add note"].firstMatch, "the tab has no button to add a note")
        let field = app.descendants(matching: .any).matching(NSPredicate(format: "placeholderValue == %@", "Only you can see this note")).firstMatch
        tap(field, "the note didn't open")
        field.typeText("Capo 2")
        // what was written isn't lost without asking
        app.navigationBars.buttons["Close"].firstMatch.tap()
        let discardNote = app.buttons["Discard"].firstMatch
        waitFor(discardNote, "closing the note didn't ask first")
        // it's a popover, which has no Cancel button: tapping outside it keeps editing
        app.descendants(matching: .any)["PopoverDismissRegion"].firstMatch.tap()
        waitUntilGone(discardNote, "tapping outside the question didn't close it")
        // `field` is found by its placeholder, which it only has while it's empty
        waitFor(app.descendants(matching: .any).matching(NSPredicate(format: "value == %@", "Capo 2")).firstMatch, "what was written is gone")
        app.buttons["Save"].firstMatch.tap()
        let onDevice = app.buttons["Save only on this device"].firstMatch
        waitFor(onDevice, "nothing offers to save the note on this device")
        keepScreenshot("note-signed-out")
        onDevice.tap()
        waitUntilGone(onDevice, "the popup didn't close")
        // the note is a button, which hides the text in it
        waitFor(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", "Capo 2")).firstMatch, "the note isn't on the tab")

        openNextRoute()
        waitFor(text(containing: "When the Saints"), "the next tab didn't open")
        let key = app.buttons["tab-key"].firstMatch
        waitFor(key, "the tab doesn't say its key")
        let written = key.label
        key.tap()
        let easier = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Key of A (-2)")).firstMatch
        waitFor(easier, "the easier keys didn't open")
        keepScreenshot("18j-easier-keys")
        easier.tap()
        waitUntilGone(easier, "picking a key didn't close the list")
        XCTAssertTrue(waitUntil { key.label != written }, "the tab still says the key it's written in")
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

        openNextRoute()
        waitFor(app.buttons["Sign in with Google"].firstMatch, "the join sheet has no way to sign in")
        keepScreenshot("join-signed-out")
        app.buttons["Close"].firstMatch.tap()
        waitUntilGone(app.buttons["Sign in with Google"].firstMatch, "the join sheet didn't close")

        // a Pro setting, for someone whose account has Pro but who is signed out
        openNextRoute()
        let immersive = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Full screen")).firstMatch
        tap(immersive, "the advanced settings didn't open")
        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Always")).firstMatch, "the setting has no choices")
        let google = app.buttons["Sign in with Google"].firstMatch
        waitFor(google, "nothing offers to sign in")
        keepScreenshot("pro-needed-signed-out")
        google.tap()
        waitUntilGone(google, "signing in didn't close the popup")
        XCTAssertTrue(waitUntil { "\(immersive.label) \(immersive.value ?? "")".contains("Always") }, "what was picked wasn't applied after signing in")

        // a TV's code from its link, which nothing approves until the user does; no TV is waiting with this one
        openNextRoute()
        let approve = app.buttons["Sign in on the TV"].firstMatch
        waitFor(approve, "the link to sign a TV in didn't open its screen")
        XCTAssertFalse(text(containing: "No TV is waiting").exists, "the link approved the code by itself")
        keepScreenshot("tv-approval")
        approve.tap()
        waitFor(text(containing: "No TV is waiting"), "approving didn't say that no TV has the code")
    }

    /// Dragging the edge of the pinned chords shows more of them: above the tab, and in landscape down its side, where a sheet
    /// opens over them and the tab still scrolls. Dragged shut, they're unpinned. Then an invite link asks to join the playlist, which
    /// can't be read until the user does, even after they close that. Last, a song's other kinds of tab are in closed sections under the
    /// versions of the tab's own kind, and replace the tab when picked, and a tag made in the tags sheet is on the song after Done.
    func testPinnedChordsThenJoiningAPlaylistThenVersionsAndTags() {
        let invite = "tabslite://playlist/c4010000000000000000000000000006?invite=\(inviteSecret)"
        launch("-pinChords", "-route", "tabslite://tab/sample-amazing-grace", "-laterRoutes", "\(invite) tabslite://tab/sample-amazing-grace")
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
        keepScreenshot("18-simplify-landscape")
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
        waitFor(app.navigationBars["Amazing Grace"].firstMatch, "the bar doesn't name the song once its name has scrolled away")

        // past the last chord (ANDROID-71)
        drag(side, by: CGVector(dx: 250, dy: 0))
        waitUntilGone(side, "dragging them shut didn't unpin them")
        XCUIDevice.shared.orientation = .portrait

        openNextRoute()
        let join = app.buttons["join-button"]
        waitFor(join, "the invite link didn't ask to join")
        keepScreenshot("join-playlist")
        app.buttons["Close"].firstMatch.tap()
        waitUntilGone(join, "the join sheet didn't close")
        tap(app.buttons["Join"], "the playlist doesn't offer to join")
        tap(join, "the join sheet didn't open again")
        waitFor(text(containing: "Choir practice"), "the playlist didn't open after joining")
        keepScreenshot("23-playlist-shared-with-you")

        openNextRoute()
        tap(app.buttons["tab-versions"].firstMatch, "the tab has no button for its versions")
        let chords = app.staticTexts["Chords (3)"].firstMatch
        waitFor(chords, "the versions didn't open")
        app.staticTexts["Guitar tabs (1)"].firstMatch.tap()
        let guitarTab = text(containing: "Intermediate")
        waitFor(guitarTab, "the section of guitar tabs didn't open")
        keepScreenshot("25d-versions")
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
        keepScreenshot("25i-tags", moves: true)
        // the keyboard has a Done of its own, which leaves the sheet open
        let done = app.navigationBars.buttons["Done"].firstMatch
        done.tap()
        waitUntilGone(done, "the tags didn't close")
        waitFor(app.buttons["Campfire"].firstMatch, "the tag isn't on the song")
    }

    /// The message offering to calibrate chord following opens the calibration panel. While following, a tap on a chord goes
    /// there, and a long press lists the line's chords to open.
    func testCalibratingChordFollowing() {
        launch("-chordCalibration", "offered", "-route", "tabslite://tab/sample-amazing-grace")
        let calibrate = app.buttons["Calibrate"]
        waitFor(calibrate, "the message doesn't offer to calibrate")
        keepScreenshot("27-chord-calibration-offered")
        calibrate.tap()
        allowMicrophoneIfAsked()
        waitFor(text(containing: "Now: G"), "the calibration panel didn't open")
        keepScreenshot("28-chord-calibration")
        let chord = app.descendants(matching: .any).matching(NSPredicate(format: "label == 'C' AND (elementType == %lu OR elementType == %lu)", XCUIElement.ElementType.link.rawValue, XCUIElement.ElementType.button.rawValue)).firstMatch
        tap(chord, "the tab's chords can't be tapped")
        waitFor(text(containing: "Now: C"), "the tap didn't move the position")
        let tip = text(containing: "Long press a chord")
        waitFor(tip, "nothing says how to open a chord")
        // not waiting for the screen to settle, as the tip closes by itself after a while
        keepScreenshot("follow-tapped-chord", moves: true)
        // it covers the panel's buttons until it's tapped
        tip.tap()
        waitUntilGone(tip, "the tip didn't close")

        chord.press(forDuration: 1.5)
        let chart = app.collectionViews.buttons["D"].firstMatch
        // the simulator can freeze for seconds as the press starts, and by then the app only sees it end
        if !chart.waitForExistence(timeout: 5) { chord.press(forDuration: 1.5) }
        waitFor(chart, "the long press didn't list the line's chords")
        keepScreenshot("follow-chord-menu")
        chart.tap()
        let chartBar = app.navigationBars["D"]
        waitFor(chartBar, "the chord's chart didn't open")
        chartBar.buttons["Done"].tap()
        waitUntilGone(chartBar, "the chord's chart didn't close")

        app.buttons["Next chord"].tap()
        waitFor(text(containing: "Now: G"), "Next chord didn't move the position")
    }

    // MARK: the tuner

    /// All of a 12-string guitar's strings fit on the screen, and making a tuning from its standard one goes back to the tuner with it.
    /// The tuner offers the tuning that was starred, and has everything on the screen with the phone on its side too.
    func testTuningA12StringGuitarThenMakingATuning() {
        launch("-pro", "-tab", "tuner", "-route", "tabslite://tunings/guitar12")
        let star = app.switches["Favorite tuning"].firstMatch
        tap(star, "the tunings have no star")
        XCTAssertTrue(waitUntil { star.isSelected || star.value as? String == "1" }, "the tuning wasn't starred")
        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Standard")).firstMatch, "the tunings didn't open")
        let lastString = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "String 12,")).firstMatch
        waitFor(lastString, "the tuner has no twelfth string")
        keepScreenshot("tuner-12-string", moves: true)
        for number in 1...12 {
            expectAboveTabBar(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "String \(number),")).firstMatch, "string \(number)")
        }
        let tone = app.buttons["Play reference tone"].firstMatch
        expectAboveTabBar(tone, "the reference tone's button")

        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "12-string guitar · Standard,")).firstMatch, "the tuner doesn't say its tuning")
        tap(app.buttons["Create custom tuning"].firstMatch, "the tunings have no button to make one")
        let editor = app.navigationBars["New tuning"]
        waitFor(editor, "the new tuning didn't open")
        keepScreenshot("new-tuning")
        editor.buttons["Save tuning"].firstMatch.tap()
        waitFor(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "12-string guitar · My tuning")).firstMatch, "saving didn't go back to the tuner")

        let favorite = app.buttons["12-string guitar · Standard"].firstMatch
        tap(favorite, "the tuner doesn't offer the starred tuning")
        XCTAssertTrue(waitUntil { favorite.isSelected }, "the starred tuning wasn't picked")
        XCUIDevice.shared.orientation = .landscapeLeft
        // the frames change until the screen has finished turning
        var last = CGRect.null
        XCTAssertTrue(waitUntil {
            defer { last = tone.frame }
            return app.frame.width > app.frame.height && tone.frame == last
        }, "the screen didn't turn")
        keepScreenshot("tuner-12-string-landscape", moves: true)
        expectAboveTabBar(lastString, "string 12, sideways,")
        expectAboveTabBar(tone, "the reference tone's button, sideways,")
    }

    /// Fails unless all of the element is between the window's sides and above the tab bar; `isHittable` is true of one that's partly covered
    private func expectAboveTabBar(_ element: XCUIElement, _ name: String, file: StaticString = #filePath, line: UInt = #line) {
        let frame = element.frame
        let window = app.windows.firstMatch.frame
        XCTAssertTrue(frame.minX >= window.minX && frame.maxX <= window.maxX, "\(name) is off the side of the screen", file: file, line: line)
        XCTAssertLessThanOrEqual(frame.maxY, app.tabBars.firstMatch.frame.minY, "\(name) is under the tab bar", file: file, line: line)
    }

    // MARK: writing tabs

    /// Frets are typed into the staff on a keyboard, which hides the fret pad until it's asked for. The review sheet loads the
    /// song's details again after they failed to load. Then, on a tab: leaving the editor with changes asks first. Text that wraps
    /// draws the dots under its simplified chords itself, which mustn't keep them from being tapped. The menu in the chord's sheet that
    /// picks the instrument can't show the alert that one needs Pro itself, so the sheet does. Last, a draft of a tab that has changed
    /// since can be replaced with the tab as it is now, once the user says so, and a tab is sent.
    func testTypingFretsThenASimplifiedChordThenAnOldDraft() {
        launch(
            "-fretPad", "-songLoadFails", "-simplifyLevel", "0", "-drafts", "-tabChangedSinceDraft",
            "-route", "tabslite://create/song-greensleeves/sample-greensleeves",
            "-laterRoutes", "tabslite://tab/sample-scarborough tabslite://settings/drafts tabslite://create/song-greensleeves/no-such-tab tabslite://create/song-greensleeves/sample-greensleeves"
        )
        let clearNote = app.buttons["Clear note"].firstMatch
        waitFor(clearNote, "the fret pad didn't open")
        keepScreenshot("17-fret-pad")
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
        let review = app.navigationBars["Ready to save?"].firstMatch
        review.buttons["Close"].firstMatch.tap()
        waitUntilGone(review, "the review didn't close")

        openNextRoute()
        waitFor(text(containing: "arpeggios"), "the tab didn't open")
        keepScreenshot("18g-simplified-tab")

        // the editor covers the tab, which stops scrolling under it, and is left for the same tab
        let play = app.buttons["Play"].firstMatch
        let moreFrame = app.navigationBars.buttons["More"].firstMatch.frame
        let more = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: moreFrame.midX, dy: moreFrame.midY))
        play.tap()
        waitUntilGone(play, "the tab didn't start scrolling")
        // the bars hide while it scrolls, and a tap shows them for a few seconds: below the end of the song, where there's no chord to open
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.8)).tap()
        // by its place, as looking for it can take CI's simulator longer than it stays
        more.tap()
        tap(app.buttons["Edit tab"].firstMatch, "the menu has no Edit tab")
        tap(app.buttons["New version"].firstMatch, "it didn't ask what to make of the tab")
        let cancel = app.navigationBars.buttons["Cancel"].firstMatch
        waitFor(cancel, "the editor didn't open")
        // which moves the details down as it appears
        waitFor(app.buttons["Read the guide"].firstMatch, "the editor doesn't offer the guide")
        tap(app.buttons["Difficulty: Set difficulty"].firstMatch, "the editor has no difficulty")
        tap(app.buttons["Intermediate"].firstMatch, "the difficulties didn't open")
        waitFor(app.buttons["Difficulty: Intermediate"].firstMatch, "the difficulty didn't change")
        cancel.tap()
        waitFor(text(containing: "Save as a draft?"), "leaving with changes didn't ask first")
        keepScreenshot("editor-leave")
        // the first is the editor's own, which only ⌘S presses
        let saveDraft = app.buttons.matching(identifier: "Save draft")
        saveDraft.element(boundBy: saveDraft.count - 1).tap()
        waitUntilGone(cancel, "the editor didn't close")
        waitFor(play, "the tab went on scrolling under the editor")

        // "Fingerpick the A arpeggios" comes after every line of lyrics
        let chords = app.links.matching(NSPredicate(format: "label == 'A'"))
        let count = chords.count
        XCTAssertGreaterThan(count, 0, "no links for the simplified chords")
        chords.element(boundBy: count - 1).tap()
        waitFor(app.buttons["Am · In the tab"], "the chord sheet didn't open")
        keepScreenshot("18h-simplified-chord")

        tap(app.buttons["Chord settings"].firstMatch, "the chord sheet has no settings")
        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Instrument")).firstMatch, "the settings have no instrument")
        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Tenor banjo")).firstMatch, "the instruments didn't open")
        expectProNeeded("This instrument needs Tabs Lite Pro.", screenshot: "pro-needed-instrument")

        openNextRoute()
        let draft = text(containing: "Fix to a tab")
        waitFor(draft, "the drafts didn't open")
        keepScreenshot("25f-drafts")
        // the one just saved
        let version = text(containing: "Scarborough Fair · Traditional")
        waitFor(version, "leaving didn't save a draft")
        version.swipeLeft()
        let delete = app.buttons["Delete"].firstMatch
        // a long enough swipe deletes it by itself
        if delete.waitForExistence(timeout: 3) { delete.tap() }
        waitUntilGone(version, "the draft wasn't deleted")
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
        keepScreenshot("16-visual-editor")

        openNextRoute()
        waitFor(text(containing: "Couldn't prefill tab"), "the editor doesn't say it couldn't fill in the tab")
        keepScreenshot("editor-not-filled-in")
        app.alerts.buttons["Close"].firstMatch.tap()
        waitUntilGone(app.alerts.firstMatch, "the message didn't close")

        // in landscape the fret pad is beside the staff
        openNextRoute()
        waitFor(clearNote, "the fret pad didn't open")
        XCUIDevice.shared.orientation = .landscapeLeft
        let firstKey = app.buttons["Previous column"].firstMatch
        XCTAssertTrue(waitUntil { firstKey.exists && firstKey.frame.minX > app.windows.firstMatch.frame.width * 0.45 }, "the fret pad isn't beside the staff")
        keepScreenshot("17-fret-pad-landscape")
        XCUIDevice.shared.orientation = .portrait

        // what's missing is set where the review says, and closing the review once the tab is sent closes the editor
        // the last chip, which may be past the edge of the screen
        let difficulty = app.buttons["Difficulty: Set difficulty"].firstMatch
        waitFor(difficulty, "the details aren't back in portrait")
        difficulty.swipeLeft()
        tap(app.buttons["Add description"].firstMatch, "the editor has no description")
        let details = app.navigationBars["Tab details"].firstMatch
        waitFor(details, "the details didn't open")
        waitFor(app.keyboards.firstMatch, "the description doesn't have the keyboard")
        app.typeText("Easier to play")
        keepScreenshot("editor-details")
        details.buttons["Done"].firstMatch.tap()
        waitUntilGone(details, "the details didn't close")
        app.buttons["Review and submit"].firstMatch.tap()
        tap(app.buttons["Fix"].firstMatch, "the review doesn't say the difficulty is missing")
        tap(app.buttons["Difficulty, Set difficulty"].firstMatch, "Fix didn't open the details")
        tap(app.buttons["Novice"].firstMatch, "the difficulties didn't open")
        details.buttons["Done"].firstMatch.tap()
        waitUntilGone(details, "the details didn't close")
        app.buttons["Review and submit"].firstMatch.tap()
        let save = app.buttons["Save private tab"].firstMatch
        waitFor(save, "the review didn't open")
        keepScreenshot("editor-review-ready")
        save.tap()
        let created = text(containing: "Tab created!")
        waitFor(created, "the tab wasn't saved")
        keepScreenshot("editor-submitted")
        app.navigationBars.buttons["Close"].firstMatch.tap()
        waitUntilGone(created, "the review didn't close")
        waitUntilGone(cancel, "the editor of the tab that was sent is still open")
    }

    // MARK: sharing with people

    /// The author of a private tab takes someone's access away, submits it and cancels the review, and deletes it, which closes
    /// its screen. All but cancelling asks first. Then, on another tab with the bars hidden and the autoscroll button invisible, tapping the
    /// tab brings them back, which is the only way to stop. The Cast button's picker connects to a TV browser with the code it shows; while
    /// casting, the toolbar leaves room for the title, so favoriting and sharing are in the menu.
    func testOwnPrivateTabThenAutoscrollingAndCasting() {
        launch(
            "-pro", "-hiddenAutoscroll", "-route", "tabslite://tab/sample-wayfaring-stranger", "-openSheet", "shareTab",
            "-laterRoutes", "tabslite://tab/sample-amazing-grace"
        )
        let ada = app.buttons["Remove Ada"]
        waitFor(ada, "the share sheet doesn't list who the tab is shared with")
        keepScreenshot("24-private-tab-share-pro")
        ada.tap()
        tap(app.buttons["Remove"], "removing someone didn't ask first")
        waitUntilGone(ada, "Ada wasn't removed")
        app.buttons["Close"].firstMatch.tap()

        let submit = app.buttons["tab-submit"].firstMatch
        waitFor(submit, "the private tab can't be submitted")
        keepScreenshot("22-private-tab")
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

        openNextRoute()
        let play = app.buttons["Play"].firstMatch
        waitFor(play, "the tab has no autoscroll button")
        keepScreenshot("04-tab")
        let button = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: play.frame.midX, dy: play.frame.midY))
        play.tap()
        // its speed and mode show for a moment
        keepScreenshot("autoscroll-controls", moves: true)
        waitUntilGone(app.navigationBars.buttons.firstMatch, "the bars didn't hide")
        // tapped by its place: looking for the pause button takes CI's simulator longer than it stays. While it's
        // hidden, a tap there goes through to the tab, so this only pauses if the first tap showed it.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.8)).tap()
        button.tap()
        waitFor(play, "tapping the tab didn't show the pause button")

        // added to one playlist, it goes on as that playlist's tab
        let nextSong = app.buttons["Next song in playlist"].firstMatch
        XCTAssertFalse(nextSong.exists, "the tab wasn't opened on its own")
        app.navigationBars.buttons["More"].firstMatch.tap()
        tap(app.buttons["Playlists"].firstMatch, "the menu has no Playlists")
        tap(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Wedding set")).firstMatch, "the playlists didn't open")
        app.navigationBars.buttons["Done"].firstMatch.tap()
        waitFor(nextSong, "the tab didn't go on as the playlist's")
        waitFor(text(containing: "Wedding set"), "the tab doesn't say which playlist it's in")
        keepScreenshot("added-to-playlist")

        tap(app.buttons["castButton"].firstMatch, "the tab has no Cast button")
        let code = app.textFields["castCode"]
        waitFor(code, "the picker has no field for a TV browser's code")
        keepScreenshot("18f-cast-picker")
        code.tap()
        XCTAssertTrue(app.buttons["Bedroom"].exists, "the picker doesn't list the TVs")
        code.typeText("ABC234")
        app.buttons["Connect"].tap()
        waitUntilGone(code, "connecting didn't close the picker")
        waitFor(text(containing: "Showing on TV"), "the remote doesn't say the tab is on the TV")
        keepScreenshot("cast-bar")

        XCTAssertFalse(app.navigationBars.buttons["Share"].exists, "the toolbar leaves no room for the title")
        app.navigationBars.buttons["More"].firstMatch.tap()
        waitFor(app.buttons["Remove from favorites"], "the menu has no Remove from favorites")
        XCTAssertTrue(app.buttons["Share"].exists, "the menu has no Share")
    }

    // MARK: helpers

    /// `SampleData.inviteSecret`: the fakes' invite secret
    private let inviteSecret = "fakeInviteSecret0123456789abcdefghijklmnopq"

    /// Starts the app again on the fakes, with these launch arguments (`LaunchArguments`)
    private func launch(_ arguments: String...) {
        app.launchArguments = ["-fakes", "-noAnimations"] + arguments
        app.launch()
    }

    /// Goes back to the first screen and opens the next link of `-laterRoutes`, which takes a fraction of the time launching does. It
    /// doesn't wait, so look next for something the screen before doesn't have.
    private func openNextRoute() {
        let asked = CFNotificationName("com.gbros.tabslite.openNextRoute" as CFString)
        CFNotificationCenterPostNotification(CFNotificationCenterGetDarwinNotifyCenter(), asked, nil, nil, true)
    }

    /// Says yes to the `question` that a Delete button asked
    private func confirmDelete(_ question: String, screenshot: String) {
        waitFor(text(containing: question), "deleting doesn't ask first")
        // the button that asked can still be closing
        let delete = app.buttons.matching(NSPredicate(format: "label == %@", "Delete"))
        XCTAssertTrue(waitUntil { delete.count == 1 }, "the question has no Delete button, or what asked it is still open")
        keepScreenshot(screenshot)
        delete.firstMatch.tap()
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
    private func pickSong(_ name: String, with menuItem: String = "Select") {
        let song = text(containing: name)
        waitFor(song, "\(name) isn't in the list")
        tap(listMenu, "the list has no menu")
        tap(app.buttons[menuItem].firstMatch, "the menu has no \(menuItem)")
        waitFor(app.buttons["Done"].firstMatch, "\(menuItem) didn't start picking songs")
        song.tap()
        // a name squeezed beside the rating has a line for each letter or two, hundreds of points in all
        XCTAssertTrue(waitUntil { song.frame.height < 150 }, "\(name) is too high")
    }

    /// The … menu above a list of songs
    private var listMenu: XCUIElement { app.navigationBars.buttons["More"].firstMatch }

    /// Opens the field that finds songs in the list on the screen
    private func openFilterFromMenu() {
        tap(listMenu, "the list has no menu")
        tap(app.buttons["Filter"].firstMatch, "the menu has no Filter")
    }

    /// Closes the open search field, whose button is called Close from iOS 26
    private func closeSearch() {
        let close = app.buttons.matching(NSPredicate(format: "label == 'Cancel' OR label == 'Close'")).firstMatch
        tap(close, "the search field has no button to close it")
        waitUntilGone(close, "the search field didn't close")
    }

    /// Checks the toolbar for picked songs has these buttons beside how many there are, and that all can be tapped, not under the tab bar
    private func checkPickedSongsToolbar(_ names: [String], screenshot: String) {
        let count = text(containing: "1 selected")
        waitFor(count, "picking a song didn't show the toolbar")
        // other buttons have these names too, like the Playlists tab, so only those beside the count do
        func covered() -> [String] {
            names.filter { name in
                !app.buttons.matching(NSPredicate(format: "label == %@", name)).allElementsBoundByIndex
                    .contains { abs($0.frame.midY - count.frame.midY) < 30 && $0.isHittable }
            }
        }
        // the toolbar and the tab bar are animated
        let canBeTapped = waitUntil { covered().isEmpty }
        keepScreenshot(screenshot)
        XCTAssertTrue(canBeTapped, "some of the toolbar's buttons can't be tapped")
        if !isPad { XCTAssertFalse(tabBarIsShown, "the tab bar is over the toolbar") }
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

    /// Checks for the popup that says `message`, and that Get Pro in it opens the account screen
    private func expectProNeeded(_ message: String, screenshot: String) {
        waitFor(app.staticTexts[message].firstMatch, "nothing says it needs Pro")
        keepScreenshot(screenshot)
        tap(app.buttons["Get Pro"].firstMatch, "the popup has no button to get Pro")
        waitFor(app.navigationBars.matching(NSPredicate(format: "identifier BEGINSWITH %@", "Account")).firstMatch, "Get Pro didn't open the account screen")
    }

    /// Following chords asks for the microphone, unless the simulator already allowed it
    private func allowMicrophoneIfAsked() {
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.buttons["Allow"]
        guard allow.waitForExistence(timeout: 5) else { return }
        // iOS can ignore a tap while the question is still appearing, and it would then cover the next try too
        for _ in 0..<3 where allow.exists {
            allow.tap()
            if allow.waitForNonExistence(timeout: 3) { return }
        }
    }

    /// Keeps a screenshot of the iPhone's tab with this icon, which was just opened, and of the tuner's settings and tunings, which stay
    /// open. Playlists has one in its own test.
    private func keepScreenshotOfTab(_ icon: String) {
        switch icon {
        case "flame":
            waitFor(app.navigationBars["Popular"], "Popular didn't open")
            waitFor(text(containing: "Greensleeves"), "Popular shows no songs")
            keepScreenshot("popular")
        case "tuningfork":
            waitFor(app.navigationBars["Tuner"], "the tuner didn't open")
            // it only listens, and shows a note, once the microphone is allowed, which another test may have done
            let allow = app.buttons["Allow microphone"].firstMatch
            if allow.exists {
                keepScreenshot("tuner-microphone")
                allow.tap()
                allowMicrophoneIfAsked()
                waitUntilGone(allow, "the tuner still asks for the microphone")
            }
            _ = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", " Hz")).firstMatch.waitForExistence(timeout: 3)
            keepScreenshot("11-tuner", moves: true)
            XCUIDevice.shared.orientation = .landscapeLeft
            XCTAssertTrue(waitUntil { app.frame.width > app.frame.height }, "the tuner didn't turn")
            keepScreenshot("tuner-landscape", moves: true)
            XCUIDevice.shared.orientation = .portrait
            XCTAssertTrue(waitUntil { app.frame.width < app.frame.height }, "the tuner didn't turn back")
            app.navigationBars["Tuner"].buttons["Tuner settings"].firstMatch.tap()
            let settings = app.navigationBars["Tuner settings"]
            waitFor(settings, "the tuner's settings didn't open")
            keepScreenshot("19-tuner-settings", moves: true)
            settings.buttons["Done"].firstMatch.tap()
            waitUntilGone(settings, "the tuner's settings didn't close")
            tap(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Guitar · Standard")).firstMatch, "the tuner doesn't say its tuning")
            waitFor(app.navigationBars["Choose tuning"], "the tunings didn't open")
            keepScreenshot("12-tuning-picker")
        case "magnifyingglass":
            waitFor(app.navigationBars["Search"], "Search didn't open")
            keepScreenshot("29-search-tab")
        default: break
        }
    }

    /// Keeps a screenshot for CI to upload, named as in `screenshots.sh` if that takes the screen too, once it stops changing (at most 4
    /// seconds) or with `moves` at once. Wait for what the screen loads before this, as an empty one doesn't change either.
    private func keepScreenshot(_ name: String, moves: Bool = false) {
        // the screen's, since the app's is cut off when the phone is turned
        var screenshot = XCUIScreen.main.screenshot()
        let deadline = Date().addingTimeInterval(4)
        var settled = moves
        while !settled, Date() < deadline {
            Thread.sleep(forTimeInterval: 0.3)
            let next = XCUIScreen.main.screenshot()
            settled = next.pngRepresentation == screenshot.pngRepresentation
            screenshot = next
        }
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
