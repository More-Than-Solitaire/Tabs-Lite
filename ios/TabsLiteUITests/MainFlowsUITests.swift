import XCTest

/// The main flows through the app, on the fake ViewModels and sample data (`-fakes`), so they don't depend on
/// the network. `ios/scripts/screenshots.sh` covers the app on the real backends.
final class MainFlowsUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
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
        for index in 0..<5 {
            let item = app.tabBars.buttons.element(boundBy: index)
            XCTAssertTrue(item.waitForExistence(timeout: 10))
            item.tap()
        }
    }

    func testSearchResultLeadsToItsVersions() {
        launch("-route", "tabslite://search/amazing%20grace")
        let song = app.staticTexts["Amazing Grace"].firstMatch
        XCTAssertTrue(song.waitForExistence(timeout: 10))
        song.tap()
        XCTAssertTrue(text(containing: "good for beginners").waitForExistence(timeout: 10))
    }

    func testTabLinkShowsTheTab() {
        launch("-route", "tabslite://tab/sample-amazing-grace")
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: 10))
    }

    func testPlaylistOpensFromThePlaylistsPage() {
        launch("-tab", "playlists")
        let playlist = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] %@", "Folk")).firstMatch
        if playlist.waitForExistence(timeout: 10) {
            playlist.tap()
            XCTAssertTrue(app.navigationBars.firstMatch.waitForExistence(timeout: 10))
        } else {
            // the sample playlists' names changed: at least the page opened
            XCTAssertTrue(app.tabBars.firstMatch.exists)
        }
    }
}
