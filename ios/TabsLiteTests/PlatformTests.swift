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

    /// Functions passes on URLSession's error when it can't reach the server
    func testFunctionsNetworkErrorsAreUnavailable() {
        XCTAssertEqual(FirebaseValues.bridgeError(URLError(.notConnectedToInternet)).code, "UNAVAILABLE")
        XCTAssertEqual(FirebaseValues.bridgeError(NSError(domain: "somewhere else", code: 14)).code, "UNKNOWN")
    }

    func testOtherAuthErrorsKeepTheirCode() {
        let wrongLink = NSError(domain: "FIRAuthErrorDomain", code: 17052)
        XCTAssertEqual(FirebaseAuthBridge.bridgeError(wrongLink).code, "AUTH_17052")
    }
}

final class RecordingSessionTests: XCTestCase {
    private struct Refused: Error {}
    private var active = false
    private var refuses = false

    private func makeSession() -> RecordingSession {
        RecordingSession(activate: { [unowned self] in
            if self.refuses { throw Refused() }
            self.active = true
        }, deactivate: { [unowned self] in self.active = false })
    }

    /// The tuner opens before the tab that was following chords closes
    func testTheSessionLastsUntilItsLastUserStops() throws {
        let session = makeSession()
        try session.begin()
        try session.begin()
        session.end()
        XCTAssertTrue(active)
        session.end()
        XCTAssertFalse(active)
    }

    func testAMicrophoneThatCantStartDoesntEndTheOthersSession() throws {
        let session = makeSession()
        try session.begin()
        refuses = true
        XCTAssertThrowsError(try session.begin())
        XCTAssertTrue(active)
        session.end()
        XCTAssertFalse(active)
    }
}

final class PickedFilesTests: XCTestCase {
    func testAPickedFileIsWrittenReadAndDeleted() throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("My backup \(UUID().uuidString).json")
        let document = PickedFiles.document(url)
        XCTAssertEqual(PickedFiles.url(document), url)
        let files = PickedDocumentFiles()
        try files.write(document: document, bytes: Data("{}".utf8).kotlinBytes)
        XCTAssertEqual(files.readText(document: document), "{}")
        try files.delete(document: document)
        XCTAssertNil(files.readText(document: document))
    }
}

final class SignInLinkTests: XCTestCase {
    func testTheAccountScreenOpensInTheSettings() {
        let router = Router()
        router.selectedTab = .popular
        router.openAccount()
        XCTAssertTrue(router.showingSettings)
        XCTAssertEqual(router.settingsPath, [.account])
        XCTAssertEqual(router.selectedTab, .popular)
        XCTAssertNil(router.paths[.popular])
    }

    func testTheAccountScreenIsntOpenedTwice() {
        let router = Router()
        router.openAccount()
        router.openAccount()
        XCTAssertEqual(router.settingsPath, [.account])

        // or over the settings, when it's open on a tab (to sign in and rate a tab)
        let onATab = Router()
        onATab.push(.account)
        onATab.openAccount()
        XCTAssertFalse(onATab.showingSettings)
    }

    func testSigningInGoesBackToWhatItWasFor() {
        let router = Router()
        router.push(.tab(tabId: "a"))
        router.push(.signIn)
        XCTAssertTrue(router.isSigningIn)
        router.openAccount()
        XCTAssertFalse(router.showingSettings, "the account screen is already open")

        router.finishSignIn()
        XCTAssertEqual(router.paths[.favorites], [.tab(tabId: "a")])
        XCTAssertEqual(router.signInNotice?.isError, false)
    }

    func testSigningInFromTheSettingsGoesBackToThem() {
        let router = Router()
        router.showingSettings = true
        router.push(.advancedSettings)
        router.push(.signIn)
        router.finishSignIn()
        XCTAssertTrue(router.showingSettings)
        XCTAssertEqual(router.settingsPath, [.advancedSettings])
    }

    func testTheAccountScreenStaysOpenAfterSigningIn() {
        let router = Router()
        router.openAccount()
        router.finishSignIn()
        XCTAssertEqual(router.settingsPath, [.account])
        XCTAssertNil(router.signInNotice)
    }

    func testAFailureIsAnError() {
        let notice = SignInNotice(failure: "the link expired")
        XCTAssertTrue(notice.isError)
        XCTAssertTrue(notice.text.contains("the link expired"))
    }
}
