// The system's web view, for its WebRTC, to show tabs in a TV's web browser (tabslite.com/cast): the shared Kotlin code's
// `ScriptPage`, as WebViewScriptPage.kt is on Android. The full edition only, as casting needs Pro.
import Shared
import UIKit
import WebKit

/// Makes the pages
final class WebViewScriptPages: NSObject, Shared.ScriptPageFactory {
    func create() -> any Shared.ScriptPage { WebViewScriptPage() }
}

/// A page in a web view nobody sees. The Kotlin code calls from any thread; everything happens on the main one, which a
/// web view needs, and whose queue keeps the calls in order.
final class WebViewScriptPage: NSObject, Shared.ScriptPage {
    /// How long the page has to say goodbye to the TV before it ends, in seconds
    private static let closeDelay = 0.5

    /// Nil before `load`, after `close` and once the system ended it; only used on the main thread
    private var web: WKWebView?
    /// Nil before `load` and after `close`; only used on the main thread
    private var listener: (any Shared.ScriptPageListener)?
    /// Only used on the main thread
    private var closed = false

    func load(html: String, listener: any Shared.ScriptPageListener) {
        DispatchQueue.main.async {
            guard !self.closed else { return }
            self.listener = listener
            let configuration = WKWebViewConfiguration()
            configuration.websiteDataStore = .nonPersistent()
            configuration.userContentController.add(self, name: PeerPage.shared.APP_NAME)
            let web = WKWebView(frame: CGRect(x: 0, y: 0, width: 1, height: 1), configuration: configuration)
            web.navigationDelegate = self
            web.isUserInteractionEnabled = false
            web.accessibilityElementsHidden = true
            // iOS suspends the scripts of a web view that's in no window, so it goes behind everything
            Self.window?.insertSubview(web, at: 0)
            self.web = web
            web.loadHTMLString(html, baseURL: nil)
        }
    }

    /// The window on screen
    @MainActor private static var window: UIWindow? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let scene = scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
        return scene?.windows.first { $0.isKeyWindow } ?? scene?.windows.first
    }

    func run(script: String) {
        DispatchQueue.main.async { self.web?.evaluateJavaScript(script) }
    }

    func close() {
        DispatchQueue.main.async {
            guard !self.closed else { return }
            self.closed = true
            // the listener holds the Kotlin object that holds this one, a cycle neither side's memory management sees
            self.listener = nil
            DispatchQueue.main.asyncAfter(deadline: .now() + Self.closeDelay) {
                MainActor.assumeIsolated { self.remove() }
            }
        }
    }

    /// Ends the web view
    @MainActor private func remove() {
        // the web view's configuration holds this object until then
        web?.configuration.userContentController.removeAllScriptMessageHandlers()
        web?.removeFromSuperview()
        web = nil
    }
}

extension WebViewScriptPage: WKScriptMessageHandler {
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        if let text = message.body as? String { listener?.onPosted(text: text) }
    }
}

extension WebViewScriptPage: WKNavigationDelegate {
    /// Only the page itself loads, which has no address of its own
    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping @MainActor (WKNavigationActionPolicy) -> Void) {
        decisionHandler(navigationAction.request.url?.absoluteString == "about:blank" ? .allow : .cancel)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        remove()
        listener?.onGone()
    }
}
