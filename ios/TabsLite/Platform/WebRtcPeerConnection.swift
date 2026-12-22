// WebRTC, to show tabs in a TV's web browser (tabslite.com/tv/cast): the shared Kotlin code's `PeerConnectionBridge`
// over the WebRTC library, as WebRtcPeerChannel.kt is on Android. The full edition only, as casting needs Pro.
import Foundation
import Shared
import StreamWebRTC

/// Makes the connections, over one WebRTC factory for the process
final class WebRtcPeerConnections: NSObject, Shared.PeerConnectionBridgeFactory {
    /// Starts WebRTC's threads, so it waits for the first cast to a TV browser
    private static let factory: RTCPeerConnectionFactory = {
        RTCInitializeSSL()
        return RTCPeerConnectionFactory()
    }()

    func create() -> any Shared.PeerConnectionBridge { WebRtcPeerConnection(factory: Self.factory) }
}

/// One connection with one data channel, which this side opens. WebRTC reports on its own threads, and the Kotlin
/// code calls from any.
final class WebRtcPeerConnection: NSObject, Shared.PeerConnectionBridge {
    /// Google's public STUN server, for a TV on another network than the phone
    private static let stunServer = "stun:stun.l.google.com:19302"

    /// The data channel's label, which the TV takes no other than
    static let channelLabel = "tabslite"

    /// How long after closing the data channel the connection is closed, in seconds
    private static let closeDelay = 0.5

    /// Guards the variables below
    private let lock = NSLock()
    /// Nil before `start` and after `close`
    private var listener: (any Shared.PeerConnectionListener)?
    /// Nil after `close`, or if WebRTC refused to make one
    private var connection: RTCPeerConnection?
    /// Nil before `createOffer` and after `close`
    private var channel: RTCDataChannel?

    private static var noConstraints: RTCMediaConstraints { RTCMediaConstraints(mandatoryConstraints: nil, optionalConstraints: nil) }

    init(factory: RTCPeerConnectionFactory) {
        super.init()
        let configuration = RTCConfiguration()
        configuration.iceServers = [RTCIceServer(urlStrings: [Self.stunServer])]
        configuration.sdpSemantics = .unifiedPlan
        connection = factory.peerConnection(with: configuration, constraints: Self.noConstraints, delegate: self)
    }

    /// The listener, or nil if nobody should be told any more
    private var currentListener: (any Shared.PeerConnectionListener)? { lock.withLock { listener } }

    func start(listener: any Shared.PeerConnectionListener) { lock.withLock { self.listener = listener } }

    func createOffer(callback: any Shared.PeerConnectionCallback) {
        let options = RTCDataChannelConfiguration()
        options.isOrdered = true
        guard let connection = lock.withLock({ connection }),
              let channel = connection.dataChannel(forLabel: Self.channelLabel, configuration: options)
        else { return callback.onError(message: "couldn't make a connection") }
        channel.delegate = self
        lock.withLock { self.channel = channel }
        connection.offer(for: Self.noConstraints) { offer, error in
            guard let offer else { return callback.onError(message: error?.localizedDescription ?? "no offer") }
            connection.setLocalDescription(offer) { Self.finish($0, callback) }
        }
    }

    func localSdp() -> String? { lock.withLock { connection }?.localDescription?.sdp }

    func acceptAnswer(sdp: String, callback: any Shared.PeerConnectionCallback) {
        guard let connection = lock.withLock({ connection }) else { return callback.onError(message: "closed") }
        connection.setRemoteDescription(RTCSessionDescription(type: .answer, sdp: sdp)) { Self.finish($0, callback) }
    }

    private static func finish(_ error: (any Error)?, _ callback: any Shared.PeerConnectionCallback) {
        if let error { callback.onError(message: error.localizedDescription) } else { callback.onDone() }
    }

    func send(text: String) -> Bool {
        lock.withLock { channel }?.sendData(RTCDataBuffer(data: Data(text.utf8), isBinary: false)) ?? false
    }

    func close() {
        let (connection, channel) = lock.withLock {
            defer {
                self.connection = nil
                self.channel = nil
                // the listener holds the Kotlin object that holds this one, a cycle neither side's memory management sees
                listener = nil
            }
            return (self.connection, self.channel)
        }
        channel?.close()
        // closing the connection at once can drop the channel's close, and the TV would wait for a timeout
        DispatchQueue.global().asyncAfter(deadline: .now() + Self.closeDelay) { connection?.close() }
    }
}

extension WebRtcPeerConnection: RTCPeerConnectionDelegate {
    func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceGatheringState) {
        if newState == .complete { currentListener?.onGathered() }
    }

    func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCPeerConnectionState) {
        switch newState {
        case .connected: currentListener?.onLinkUp()
        case .disconnected: currentListener?.onInterrupted()
        case .failed, .closed: currentListener?.onClosed()
        default: break
        }
    }

    func peerConnection(_ peerConnection: RTCPeerConnection, didChange stateChanged: RTCSignalingState) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didAdd stream: RTCMediaStream) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didRemove stream: RTCMediaStream) {}
    func peerConnectionShouldNegotiate(_ peerConnection: RTCPeerConnection) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceConnectionState) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didGenerate candidate: RTCIceCandidate) {}
    func peerConnection(_ peerConnection: RTCPeerConnection, didRemove candidates: [RTCIceCandidate]) {}
    // the TV opens no channel of its own
    func peerConnection(_ peerConnection: RTCPeerConnection, didOpen dataChannel: RTCDataChannel) {}
}

extension WebRtcPeerConnection: RTCDataChannelDelegate {
    func dataChannelDidChangeState(_ dataChannel: RTCDataChannel) {
        switch dataChannel.readyState {
        case .open: currentListener?.onChannelOpen()
        case .closed: currentListener?.onClosed()
        default: break
        }
    }

    func dataChannel(_ dataChannel: RTCDataChannel, didReceiveMessageWith buffer: RTCDataBuffer) {
        guard !buffer.isBinary, let text = String(data: buffer.data, encoding: .utf8) else { return }
        currentListener?.onMessage(text: text)
    }
}
