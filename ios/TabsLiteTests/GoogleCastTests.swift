import GoogleCast
import Observation
import Shared
import SharedStubs
import XCTest
@testable import TabsLite

/// A Cast SDK without TVs, whose session the tests start
private final class TestCastBridge: NSObject, Shared.CastBridge {
    private(set) var listener: (any Shared.CastBridgeListener)?
    func start(listener: any Shared.CastBridgeListener) { self.listener = listener }
    private(set) var discovering = false
    private(set) var connectingTo: String?
    func discover(on: Bool) { discovering = on }
    func connect(deviceId: String) { connectingTo = deviceId }
    func send(message: String) {}
    func disconnect(stopTvApp: Bool) {}
}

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
        for name in ["didUpdateDeviceList", "didHaveDiscoveredDeviceWhenStartingDiscovery"] {
            let selector = NSSelectorFromString(name)
            XCTAssertTrue(bridge.responds(to: selector), name)
            XCTAssertNotNil(protocol_getMethodDescription(GCKDiscoveryManagerListener.self, selector, false, true).name, name)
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
            fontSizeSp: 20, autoscrollSpeed: KotlinFloat(float: 0.25), useFlats: KotlinBoolean(bool: true), chords: ["Em7", "G"], simplifyLevel: KotlinInt(int: 1),
            position: KotlinFloat(float: 2.5)
        )
        let remote = SharedStubs.TabRemoteUiState(Shared.TabRemoteUiState(tvName: "Den", tv: tv, connecting: false, waitingForApp: false, reconnecting: false, problem: .castTabNotShown))
        XCTAssertEqual(remote.tvName, "Den")
        XCTAssertFalse(remote.isConnecting)
        XCTAssertEqual(remote.shownTabId, "1")
        XCTAssertEqual(remote.transpose, 3)
        XCTAssertTrue(remote.isSimplified && remote.isAutoscrolling)
        XCTAssertEqual(remote.progress, 0.5)
        XCTAssertEqual(remote.position, 2.5)
        XCTAssertEqual(remote.autoscrollSpeed, 0.25)
        XCTAssertEqual(remote.useFlats, true)
        XCTAssertEqual(remote.hasChords, true)
        XCTAssertTrue(remote.isReady)
        XCTAssertEqual(remote.problem, SharedStubs.MessageKey(.castTabNotShown))
    }

    func testTheBarShowsWhatsOnTheTvAwayFromTheRemote() {
        let shared = SharedStubs.CastBarUiState(Shared.CastBarUiState(
            visible: true, tvName: "Den", title: "Wonderwall", connecting: false, waitingForApp: false, reconnecting: false, tabId: "1", entryId: KotlinInt(int: 7)
        ))
        XCTAssertTrue(shared.isVisible)
        XCTAssertEqual(shared.title, "Wonderwall")
        XCTAssertEqual(shared.entryId, 7)

        let store = castingStore()
        store.tvTabId = "sample-greensleeves"
        let bar = FakeCastBarViewModel(store: store)
        XCTAssertEqual(bar.state.title, "Greensleeves")
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        tab.onScreenShown()
        XCTAssertFalse(bar.state.isVisible)
        tab.onScreenHidden()
        XCTAssertTrue(bar.state.isVisible)
    }

    /// The bar over the Kotlin ViewModel tells SwiftUI when it changes, which the fake can't show
    @MainActor
    func testTheBarAppearsWhenCastingStarts() async throws {
        let bridge = TestCastBridge()
        let cast = Shared.CastRepository(transport: BridgedCastTransport(bridge: bridge), scope: Shared.GlobalScope.shared, seekIntervalMs: 100, newSessionId: { "test-session" })
        let bar = CastBarAdapter(Shared.CastBarViewModel(cast: cast))
        // let the adapter take the first state, so what's observed below is the change
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertFalse(bar.state.isVisible)

        let changed = expectation(description: "SwiftUI is told the bar changed")
        withObservationTracking { _ = bar.state } onChange: { changed.fulfill() }
        try XCTUnwrap(bridge.listener).onConnected(tvName: "Den")
        await fulfillment(of: [changed], timeout: 10)
        // it's told just before the change
        await Task.yield()
        XCTAssertTrue(bar.state.isVisible)
        XCTAssertEqual(bar.state.tvName, "Den")
    }

    /// The picker over the Kotlin ViewModel lists the SDK's TVs and connects to the one picked
    @MainActor
    func testThePickerListsAndConnectsToTvs() async throws {
        let bridge = TestCastBridge()
        let cast = Shared.CastRepository(transport: BridgedCastTransport(bridge: bridge), scope: Shared.GlobalScope.shared, seekIntervalMs: 100, newSessionId: { "test-session" })
        let picker = CastPickerAdapter(Shared.CastPickerViewModel(cast: cast))
        picker.opened()
        XCTAssertTrue(bridge.discovering)
        XCTAssertFalse(picker.state.connectsWithCode)

        let listener = try XCTUnwrap(bridge.listener)
        listener.onDevices(devices: [Shared.CastDevice(id: "den", name: "Den", kind: .googleCast, saved: false, needsOpening: false)])
        try await waitUntil { picker.state.devices == [.init(id: "den", name: "Den")] }
        picker.connect(deviceId: "den")
        try await waitUntil { picker.state.session == .connecting(tvName: "Den") && bridge.connectingTo == "den" }
        listener.onConnected(tvName: "Den")
        try await waitUntil { picker.state.session == .connected(tvName: "Den") }

        picker.onCodeChanged(code: "abc 234")
        try await waitUntil { picker.state.codeComplete }
        picker.closed()
        XCTAssertFalse(bridge.discovering)
    }

    /// Waits up to 10 seconds for `condition`, which the Kotlin flows make true
    @MainActor
    private func waitUntil(line: UInt = #line, _ condition: () -> Bool) async throws {
        for _ in 0..<200 where !condition() { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(condition(), line: line)
    }

    func testTheRemoteNamesTheSongOnTheTv() {
        let store = castingStore()
        let tab = FakeTabViewModel(store: store, tabId: "sample-amazing-grace")
        XCTAssertEqual(tab.state.castTitle, "Amazing Grace")
        XCTAssertNil(tab.state.castRemoteOnOtherTab)

        // somebody picks another tab on the TV
        store.tvTabId = "sample-greensleeves"
        XCTAssertEqual(tab.state.castTitle, "Greensleeves")
        XCTAssertEqual(tab.state.castRemoteOnOtherTab?.shownTabId, "sample-greensleeves")

        store.castingTo = nil
        XCTAssertNil(tab.state.castRemoteOnOtherTab)
    }

    func testTheRemoteNamesThePhonesSongUntilTheTvSaysWhatItShows() {
        var state = FakeTabViewModel(store: castingStore(), tabId: "sample-amazing-grace").state
        state.castRemote = SharedStubs.TabRemoteUiState(tvName: "Den")
        XCTAssertEqual(state.castTitle, "Amazing Grace")
        XCTAssertNil(state.castRemoteOnOtherTab)
    }

    func testTheSliderStaysUnderTheFingerWhileTheTvReports() {
        var position = RemoteSliderPosition()
        XCTAssertEqual(position.shown(tvValue: 0.2), 0.2)

        position.draggingChanged(true)
        position.move(to: 0.5)
        position.tvValueChanged()
        XCTAssertEqual(position.shown(tvValue: 0.4), 0.5)

        // let go: it stays there until the TV says something new
        position.draggingChanged(false)
        XCTAssertEqual(position.held, 0.5)
        XCTAssertEqual(position.shown(tvValue: 0.4), 0.5)
        position.tvValueChanged()
        XCTAssertEqual(position.shown(tvValue: 0.6), 0.6)
    }

    private func castingStore() -> FakeStore {
        let store = FakeStore()
        store.isPlus = true
        store.castingTo = "Den"
        return store
    }
}
