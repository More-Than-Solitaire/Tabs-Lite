import SwiftUI
import UIKit

/// A key that screens with nothing to type in react to
enum HeldKey {
    case escape
    /// ⌘A
    case selectAll
    /// Either Delete key
    case delete

    /// The one a key on a keyboard is, or nil
    init?(code: UIKeyboardHIDUsage, modifiers: UIKeyModifierFlags) {
        let held = modifiers.intersection([.command, .control, .alternate, .shift])
        switch code {
        case .keyboardEscape where held.isEmpty: self = .escape
        case .keyboardA where held == .command: self = .selectAll
        case .keyboardDeleteOrBackspace where held.isEmpty, .keyboardDeleteForward where held.isEmpty: self = .delete
        default: return nil
        }
    }
}

/// Holds a hardware keyboard for a screen with nothing to type in. Without something that does, iOS often doesn't pass keys on at
/// all, not even to a button's `keyboardShortcut`. It isn't a text field, so it doesn't open the keyboard on the screen.
struct KeyHolder: UIViewRepresentable {
    /// It takes the keyboard again when this changes
    var trigger: AnyHashable = 0
    /// Whether it leaves the keyboard with another view that holds it, as the one under every screen does
    var yields = false
    /// Whether it takes the keyboard at all; false while the screen has its own use for it, as the page turner does
    var isActive = true
    /// Does what a key is for, or returns false if that's nothing here
    let onKey: (HeldKey) -> Bool

    func makeUIView(context: Context) -> HolderView { HolderView() }

    func updateUIView(_ view: HolderView, context: Context) {
        view.onKey = onKey
        view.yields = yields
        view.isActive = isActive
        guard view.trigger != trigger else { return }
        view.trigger = trigger
        view.takeKeyboard()
    }

    static func dismantleUIView(_ view: HolderView, coordinator: ()) { view.giveBack() }

    final class HolderView: UIView, HoldsKeyboard {
        var onKey: (HeldKey) -> Bool = { _ in false }
        var yields = false
        var isActive = true
        var trigger: AnyHashable?
        /// What had the keyboard before, which gets it back
        private weak var previous: UIView?
        /// Whether it ever had the keyboard
        private var hasHeld = false

        override init(frame: CGRect) {
            super.init(frame: frame)
            for name in [UIResponder.keyboardDidHideNotification, .keyHolderLeft] {
                NotificationCenter.default.addObserver(self, selector: #selector(keyboardIsFree), name: name, object: nil)
            }
        }

        @available(*, unavailable) required init?(coder: NSCoder) { fatalError("not used from a storyboard") }

        override var canBecomeFirstResponder: Bool { true }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if window != nil { takeKeyboard() }
        }

        @objc private func keyboardIsFree() { takeKeyboard() }

        /// Takes the keyboard unless it's being typed on. Tries again later, as the screen before only lets go of it once it's gone.
        func takeKeyboard() {
            for delay in [0, 0.7, 2] {
                DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in self?.takeIfFree() }
            }
        }

        /// `takeKeyboard`, once
        private func takeIfFree() {
            guard isActive, let window, window.isKeyWindow, !isFirstResponder, isInFront(in: window) else { return }
            let holder = UIResponder.current
            if holder is any UITextInput || (yields && holder is any HoldsKeyboard) { return }
            previous = holder as? UIView
            let took = becomeFirstResponder()
            hasHeld = took || hasHeld
            KeyLog.shared.add("\(yields ? "root" : "screen") took it from \(holder.map { String(describing: type(of: $0)) } ?? "nothing"): \(took)")
        }

        /// Whether no dialog or sheet is over this, which has its own use for the keyboard
        private func isInFront(in window: UIWindow) -> Bool {
            var front = window.rootViewController
            while let presented = front?.presentedViewController { front = presented }
            guard let view = front?.viewIfLoaded else { return true }
            return isDescendant(of: view)
        }

        /// A list that starts or stops editing takes the keyboard from everything in the window, so take it back
        override func resignFirstResponder() -> Bool {
            let resigned = super.resignFirstResponder()
            KeyLog.shared.add("\(yields ? "root" : "screen") let go: \(resigned)")
            if resigned && window != nil { takeKeyboard() }
            return resigned
        }

        func giveBack() {
            guard hasHeld else { return }
            isActive = false
            if isFirstResponder { resignFirstResponder() }
            // nothing else took it in the meantime
            if !(UIResponder.current is UIView) || UIResponder.current is UIWindow { previous?.becomeFirstResponder() }
            NotificationCenter.default.post(name: .keyHolderLeft, object: nil)
        }

        /// ⌘A when it comes from the system's Edit menu
        override func selectAll(_ sender: Any?) {
            KeyLog.shared.add("select all")
            _ = onKey(.selectAll)
        }

        override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
            for key in presses.compactMap(\.key) {
                KeyLog.shared.add("\(yields ? "root" : "screen") key \(key.keyCode.rawValue) with \(key.modifierFlags.rawValue)")
                if let held = HeldKey(code: key.keyCode, modifiers: key.modifierFlags), onKey(held) { return }
            }
            super.pressesBegan(presses, with: event)
        }
    }
}

/// What `KeyHolder`s did, for UI tests to say when a key does nothing; kept only with the `-logKeys` launch argument
@Observable final class KeyLog {
    static let shared = KeyLog()
    /// What happened, oldest first
    private(set) var lines: [String] = []

    /// Adds `line`, if this run keeps the log
    func add(_ line: String) {
        guard LaunchArguments.current.logsKeys else { return }
        // not during the view update this can be called in
        DispatchQueue.main.async { self.lines.append(line) }
    }
}

/// A view that takes a hardware keyboard's keys without being a text field
protocol HoldsKeyboard: UIView {}

extension Notification.Name {
    /// A `HoldsKeyboard` view that had the keyboard is gone
    static let keyHolderLeft = Notification.Name("keyHolderLeft")
}

extension UIResponder {
    /// The first responder, as `noteFirstResponder` found it
    private static weak var firstResponder: UIResponder?

    /// What has the keyboard; the window or the app if nothing does
    static var current: UIResponder? {
        firstResponder = nil
        UIApplication.shared.sendAction(#selector(noteFirstResponder), to: nil, from: nil, for: nil)
        return firstResponder
    }

    /// Whether a text field or view has the focus, and so the keyboard
    static var isTyping: Bool { current is any UITextInput }

    @objc private func noteFirstResponder() { UIResponder.firstResponder = self }
}
