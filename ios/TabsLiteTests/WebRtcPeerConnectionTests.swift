import Shared
import StreamWebRTC
import XCTest
@testable import TabsLite

/// What the connection under test reported
private final class TestListener: NSObject, Shared.PeerConnectionListener {
    let gathered = XCTestExpectation(description: "every candidate was found")
    let opened = XCTestExpectation(description: "the channel opened")
    let closed = XCTestExpectation(description: "the TV closed the channel")
    let received = XCTestExpectation(description: "the TV's message arrived")
    private(set) var message: String?

    override init() {
        super.init()
        // the channel and the connection each say so
        closed.assertForOverFulfill = false
    }

    func onGathered() { gathered.fulfill() }
    func onChannelOpen() { opened.fulfill() }
    func onInterrupted() {}
    func onLinkUp() {}
    func onClosed() { closed.fulfill() }
    func onMessage(text: String) {
        message = text
        received.fulfill()
    }
}

/// Fulfills its expectation when a step is done, and fails the test when it fails
private final class TestCallback: NSObject, Shared.PeerConnectionCallback {
    let done = XCTestExpectation(description: "the step is done")
    func onDone() { done.fulfill() }
    func onError(message: String) { XCTFail(message) }
}

/// A TV browser: answers an offer, and answers each message with it in capitals
private final class TestTv: NSObject, RTCPeerConnectionDelegate, RTCDataChannelDelegate {
    private let factory = RTCPeerConnectionFactory()
    private let constraints = RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil)
    private var connection: RTCPeerConnection?
    private(set) var channel: RTCDataChannel?
    private let gathered = XCTestExpectation(description: "the TV found its candidates")

    func answer(_ offer: String, in test: XCTestCase) async throws -> String {
        let connection = try XCTUnwrap(factory.peerConnection(with: RTCConfiguration(), constraints: constraints, delegate: self))
        self.connection = connection
        let set = XCTestExpectation(description: "the TV answered")
        connection.setRemoteDescription(RTCSessionDescription(type: .offer, sdp: offer)) { error in
            XCTAssertNil(error)
            connection.answer(for: self.constraints) { answer, error in
                guard let answer else { return XCTFail("no answer: \(String(describing: error))") }
                connection.setLocalDescription(answer) { error in
                    XCTAssertNil(error)
                    set.fulfill()
                }
            }
        }
        await test.fulfillment(of: [set, gathered], timeout: 30)
        return try XCTUnwrap(connection.localDescription).sdp
    }

    func peerConnection(_ peerConnection: RTCPeerConnection, didOpen dataChannel: RTCDataChannel) {
        XCTAssertEqual(dataChannel.label, WebRtcPeerConnection.channelLabel)
        channel = dataChannel
        dataChannel.delegate = self
    }

    func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceGatheringState) {
        if newState == .complete { gathered.fulfill() }
    }

    func dataChannel(_ dataChannel: RTCDataChannel, didReceiveMessageWith buffer: RTCDataBuffer) {
        XCTAssertFalse(buffer.isBinary)
        dataChannel.sendData(RTCDataBuffer(data: Data(String(decoding: buffer.data, as: UTF8.self).uppercased().utf8), isBinary: false))
    }

    func dataChannelDidChangeState(_ dataChannel: RTCDataChannel) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didChange stateChanged: RTCSignalingState) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didAdd stream: RTCMediaStream) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didRemove stream: RTCMediaStream) {}
    func peerConnectionShouldNegotiate(_ peerConnection: RTCPeerConnection) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceConnectionState) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didGenerate candidate: RTCIceCandidate) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didRemove candidates: [RTCIceCandidate]) {}
}

/// The real WebRTC library, with a TV in the same process
final class WebRtcPeerConnectionTests: XCTestCase {
    func testConnectsAndTalksToATv() async throws {
        let phone = WebRtcPeerConnections().create()
        let listener = TestListener()
        phone.start(listener: listener)

        let offered = TestCallback()
        phone.createOffer(callback: offered)
        await fulfillment(of: [offered.done, listener.gathered], timeout: 30)
        let offer = try XCTUnwrap(phone.localSdp())
        XCTAssertTrue(offer.contains("a=candidate:"), offer)

        let tv = TestTv()
        let answer = try await tv.answer(offer, in: self)
        let accepted = TestCallback()
        phone.acceptAnswer(sdp: answer, callback: accepted)
        await fulfillment(of: [accepted.done, listener.opened], timeout: 30)

        XCTAssertTrue(phone.send(text: "héllo"))
        await fulfillment(of: [listener.received], timeout: 30)
        XCTAssertEqual(listener.message, "HÉLLO")

        // the TV leaves
        tv.channel?.close()
        await fulfillment(of: [listener.closed], timeout: 30)
        phone.close()
        XCTAssertFalse(phone.send(text: "too late"))
        XCTAssertNil(phone.localSdp())
    }

    func testAnAnswerThatIsntOneFails() async {
        final class Refused: NSObject, Shared.PeerConnectionCallback {
            let failed = XCTestExpectation(description: "the answer was refused")
            func onDone() { XCTFail("took a bad answer") }
            func onError(message: String) { failed.fulfill() }
        }
        let phone = WebRtcPeerConnections().create()
        let offered = TestCallback()
        phone.createOffer(callback: offered)
        await fulfillment(of: [offered.done], timeout: 30)
        let refused = Refused()
        phone.acceptAnswer(sdp: "not an SDP", callback: refused)
        await fulfillment(of: [refused.failed], timeout: 30)
        phone.close()
        phone.close()
    }
}
