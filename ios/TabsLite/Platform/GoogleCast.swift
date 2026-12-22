// Google Cast, to show a tab on a TV that runs Tabs Lite with this phone as its remote: the shared Kotlin code's
// `CastBridge` over the Cast iOS SDK (as GoogleCastTransport is on Android). The full
// edition only, as casting needs Pro. The picker of TVs is Cast/CastPicker.swift. The protocol and the TV's side are in the shared Kotlin code
// (`data/cast/`) and the Android app.
import GoogleCast
import Shared

enum GoogleCastSetup {
    /// The Cast application registered for Tabs Lite, as on Android (CastOptionsProviders.kt)
    static let applicationID = "57B97574"

    /// The user default that says the picker has searched for TVs before
    private static let searchedKey = "castSearched"

    /// Start the SDK, once, on the main thread. It only looks for TVs once the user has opened the picker,
    /// so iOS doesn't ask for access to the local network before then.
    static func start() {
        guard !GCKCastContext.isSharedInstanceInitialized() else { return }
        let options = GCKCastOptions(discoveryCriteria: GCKDiscoveryCriteria(applicationID: applicationID))
        let launchOptions = GCKLaunchOptions()
        // Cast Connect: launch the Android TV app rather than the web receiver
        launchOptions.androidReceiverCompatible = true
        options.launchOptions = launchOptions
        // that waits for the SDK's own button, which the app doesn't use
        options.startDiscoveryAfterFirstTapOnCastButton = false
        options.disableDiscoveryAutostart = !UserDefaults.standard.bool(forKey: searchedKey)
        GCKCastContext.setSharedInstanceWith(options)
        GCKCastContext.sharedInstance().discoveryManager.passiveScan = true
    }

    /// The picker is searching for TVs, so later launches may from the start
    static func noteSearched() { UserDefaults.standard.set(true, forKey: searchedKey) }
}

/// The channel the TV's messages arrive on
private final class TabsLiteCastChannel: GCKCastChannel {
    var onText: ((String) -> Void)?

    override func didReceiveTextMessage(_ message: String) { onText?(message) }
}

/// Lists the TVs for the picker, follows the session picking one starts, and carries the messages. The SDK is only used on the main thread,
/// while the Kotlin code may call from any.
final class GoogleCastBridge: NSObject, Shared.CastBridge, GCKSessionManagerListener, GCKDiscoveryManagerListener {
    private var listener: (any Shared.CastBridgeListener)?
    private var channel: TabsLiteCastChannel?
    /// The TV to connect to once the current session has ended, or nil
    private var next: GCKDevice?

    func start(listener: any Shared.CastBridgeListener) {
        onMain { [self] in
            self.listener = listener
            let manager = GCKCastContext.sharedInstance().sessionManager
            manager.add(self)
            GCKCastContext.sharedInstance().discoveryManager.add(self)
            // a session that outlived the process
            if let session = manager.currentCastSession { attach(session) }
        }
    }

    func discover(on: Bool) {
        onMain { [self] in
            let discovery = GCKCastContext.sharedInstance().discoveryManager
            // passive scans find TVs more slowly and cost less battery
            discovery.passiveScan = !on
            guard on else { return }
            GoogleCastSetup.noteSearched()
            discovery.startDiscovery()
            reportDevices()
        }
    }

    /// Tells the Kotlin code every TV the SDK knows
    private func reportDevices() {
        let discovery = GCKCastContext.sharedInstance().discoveryManager
        let devices = (0..<discovery.deviceCount).map { discovery.device(at: $0) }
        listener?.onDevices(devices: devices.map { Shared.CastDevice(id: $0.uniqueID, name: $0.friendlyName ?? "TV", kind: .googleCast, saved: false, needsOpening: false) })
    }

    func connect(deviceId: String) {
        onMain { [self] in
            let context = GCKCastContext.sharedInstance()
            guard let device = context.discoveryManager.device(withUniqueID: deviceId) else {
                listener?.onFailed(message: "TV not found")
                return
            }
            // the SDK refuses to start a session while there's another
            if context.sessionManager.currentSession != nil, context.sessionManager.endSessionAndStopCasting(true) {
                next = device
            } else {
                startSession(with: device)
            }
        }
    }

    private func startSession(with device: GCKDevice) {
        if !GCKCastContext.sharedInstance().sessionManager.startSession(with: device) {
            listener?.onFailed(message: "The session couldn't be started")
        }
    }

    func send(message: String) {
        onMain { [self] in
            var error: GCKError?
            channel?.sendTextMessage(message, error: &error)
            // what's sent holds no personal data, but isn't logged; a lost message shows as the TV not following
            if let error { NSLog("Cast message not sent: code %ld", error.code) }
        }
    }

    func disconnect(stopTvApp: Bool) {
        onMain { [self] in
            next = nil
            GCKCastContext.sharedInstance().sessionManager.endSessionAndStopCasting(stopTvApp)
        }
    }

    private func attach(_ session: GCKSession) {
        guard let session = session as? GCKCastSession else { return }
        if let channel { session.remove(channel) }
        let channel = TabsLiteCastChannel(namespace: CastProtocol.shared.NAMESPACE)
        channel.onText = { [weak self] text in self?.listener?.onMessage(text: text) }
        session.add(channel)
        self.channel = channel
        listener?.onConnected(tvName: Self.name(of: session))
    }

    private static func name(of session: GCKSession) -> String { session.device.friendlyName ?? "TV" }

    private func onMain(_ work: @escaping () -> Void) {
        if Thread.isMainThread { work() } else { DispatchQueue.main.async(execute: work) }
    }

    // MARK: - GCKSessionManagerListener

    // All of these are optional, so one with the wrong name would compile and never be called:
    // GoogleCastTests checks that each is the Objective-C method the SDK calls.

    func sessionManager(_ sessionManager: GCKSessionManager, willStart session: GCKSession) { listener?.onConnecting(tvName: Self.name(of: session)) }

    func sessionManager(_ sessionManager: GCKSessionManager, didStart session: GCKSession) { attach(session) }

    func sessionManager(_ sessionManager: GCKSessionManager, didFailToStart session: GCKSession, withError error: any Error) {
        // closing the dialog or picking another TV isn't a failure to tell the user about
        if (error as NSError).code == GCKErrorCode.cancelled.rawValue { listener?.onDisconnected() } else { listener?.onFailed(message: "Cast error \((error as NSError).code)") }
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didEnd session: GCKSession, withError error: (any Error)?) {
        channel = nil
        if let device = next {
            next = nil
            startSession(with: device)
        } else {
            listener?.onDisconnected()
        }
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didSuspend session: GCKSession, with reason: GCKConnectionSuspendReason) {
        // the link may come back; messages can't be sent meanwhile. Also how the app is put in the background.
        listener?.onReconnecting(tvName: Self.name(of: session))
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didResumeSession session: GCKSession) { attach(session) }

    // MARK: - GCKDiscoveryManagerListener (optional too)

    func didUpdateDeviceList() { reportDevices() }

    func didHaveDiscoveredDeviceWhenStartingDiscovery() { reportDevices() }
}
