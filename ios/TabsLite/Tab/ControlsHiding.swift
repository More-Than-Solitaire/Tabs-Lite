import UIKit

/// When the autoscroll controls and the bars hide again after they're shown over a tab that autoscrolls
enum ControlsHiding {
    /// How long they're left unused before they hide
    static let delay: Duration = .seconds(4)
    /// How often to look whether they're in use
    static let step: Duration = .milliseconds(250)

    /// Returns once they haven't been in use for `delay` in a row, or throws if the task is cancelled. It asks `isInUse` again and
    /// again rather than wait to be told that a menu closed, since a closing that was missed would leave the bars shown.
    @MainActor static func waitUntilUnused(
        isInUse: () -> Bool,
        sleep: (Duration) async throws -> Void = { try await Task.sleep(for: $0) }
    ) async throws {
        var unused = Duration.zero
        while unused < delay {
            try await sleep(step)
            unused = isInUse() ? .zero : unused + step
        }
    }
}

extension UIWindow {
    /// Whether a menu, popover, sheet or alert is open in it, or a finger is on a control. SwiftUI doesn't say when a `Menu` is open,
    /// but UIKit presents it like the others.
    var isInUse: Bool { rootViewController?.hasOpenPresentation == true || hasTouchedControl }
}

private extension UIViewController {
    /// Whether it or one inside it presents something. Not counting a list's search field, which UIKit also presents, as the user can leave
    /// that open beside the tab.
    var hasOpenPresentation: Bool {
        if let presented = presentedViewController, !(presented is UISearchController) || presented.hasOpenPresentation { return true }
        return children.contains { $0.hasOpenPresentation }
    }
}

private extension UIView {
    /// Whether a finger is on a control in it, such as a slider. iOS 26's segmented control doesn't say so.
    var hasTouchedControl: Bool { (self as? UIControl)?.isTracking == true || subviews.contains { $0.hasTouchedControl } }
}
