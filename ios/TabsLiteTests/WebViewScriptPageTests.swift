import Shared
import WebKit
import XCTest
@testable import TabsLite

/// What the page under test posted, by kind
private final class TestListener: NSObject, Shared.ScriptPageListener {
    private var expected: [String: XCTestExpectation] = [:]
    private(set) var values: [String: String] = [:]
    private let lock = NSLock()

    /// Fulfilled the first time the page posts `type`, even if it already has
    func posted(_ type: String) -> XCTestExpectation {
        lock.withLock {
            let expectation = expected[type] ?? XCTestExpectation(description: "the page posted \(type)")
            expectation.assertForOverFulfill = false
            expected[type] = expectation
            if values[type] != nil { expectation.fulfill() }
            return expectation
        }
    }

    func value(_ type: String) -> String? { lock.withLock { values[type] } }

    func onPosted(text: String) {
        guard let event = PeerPage.shared.decode(text: text) else { return XCTFail("not an event: \(text)") }
        lock.withLock {
            values[event.type] = event.value
            expected[event.type]?.fulfill()
        }
    }

    func onGone() { XCTFail("the web view went away") }
}

/// The page casting to a TV browser runs, in the real web view, with a TV in another one
final class WebViewScriptPageTests: XCTestCase {
    /// A TV browser: answers an offer, and answers each message with it in capitals
    private static let tvScript = """
        const pc = new RTCPeerConnection();
        window.pc = pc;
        pc.ondatachannel = (e) => {
          window.channel = e.channel;
          if (e.channel.label === 'tabslite') e.channel.onmessage = (m) => e.channel.send(m.data.toUpperCase());
        };
        await pc.setRemoteDescription({ type: 'offer', sdp: offer });
        await pc.setLocalDescription(await pc.createAnswer());
        for (let i = 0; i < 50 && pc.iceGatheringState !== 'complete'; i++) await new Promise((done) => setTimeout(done, 100));
        return pc.localDescription.sdp;
        """

    @MainActor
    func testConnectsAndTalksToATv() async throws {
        let phone = WebViewScriptPages().create()
        let listener = TestListener()
        phone.load(html: PeerPage.shared.HTML, listener: listener)
        await fulfillment(of: [listener.posted("offered"), listener.posted("gathered")], timeout: 60)
        let offer = try XCTUnwrap(listener.value("sdp"))
        XCTAssertTrue(offer.contains("a=candidate:"), offer)

        let tv = WKWebView(frame: CGRect(x: 0, y: 0, width: 1, height: 1))
        let window = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.windows.first }.first)
        window.insertSubview(tv, at: 0)
        defer { tv.removeFromSuperview() }
        let result = try await tv.callAsyncJavaScript(Self.tvScript, arguments: ["offer": offer], in: nil, contentWorld: .page)
        phone.run(script: PeerPage.shared.accept(sdp: try XCTUnwrap(result as? String)))
        await fulfillment(of: [listener.posted("accepted"), listener.posted("open")], timeout: 60)

        phone.run(script: PeerPage.shared.send(text: "héllo \"tv\""))
        await fulfillment(of: [listener.posted("message")], timeout: 30)
        XCTAssertEqual(listener.value("message"), "HÉLLO \"TV\"")

        // the TV leaves
        _ = try await tv.callAsyncJavaScript("channel.close()", arguments: [:], in: nil, contentWorld: .page)
        await fulfillment(of: [listener.posted("closed")], timeout: 30)
        phone.close()
        phone.close()
    }

    @MainActor
    func testAnAnswerThatIsntOneFails() async {
        let phone = WebViewScriptPages().create()
        let listener = TestListener()
        phone.load(html: PeerPage.shared.HTML, listener: listener)
        await fulfillment(of: [listener.posted("offered")], timeout: 60)
        phone.run(script: PeerPage.shared.accept(sdp: "not an SDP"))
        await fulfillment(of: [listener.posted("failed")], timeout: 30)
        phone.close()
    }
}
