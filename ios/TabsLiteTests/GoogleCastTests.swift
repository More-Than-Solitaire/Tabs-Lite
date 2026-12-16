import GoogleCast
import Shared
import SharedStubs
import XCTest
@testable import TabsLite

final class GoogleCastTests: XCTestCase {
    /// The SDK calls these by their Objective-C names, and they're all optional: one the SDK doesn't know would
    /// compile and never be called
    func testTheBridgeHasTheMethodsTheSdkCalls() throws {
        let bridge = GoogleCastBridge()
        for name in [
            "sessionManager:willStartSession:",
            "sessionManager:didStartSession:",
            "sessionManager:didFailToStartSession:withError:",
            "sessionManager:didEndSession:withError:",
            "sessionManager:didSuspendSession:withReason:",
            "sessionManager:didResumeSession:",
        ] {
            let selector = NSSelectorFromString(name)
            XCTAssertTrue(bridge.responds(to: selector), name)
            // and that's a method of the SDK's listener
            let method = protocol_getMethodDescription(GCKSessionManagerListener.self, selector, false, true)
            XCTAssertNotNil(method.name, name)
        }
    }

    func testIosLetsTheAppFindTvs() throws {
        let services = try XCTUnwrap(Bundle.main.object(forInfoDictionaryKey: "NSBonjourServices") as? [String])
        XCTAssertEqual(services, ["_googlecast._tcp", "_\(GoogleCastSetup.applicationID)._googlecast._tcp"])
        XCTAssertNotNil(Bundle.main.object(forInfoDictionaryKey: "NSLocalNetworkUsageDescription"))
    }

    func testTheRemoteShowsWhatTheTvSays() {
        let tv = Shared.CastTvMessageState(
            tabId: "1", title: "Wonderwall", transpose: 3, simplify: true, autoscroll: true, progress: 0.5,
            fontSizeSp: 20, autoscrollSpeed: KotlinFloat(float: 0.25), useFlats: KotlinBoolean(bool: true), chords: ["Em7", "G"]
        )
        let remote = SharedStubs.TabRemoteUiState(Shared.TabRemoteUiState(tvName: "Den", tv: tv, reconnecting: false, problem: .castTabNotShown))
        XCTAssertEqual(remote.tvName, "Den")
        XCTAssertEqual(remote.shownTabId, "1")
        XCTAssertEqual(remote.transpose, 3)
        XCTAssertTrue(remote.isSimplified && remote.isAutoscrolling)
        XCTAssertEqual(remote.progress, 0.5)
        XCTAssertEqual(remote.autoscrollSpeed, 0.25)
        XCTAssertEqual(remote.useFlats, true)
        XCTAssertEqual(remote.hasChords, true)
        XCTAssertTrue(remote.isReady)
        XCTAssertEqual(remote.problem, .messageCastTabNotShown)
    }
}
