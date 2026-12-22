import Foundation
import Network
import Observation
import Shared

/// Takes phones' connections for casting: a TCP server advertised with Bonjour as `_tabslite._tcp` (`AppleTvs.SERVICE_TYPE`
/// in Kotlin; `NsdBonjourSearch` finds it on Android), on which each message is a line of text
@Observable
final class BonjourLineServer: Shared.LineServerBridge {
    /// The TV's name as phones list it, or nil while the server isn't advertised
    @MainActor private(set) var advertisedName: String?

    @ObservationIgnored private let queue = DispatchQueue(label: "tabslite.cast")
    // only used on the queue
    @ObservationIgnored private var listener: NWListener?
    @ObservationIgnored private var bridgeListener: (any Shared.LineServerBridgeListener)?
    @ObservationIgnored private var onScreen = false

    private static let serviceType = "_tabslite._tcp"

    /// Phones remember the TV by this, so it stays the same for as long as the app is installed
    private static var installId: String {
        let key = "castInstallId"
        if let id = UserDefaults.standard.string(forKey: key) { return id }
        let id = UUID().uuidString
        UserDefaults.standard.set(id, forKey: key)
        return id
    }

    func start(listener: any Shared.LineServerBridgeListener) {
        queue.async {
            self.bridgeListener = listener
            self.update()
        }
    }

    func stop() {
        queue.async {
            self.bridgeListener = nil
            self.update()
        }
    }

    /// The app came on screen: take connections again
    func resume() {
        queue.async {
            self.onScreen = true
            self.update()
        }
    }

    /// The app left the screen: stop, so phones don't list a TV that can't answer
    func suspend() {
        queue.async {
            self.onScreen = false
            self.update()
        }
    }

    /// Starts or stops the server, as it should be now
    private func update() {
        let wanted = onScreen && bridgeListener != nil
        if !wanted {
            listener?.cancel()
            listener = nil
            showName(nil)
        } else if listener == nil {
            listen()
        }
    }

    private func listen() {
        let tcp = NWProtocolTCP.Options()
        tcp.noDelay = true
        // so a phone that left the Wi-Fi without a word doesn't stay connected
        tcp.enableKeepalive = true
        tcp.keepaliveIdle = 10
        // `-castPort <port>` on the command line fixes the port, for the CI test
        let port = NWEndpoint.Port(rawValue: UInt16(clamping: UserDefaults.standard.integer(forKey: "castPort"))) ?? .any
        guard let listener = try? NWListener(using: NWParameters(tls: nil, tcp: tcp), on: port) else {
            retry(after: nil)
            return
        }
        // without a name it's the TV's own
        listener.service = NWListener.Service(type: Self.serviceType, txtRecord: NWTXTRecord(["id": Self.installId]))
        listener.serviceRegistrationUpdateHandler = { [weak self] change in
            if case .add(let endpoint) = change, case .service(let name, _, _, _) = endpoint { self?.showName(name) }
        }
        listener.stateUpdateHandler = { [weak self, weak listener] state in
            guard case .failed(let error) = state else { return }
            NSLog("The cast server failed: \(error)")
            self?.retry(after: listener)
        }
        listener.newConnectionHandler = { [weak self] connection in
            guard let self, let bridgeListener = self.bridgeListener else { return connection.cancel() }
            bridgeListener.onConnection(line: NetworkLine(connection))
        }
        self.listener = listener
        listener.start(queue: queue)
    }

    /// Listens again in a moment, in place of `failed`, unless another server has replaced it
    private func retry(after failed: NWListener?) {
        guard listener === failed else { return }
        failed?.cancel()
        listener = nil
        showName(nil)
        queue.asyncAfter(deadline: .now() + 2) { self.update() }
    }

    private func showName(_ name: String?) {
        Task { @MainActor in self.advertisedName = name }
    }
}

/// One phone's connection, carrying lines of UTF-8 text
private final class NetworkLine: Shared.LineBridge {
    private let connection: NWConnection
    private let queue = DispatchQueue(label: "tabslite.cast.line")
    /// What arrived after the last line break; only used on the queue
    private var buffer = Data()
    /// Only used on the queue
    private var listener: (any Shared.LineBridgeListener)?

    /// The longest line read, in bytes: more than the longest message a phone sends (64 KB before its letters are escaped)
    private static let maxLineLength = 400_000

    init(_ connection: NWConnection) { self.connection = connection }

    func start(listener: any Shared.LineBridgeListener) {
        queue.async { self.listener = listener }
        connection.stateUpdateHandler = { [weak self] state in
            switch state {
            case .failed, .cancelled: self?.ended()
            default: break
            }
        }
        connection.start(queue: queue)
        receive()
    }

    private func receive() {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { [weak self] data, _, isComplete, error in
            guard let self else { return }
            if let data { self.take(data) }
            if isComplete || error != nil || self.buffer.count > Self.maxLineLength {
                self.connection.cancel()
                self.ended()
            } else {
                self.receive()
            }
        }
    }

    /// Passes on the lines that `data` completes
    private func take(_ data: Data) {
        buffer.append(data)
        while let end = buffer.firstIndex(of: UInt8(ascii: "\n")) {
            let line = String(decoding: buffer[buffer.startIndex..<end], as: UTF8.self)
            // a new Data, so its indices start at 0 and the sent part is freed
            buffer = Data(buffer[buffer.index(after: end)...])
            listener?.onLine(line: line)
        }
    }

    /// Tells the listener once
    private func ended() {
        listener?.onClosed()
        listener = nil
    }

    func send(line: String) -> Bool {
        guard connection.state == .ready || connection.state == .preparing || connection.state == .setup else { return false }
        connection.send(content: Data((line + "\n").utf8), completion: .contentProcessed { _ in })
        return true
    }

    func close() { connection.cancel() }
}
