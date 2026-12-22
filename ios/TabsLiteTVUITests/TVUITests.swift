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

    /// Presses the remote's `direction` until `element` has focus
    private func moveFocus(to element: XCUIElement, _ direction: XCUIRemote.Button, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(element.waitForExistence(timeout: Self.wait), "\(element) isn't there", file: file, line: line)
        for _ in 0..<10 where !element.hasFocus {
            remote.press(direction)
            usleep(500_000)
        }
        XCTAssertTrue(element.hasFocus, "\(element) didn't get focus", file: file, line: line)
    }

    func testAPopularTabOpensWithTheRemote() {
        launch("-page", "popular")
        let song = button("Scarborough Fair")
        moveFocus(to: song, .down)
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

    func testFavoritesOpenWithTheirNextSong() {
        launch()
        let song = button("Amazing Grace")
        moveFocus(to: song, .down)
        keepScreenshot("tv-favorites")
        remote.press(.select)
        let next = app.buttons["Next song in playlist"]
        XCTAssertTrue(next.waitForExistence(timeout: Self.wait))
        let favorite = app.buttons["Favorite"]
        XCTAssertTrue(favorite.isSelected)
        keepScreenshot("tv-favorite-tab")
    }

    func testAPlaylistsSongsMoveAndPlayInOrder() {
        launch("-page", "playlists")
        moveFocus(to: app.buttons["Create playlist"], .down)
        keepScreenshot("tv-playlists")
        remote.press(.down)
        moveFocus(to: button("Campfire"), .right)
        remote.press(.select)
        let first = button("1. Oh! Susanna")
        moveFocus(to: first, .down)
        keepScreenshot("tv-playlist")
        remote.press(.select, forDuration: 1.5)
        let moveDown = app.buttons["Move down"]
        XCTAssertTrue(moveDown.waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-playlist-menu")
        moveFocus(to: moveDown, .down)
        remote.press(.select)
        XCTAssertTrue(button("2. Oh! Susanna").waitForExistence(timeout: Self.wait))
        XCTAssertFalse(first.exists)

        moveFocus(to: button("1. "), .up)
        remote.press(.select)
        let next = app.buttons["Next song in playlist"]
        XCTAssertTrue(next.waitForExistence(timeout: Self.wait))
        moveFocus(to: next, .up)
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
        sleep(1)
        remote.press(.up)
        moveFocus(to: app.buttons["Add to playlist"], .right)
        remote.press(.select)
        XCTAssertTrue(app.buttons["Campfire"].waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-add-to-playlist")
        moveFocus(to: app.buttons["Campfire"], .down)
        remote.press(.select)
        XCTAssertTrue(app.buttons["Campfire"].waitForNonExistence(timeout: Self.wait))
        XCTAssertTrue(app.buttons["Add to playlist"].waitForExistence(timeout: Self.wait))
    }
}
