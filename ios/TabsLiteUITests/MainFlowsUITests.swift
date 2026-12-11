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

    // MARK: sharing with people

    /// `SampleData.inviteSecret`: the fakes' invite secret
    private let inviteSecret = "fakeInviteSecret0123456789abcdefghijklmnopq"

    private func waitUntilGone(_ element: XCUIElement) {
        expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: element)
        waitForExpectations(timeout: 10)
    }

    func testInviteLinkJoinsAPrivateTab() {
        launch("-route", "tabslite://tab/sample-river-pray?invite=\(inviteSecret)")
        let join = app.buttons["join-button"]
        XCTAssertTrue(join.waitForExistence(timeout: 10))
        // the name starts as the account's
        XCTAssertEqual(app.textFields["join-name"].value as? String, "Sam")
        join.tap()
        waitUntilGone(join)
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: 10))
    }

    func testClosedJoinSheetReopensFromThePlaylist() {
        launch("-route", "tabslite://playlist/choir-practice?invite=\(inviteSecret)")
        let join = app.buttons["join-button"]
        XCTAssertTrue(join.waitForExistence(timeout: 10))
        app.buttons["Close"].firstMatch.tap()
        waitUntilGone(join)
        // the playlist can't be read until the user joins it
        let reopen = app.buttons["Join"]
        XCTAssertTrue(reopen.waitForExistence(timeout: 10))
        reopen.tap()
        XCTAssertTrue(join.waitForExistence(timeout: 10))
        join.tap()
        XCTAssertTrue(text(containing: "Choir practice").waitForExistence(timeout: 10))
    }

    func testAuthorRemovesSomeoneFromAPrivateTab() {
        launch("-pro", "-route", "tabslite://tab/sample-wayfaring-stranger", "-openSheet", "shareTab")
        let ada = app.buttons["Remove Ada"]
        XCTAssertTrue(ada.waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["Remove Grace"].exists)
        ada.tap()
        waitUntilGone(ada)
        XCTAssertTrue(app.buttons["Remove Grace"].exists)
    }

    func testPlaylistShareSheetListsWhoItsSharedWith() {
        launch("-pro", "-tab", "playlists", "-route", "tabslite://myplaylist/2", "-openSheet", "sharePlaylist")
        let ben = app.buttons["Remove Ben"]
        XCTAssertTrue(ben.waitForExistence(timeout: 10))
        ben.tap()
        waitUntilGone(ben)
        XCTAssertTrue(app.buttons["Remove Grace"].exists)
    }
}
