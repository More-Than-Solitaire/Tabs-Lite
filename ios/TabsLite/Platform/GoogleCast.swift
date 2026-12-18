// Google Cast, to show a tab on a TV that runs Tabs Lite with this phone as its remote: the shared Kotlin code's
// `CastBridge` over the Cast iOS SDK (as GoogleCastTransport is on Android), and the Cast button. The full
// edition only: the SDK isn't free software. The protocol and the TV's side are in the shared Kotlin code
// (`data/cast/`) and the Android app.
import GoogleCast
import Shared
import SwiftUI

enum GoogleCastSetup {
    /// The Cast application registered for Tabs Lite, as on Android (CastOptionsProviders.kt)
    static let applicationID = "57B97574"

    /// Start the SDK, once, on the main thread. It only looks for TVs after the user first taps the Cast button,
    /// so iOS doesn't ask for access to the local network before then.
    static func start() {
        guard !GCKCastContext.isSharedInstanceInitialized() else { return }
        let options = GCKCastOptions(discoveryCriteria: GCKDiscoveryCriteria(applicationID: applicationID))
        let launchOptions = GCKLaunchOptions()
        // Cast Connect: launch the Android TV app rather than the web receiver
        launchOptions.androidReceiverCompatible = true
        options.launchOptions = launchOptions
        options.startDiscoveryAfterFirstTapOnCastButton = true
        GCKCastContext.setSharedInstanceWith(options)
    }
}

/// The channel the TV's messages arrive on
private final class TabsLiteCastChannel: GCKCastChannel {
    var onText: ((String) -> Void)?

    override func didReceiveTextMessage(_ message: String) { onText?(message) }
}

/// Follows the session the Cast button starts, and carries the messages. The SDK is only used on the main thread,
/// while the Kotlin code may call from any.
final class GoogleCastBridge: NSObject, Shared.CastBridge, GCKSessionManagerListener {
    private var listener: (any Shared.CastBridgeListener)?
    private var channel: TabsLiteCastChannel?

    func start(listener: any Shared.CastBridgeListener) {
        onMain { [self] in
            self.listener = listener
            let manager = GCKCastContext.sharedInstance().sessionManager
            manager.add(self)
            // a session that outlived the process
            if let session = manager.currentCastSession { attach(session) }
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
        onMain { GCKCastContext.sharedInstance().sessionManager.endSessionAndStopCasting(stopTvApp) }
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
        listener?.onDisconnected()
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didSuspend session: GCKSession, with reason: GCKConnectionSuspendReason) {
        // the link may come back; messages can't be sent meanwhile. Also how the app is put in the background.
        listener?.onReconnecting(tvName: Self.name(of: session))
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didResumeSession session: GCKSession) { attach(session) }
}

/// The SDK's button, whose dialog lists the TVs on the Wi-Fi and, while connected, disconnects
struct CastButton: View {
    var body: some View {
        // the fakes (previews, UI tests, screenshots) don't start the SDK
        if GCKCastContext.isSharedInstanceInitialized() {
            SdkCastButton().frame(width: 28, height: 28)
        } else {
            Image(systemName: "tv.badge.wifi").accessibilityLabel("Cast")
        }
    }

    private struct SdkCastButton: UIViewRepresentable {
        func makeUIView(context: Context) -> GCKUICastButton {
            let button = GCKUICastButton(frame: CGRect(x: 0, y: 0, width: 28, height: 28))
            button.tintColor = UIColor(named: "AccentColor") ?? .tintColor
            return button
        }

        func updateUIView(_ button: GCKUICastButton, context: Context) {}
    }
}
