import XCTest

/// The Apple TV app with its remote, on the fake ViewModels and sample data (`-fakes`)
final class TVUITests: XCTestCase {
    private let app = XCUIApplication()
    private let remote = XCUIRemote.shared
    private static let wait: TimeInterval = 30

    override func setUp() {
        continueAfterFailure = false
    }

    private func launch(_ arguments: String...) {
        app.launchArguments = ["-fakes"] + arguments
        app.launch()
    }

    /// Keeps a screenshot, which CI uploads
    private func keepScreenshot(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    /// The button whose label starts with `label`, such as a card's title
    private func button(_ label: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
    }

    /// Whatever has a label that starts with `label`: tvOS doesn't show menus, their items or dialogs as buttons
    private func anything(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
    }

    /// Whether `element` has the remote's focus, or is the text of the row or menu item that has it
    private func hasFocus(_ element: XCUIElement) -> Bool {
        if element.hasFocus { return true }
        let focused = focusedElement
        guard focused.exists, focused.frame.height < 200 else { return false }
        return focused.frame.contains(CGPoint(x: element.frame.midX, y: element.frame.midY))
    }

    private var focusedElement: XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "hasFocus == true")).firstMatch
    }

    /// Presses the remote's arrows toward `element` until it has focus, wherever tvOS moves it on the way
    private func moveFocus(to element: XCUIElement, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(element.waitForExistence(timeout: Self.wait), "\(element) isn't there", file: file, line: line)
        for _ in 0..<25 where !hasFocus(element) {
            remote.press(direction(to: element))
            usleep(600_000)
        }
        XCTAssertTrue(hasFocus(element), "\(element) didn't get focus", file: file, line: line)
    }

    /// Up or down to the row `element` is in, then left or right along it
    private func direction(to element: XCUIElement) -> XCUIRemote.Button {
        let focused = focusedElement
        guard focused.exists else { return .down }
        let from = focused.frame
        let to = element.frame
        if to.midY > from.maxY || (to.minY >= from.maxY) { return .down }
        if to.midY < from.minY || (to.maxY <= from.minY) { return .up }
        return to.midX > from.midX ? .right : .left
    }

    func testAPopularTabOpensWithTheRemote() {
        launch("-page", "popular")
        let song = button("Scarborough Fair")
        moveFocus(to: song)
        keepScreenshot("tv-popular")
        remote.press(.select)
        XCTAssertTrue(app.buttons["Play"].waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-opened")
        remote.press(.menu)
        XCTAssertTrue(app.buttons["Play"].waitForNonExistence(timeout: Self.wait))
    }

    func testTheRemoteScrollsTheTabAndPlaysIt() {
        launch("-tab", "sample-amazing-grace")
        let play = app.buttons["Play"]
        XCTAssertTrue(play.waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-tab")
        let surface = app.descendants(matching: .any)["tab-surface"].firstMatch
        XCTAssertTrue(surface.waitForExistence(timeout: Self.wait))
        let focused = expectation(for: NSPredicate(format: "hasFocus == true"), evaluatedWith: play)
        wait(for: [focused], timeout: Self.wait)
        remote.press(.down)
        XCTAssertTrue(surface.hasFocus, "Down goes from the controls to the tab")
        remote.press(.down)
        remote.press(.down)
        XCTAssertTrue(surface.hasFocus, "Down scrolls the tab")
        keepScreenshot("tv-tab-scrolled")
        remote.press(.playPause)
        XCTAssertTrue(app.buttons["Pause"].waitForExistence(timeout: Self.wait))
        remote.press(.playPause)
        XCTAssertTrue(play.waitForExistence(timeout: Self.wait))
        // back to the top, then out to the controls
        for _ in 0..<8 where surface.hasFocus {
            remote.press(.up)
            sleep(1)
        }
        XCTAssertFalse(surface.hasFocus, "Up at the top goes back to the controls")
    }

    func testSearchPage() {
        launch("-page", "search")
        XCTAssertTrue(app.searchFields.firstMatch.waitForExistence(timeout: Self.wait) || app.keyboards.firstMatch.exists)
        keepScreenshot("tv-search")
    }

    func testAFavoriteOpensAsOne() {
        launch()
        let song = button("Amazing Grace")
        moveFocus(to: song)
        keepScreenshot("tv-favorites")
        remote.press(.select)
        let favorite = app.buttons["Favorite"]
        XCTAssertTrue(favorite.waitForExistence(timeout: Self.wait))
        XCTAssertTrue(favorite.isSelected)
        XCTAssertFalse(app.buttons["Next song in playlist"].exists, "Favorites aren't played in order as a playlist is")
        keepScreenshot("tv-favorite-tab")
    }

    func testAPlaylistsSongsMoveAndPlayInOrder() {
        launch("-page", "playlists")
        moveFocus(to: app.buttons["Create playlist"])
        keepScreenshot("tv-playlists")
        remote.press(.down)
        moveFocus(to: button("Campfire"))
        remote.press(.select)
        let first = button("1. Oh! Susanna")
        moveFocus(to: first)
        keepScreenshot("tv-playlist")
        remote.press(.select, forDuration: 1.5)
        let moveDown = anything("Move down")
        XCTAssertTrue(moveDown.waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-playlist-menu")
        moveFocus(to: moveDown)
        remote.press(.select)
        XCTAssertTrue(button("2. Oh! Susanna").waitForExistence(timeout: Self.wait))
        XCTAssertFalse(first.exists)

        moveFocus(to: button("1. "))
        remote.press(.select)
        let next = app.buttons["Next song in playlist"]
        XCTAssertTrue(next.waitForExistence(timeout: Self.wait))
        moveFocus(to: next)
        remote.press(.select)
        XCTAssertTrue(app.staticTexts["Oh! Susanna"].waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-playlist-next")
        // Back goes to the playlist, not through its songs
        remote.press(.menu)
        XCTAssertTrue(button("2. Oh! Susanna").waitForExistence(timeout: Self.wait))
    }

    func testATabIsAddedToAPlaylist() {
        launch("-tab", "sample-home-range")
        XCTAssertTrue(app.buttons["Play"].waitForExistence(timeout: Self.wait))
        moveFocus(to: app.buttons["Playlists"])
        remote.press(.select)
        XCTAssertTrue(app.buttons["Campfire"].waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-add-to-playlist")
        moveFocus(to: app.buttons["Campfire"])
        remote.press(.select)
        XCTAssertTrue(app.buttons["Campfire"].waitForNonExistence(timeout: Self.wait))
        XCTAssertTrue(app.buttons["Playlists"].waitForExistence(timeout: Self.wait))
    }

    func testTheSettingsPanelChangesTheTab() {
        launch("-tab", "sample-amazing-grace")
        moveFocus(to: app.buttons["Settings"])
        remote.press(.select)
        let transposeUp = app.buttons["Transpose up"]
        XCTAssertTrue(transposeUp.waitForExistence(timeout: Self.wait))
        moveFocus(to: transposeUp)
        remote.press(.select)
        remote.press(.select)
        XCTAssertTrue(app.staticTexts["+2"].waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-settings")
        remote.press(.menu)
        XCTAssertTrue(transposeUp.waitForNonExistence(timeout: Self.wait))
        XCTAssertTrue(app.buttons["Play"].exists, "Back closes the panel, not the tab")
    }

    func testAPinnedChordOpensItsShapes() {
        launch("-tab", "sample-amazing-grace")
        XCTAssertTrue(app.buttons["Play"].waitForExistence(timeout: Self.wait))
        let surface = app.descendants(matching: .any)["tab-surface"].firstMatch
        moveFocus(to: surface)
        let chord = app.buttons["G"]
        XCTAssertTrue(chord.waitForExistence(timeout: Self.wait))
        remote.press(.right)
        sleep(1)
        XCTAssertFalse(surface.hasFocus, "Right goes from the tab to its chords")
        moveFocus(to: chord)
        remote.press(.select)
        let instrument = anything("Instrument")
        XCTAssertTrue(instrument.waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-chord")
        remote.press(.menu)
        XCTAssertTrue(instrument.waitForNonExistence(timeout: Self.wait))
    }

    func testWideTablatureFits() {
        launch("-tab", "tv-wide-staff")
        let line = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "e|--3")).firstMatch
        XCTAssertTrue(line.waitForExistence(timeout: Self.wait))
        XCTAssertGreaterThan(line.frame.width, app.frame.width / 2)
        XCTAssertLessThanOrEqual(line.frame.maxX, app.frame.maxX)
        keepScreenshot("tv-tablature")
    }

    func testAnEasierKeyIsPicked() {
        launch("-tab", "sample-when-the-saints")
        moveFocus(to: app.buttons["Settings"])
        remote.press(.select)
        moveFocus(to: button("Easier keys"))
        remote.press(.select)
        let easier = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Key of A (-2)")).firstMatch
        moveFocus(to: easier)
        keepScreenshot("tv-easier-keys")
        remote.press(.select)
        XCTAssertTrue(app.staticTexts["-2"].waitForExistence(timeout: Self.wait))
        remote.press(.menu)
        XCTAssertTrue(anything("Key: A · Capo 2 for B").waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-easier-key-picked")
    }

    func testAnArtistsOtherSongs() {
        launch("-tab", "sample-scarborough")
        moveFocus(to: app.buttons["Settings"])
        remote.press(.select)
        let artist = button("Other tabs by Traditional")
        moveFocus(to: artist)
        remote.press(.select)
        XCTAssertTrue(button("Shenandoah").waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-artist")
    }

    func testTheThemeCanBeChosen() {
        launch("-page", "settings")
        moveFocus(to: anything("Appearance"))
        keepScreenshot("tv-app-settings")
        remote.press(.select)
        let dark = anything("Dark")
        moveFocus(to: dark)
        remote.press(.select)
        XCTAssertTrue(anything("Appearance, Dark").waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-app-settings-dark")
    }

    func testSigningInShowsACode() {
        launch("-page", "settings", "-signedOut", "-free")
        moveFocus(to: app.buttons["Account"])
        remote.press(.select)
        XCTAssertTrue(app.staticTexts["BCDF-GHJK"].waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-sign-in")
    }

    func testTheAccountCanBeDeleted() {
        launch("-page", "settings", "-free")
        moveFocus(to: app.buttons["Account"])
        remote.press(.select)
        moveFocus(to: app.buttons["Delete account"])
        keepScreenshot("tv-account")
        remote.press(.select)
        XCTAssertTrue(anything("Delete account?").waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-delete-account")
    }

    func testATabIsRated() {
        launch("-tab", "sample-scarborough")
        moveFocus(to: app.buttons["Settings"])
        remote.press(.select)
        let stars = app.buttons["Rate 4 stars"]
        moveFocus(to: app.buttons["Rate 1 star"])
        moveFocus(to: stars)
        remote.press(.select)
        keepScreenshot("tv-rating")
    }

    func testProIsOffered() {
        launch("-page", "settings")
        moveFocus(to: app.buttons["Account & Pro"])
        remote.press(.select)
        let subscribe = button("Subscribe for")
        moveFocus(to: subscribe)
        keepScreenshot("tv-pro-offer")
        remote.press(.select)
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Pro is active until")).firstMatch.waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-pro")
    }

    func testAProInstrumentLeadsToPro() {
        launch("-tab", "sample-amazing-grace")
        moveFocus(to: app.buttons["Settings"])
        remote.press(.select)
        moveFocus(to: button("Customize"))
        keepScreenshot("tv-settings-locked")
        remote.press(.select)
        XCTAssertTrue(button("Subscribe for").waitForExistence(timeout: Self.wait))
    }

    func testSearchFindsSongsAndSuggests() {
        launch("-page", "search", "-query", "grace")
        XCTAssertTrue(anything("On this Apple TV").waitForExistence(timeout: Self.wait), "songs already here come first")
        // choosing a suggested search looks for it: another suggestion is this one with "chords"
        let suggestion = app.buttons["amazing grace"]
        moveFocus(to: suggestion)
        keepScreenshot("tv-search-suggestions")
        remote.press(.select)
        XCTAssertTrue(suggestion.waitForNonExistence(timeout: Self.wait))
        // its card in the results says how many versions there are
        let result = button("Amazing Grace, John Newton, Chords 2")
        moveFocus(to: result)
        keepScreenshot("tv-search-results")
        remote.press(.select)
        XCTAssertTrue(button("Version 1").waitForExistence(timeout: Self.wait))
    }
}
