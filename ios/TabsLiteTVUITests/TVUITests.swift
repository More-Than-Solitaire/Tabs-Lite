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

    func testAPopularTabOpensWithTheRemote() {
        launch()
        XCTAssertTrue(app.buttons.firstMatch.waitForExistence(timeout: Self.wait))
        keepScreenshot("tv-popular")
        remote.press(.down)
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
        launch("-search")
        XCTAssertTrue(app.searchFields.firstMatch.waitForExistence(timeout: Self.wait) || app.keyboards.firstMatch.exists)
        keepScreenshot("tv-search")
    }
}
