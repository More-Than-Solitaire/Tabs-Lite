import XCTest

/// What the Apple TV app opens for a phone that casts to it
@MainActor
final class TVRouterTests: XCTestCase {
    func testATabAPhoneOpensIsFromThePhone() {
        let router = TVRouter()
        router.showCast(tabId: "a")
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "a", fromPhone: true)])
        router.showCast(tabId: "b")
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "b", fromPhone: true)])
    }

    func testATabAlreadyShownStaysAsItWasOpened() {
        let router = TVRouter()
        router.open(.tab(tabId: "a"))
        router.showCast(tabId: "a")
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "a", fromPhone: false)])

        router.showCast(tabId: "b")
        router.showCast(tabId: "b")
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "b", fromPhone: true)])
    }

    func testACastTabReplacesAPlaylistsSong() {
        let router = TVRouter()
        router.open(.playlist(playlistId: 1))
        router.open(.playlistEntry(entryId: 2))
        router.showCast(tabId: "a")
        XCTAssertEqual(router.paths[.favorites], [.playlist(playlistId: 1), .tab(tabId: "a", fromPhone: true)])
    }
}
