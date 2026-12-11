import Shared
import XCTest
@testable import TabsLite

/// The bridges' conversions of Firebase values and errors for the shared Kotlin code
final class FirebaseBridgeTests: XCTestCase {
    func testListsKeepTheirNulls() throws {
        let list = try XCTUnwrap(FirebaseValues.plain(["a", NSNull(), "c"]) as? [Any])
        XCTAssertEqual(list.count, 3)
        XCTAssertEqual(list[0] as? String, "a")
        XCTAssertTrue(list[1] is NSNull)
        XCTAssertEqual(list[2] as? String, "c")
    }

    func testMapsLeaveOutTheirNulls() {
        let map = FirebaseValues.plainMap(["a": "x", "b": NSNull()])
        XCTAssertEqual(map.keys.sorted(), ["a"])
    }

    func testAuthNetworkErrorsAreUnavailable() {
        let offline = NSError(domain: "FIRAuthErrorDomain", code: 17020)
        XCTAssertEqual(FirebaseAuthBridge.bridgeError(offline).code, "UNAVAILABLE")
        XCTAssertEqual(FirebaseAuthBridge.bridgeError(URLError(.notConnectedToInternet)).code, "UNAVAILABLE")
    }

    func testOtherAuthErrorsKeepTheirCode() {
        let wrongLink = NSError(domain: "FIRAuthErrorDomain", code: 17052)
        XCTAssertEqual(FirebaseAuthBridge.bridgeError(wrongLink).code, "AUTH_17052")
    }
}

final class SignInLinkTests: XCTestCase {
    func testTheAccountScreenOpensOnTheSettingsTab() {
        let router = Router()
        router.selectedTab = .popular
        router.openAccount()
        XCTAssertEqual(router.selectedTab, .settings)
        XCTAssertEqual(router.paths[.settings], [.account])
        XCTAssertNil(router.paths[.popular])
    }

    func testTheAccountScreenIsntOpenedTwice() {
        let router = Router()
        router.openAccount()
        router.openAccount()
        XCTAssertEqual(router.paths[.settings], [.account])
    }

    func testAFailureIsAnError() {
        let notice = SignInNotice(failure: "the link expired")
        XCTAssertTrue(notice.isError)
        XCTAssertTrue(notice.text.contains("the link expired"))
    }
}
