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
        XCTAssertTrue(row.waitForExistence(timeout: 10), "the Campfire playlist isn't on the Playlists page")
        row.tap()

        let title = app.textFields.matching(NSPredicate(format: "value == %@", "Campfire")).firstMatch
        XCTAssertTrue(title.waitForExistence(timeout: 10), "the playlist's title isn't shown")
        let description = app.descendants(matching: .any).matching(NSPredicate(format: "value == %@", "Easy songs everyone knows")).firstMatch
        XCTAssertTrue(description.waitForExistence(timeout: 10), "the playlist's description isn't shown")

        let edit = app.navigationBars.buttons["Edit"]
        XCTAssertTrue(edit.waitForExistence(timeout: 10))
        edit.tap()
        app.navigationBars.buttons["Done"].tap()
        XCTAssertTrue(title.waitForExistence(timeout: 10), "Edit and Done changed the playlist's title")

        app.navigationBars.buttons["Playlists"].firstMatch.tap()
        XCTAssertTrue(campfireRow(containing: "Easy songs everyone knows").waitForExistence(timeout: 10), "opening the playlist changed its title or description")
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
