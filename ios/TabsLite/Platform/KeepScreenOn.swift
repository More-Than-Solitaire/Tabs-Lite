import SwiftUI
import UIKit

/// Keeps the screen on while any screen that asks for it is showing (`KeepScreenOn` on Android). The idle timer
/// is one setting for the whole app, so it counts the screens: one tab closing doesn't let the screen sleep while
/// another tab (in the same window, as one tab's `onDisappear` comes after the next one's `onAppear`, or in
/// another iPad window) still wants it on.
@MainActor
enum KeepScreenOn {
    private(set) static var requests = 0

    static func acquire() {
        requests += 1
        update()
    }

    static func release() {
        requests = max(requests - 1, 0)
        update()
    }

    private static func update() {
        UIApplication.shared.isIdleTimerDisabled = requests > 0
    }
}

extension View {
    /// Keeps the screen on while this view is showing
    func keepsScreenOn() -> some View { modifier(KeepScreenOnModifier()) }
}

@MainActor
private struct KeepScreenOnModifier: ViewModifier {
    /// Whether this view has asked for the screen to stay on, so each `acquire` gets one `release` even if
    /// appearing or disappearing is reported twice in a row
    @State private var acquired = false

    func body(content: Content) -> some View {
        content
            .onAppear {
                if !acquired {
                    acquired = true
                    KeepScreenOn.acquire()
                }
            }
            .onDisappear {
                if acquired {
                    acquired = false
                    KeepScreenOn.release()
                }
            }
    }
}
