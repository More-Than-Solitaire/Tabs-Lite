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
        let icons = ["heart", "flame", "music.note.list", "tuningfork", "gearshape"]
        for (index, icon) in icons.enumerated() {
            let item = isPad ? app.buttons.matching(identifier: icon).firstMatch : app.tabBars.buttons.element(boundBy: index)
            if isPad, !item.waitForExistence(timeout: 5), app.buttons["Next Page"].exists {
                app.buttons["Next Page"].tap()
            }
            XCTAssertTrue(item.waitForExistence(timeout: Self.wait), "no tab for \(icon)")
            item.tap()
        }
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

    func testTabLinkShowsTheTab() {
        launch("-route", "tabslite://tab/sample-amazing-grace")
        XCTAssertTrue(text(containing: "Verse").waitForExistence(timeout: Self.wait))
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

    /// While casting, the toolbar leaves room for the title, so favoriting and adding to a playlist are in the menu
    func testCastRemoteHasFavoriteAndAddToPlaylistInItsMenu() {
        launch("-pro", "-casting", "-route", "tabslite://tab/sample-amazing-grace")
        let menu = app.buttons["More"].firstMatch
        XCTAssertTrue(menu.waitForExistence(timeout: Self.wait))
        XCTAssertFalse(app.navigationBars.buttons["Add to playlist"].exists)
        menu.tap()
        let remove = app.buttons["Remove from favorites"]
        XCTAssertTrue(remove.waitForExistence(timeout: Self.wait))
        XCTAssertTrue(app.buttons["Add to playlist"].exists)
        remove.tap()
        waitUntilGone(remove)
        menu.tap()
        XCTAssertTrue(app.buttons["Add to favorites"].waitForExistence(timeout: Self.wait))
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
        launch("-route", "tabslite://playlist/choir-practice?invite=\(inviteSecret)")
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
        waitUntilGone(ada)
        XCTAssertTrue(app.buttons["Remove Grace"].exists)
    }

    func testPlaylistShareSheetListsWhoItsSharedWith() {
        launch("-pro", "-tab", "playlists", "-route", "tabslite://myplaylist/2", "-openSheet", "sharePlaylist")
        let ben = app.buttons["Remove Ben"]
        XCTAssertTrue(ben.waitForExistence(timeout: Self.wait))
        ben.tap()
        waitUntilGone(ben)
        XCTAssertTrue(app.buttons["Remove Grace"].exists)
    }
}
