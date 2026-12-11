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
