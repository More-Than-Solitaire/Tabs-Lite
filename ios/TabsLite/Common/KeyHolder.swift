import SwiftUI
import UIKit

/// A key that screens with nothing to type in react to
enum HeldKey {
    case escape
    /// ⌘A
    case selectAll
    /// Either Delete key
    case delete
    /// ↓, → or Space, which page turners send too
    case forward
    /// ↑ or ←, which page turners send too
    case back
    /// Page Down, which page turners send too
    case pageDown
    /// Page Up, which page turners send too
    case pageUp
    /// Tab, which only keyboards have
    case tab

    /// The one a key on a keyboard is, or nil. The simulator never passes a UI test's Esc on to the app, so tests type a backquote
    /// for it.
    init?(code: UIKeyboardHIDUsage, modifiers: UIKeyModifierFlags) {
        let held = modifiers.intersection([.command, .control, .alternate, .shift])
        // ⌘, ⌥ or ⌃ with an arrow is a keyboard shortcut (`AppCommands`), not a page turner press
        let isPlain = held.isSubset(of: .shift)
        switch code {
        case .keyboardEscape where held.isEmpty: self = .escape
        case .keyboardGraveAccentAndTilde where held.isEmpty && LaunchArguments.current.backquoteIsEscape: self = .escape
        case .keyboardA where held == .command: self = .selectAll
        case .keyboardDeleteOrBackspace where held.isEmpty, .keyboardDeleteForward where held.isEmpty: self = .delete
        case .keyboardDownArrow where isPlain, .keyboardRightArrow where isPlain, .keyboardSpacebar where isPlain: self = .forward
        case .keyboardUpArrow where isPlain, .keyboardLeftArrow where isPlain: self = .back
        case .keyboardPageDown where isPlain: self = .pageDown
        case .keyboardPageUp where isPlain: self = .pageUp
        case .keyboardTab where isPlain: self = .tab
        default: return nil
        }
    }
}

/// Presses a key that's held down again and again, as the system only does for text fields
@MainActor final class KeyRepeater {
    /// How long a key is held before it repeats, and how often it then does, in seconds
    private static let delay = 0.4, interval = 0.07

    private var timer: Timer?

    /// Does `action` again and again until `stop`, once the key was held for a moment
    func start(_ action: @escaping @MainActor () -> Void) {
        stop()
        timer = Timer.scheduledTimer(withTimeInterval: Self.delay, repeats: false) { [weak self] _ in
            MainActor.assumeIsolated {
                self?.timer = Timer.scheduledTimer(withTimeInterval: Self.interval, repeats: true) { _ in
                    MainActor.assumeIsolated { action() }
                }
            }
        }
    }

    /// For when the key is let go, or the keyboard is lost
    func stop() {
        timer?.invalidate()
        timer = nil
    }
}

/// Holds a hardware keyboard for a screen with nothing to type in. Without something that does, iOS often doesn't pass keys on at
/// all, not even to a button's `keyboardShortcut`. It never opens the keyboard on the screen.
struct KeyHolder: UIViewRepresentable {
    /// When to try to take the keyboard, in seconds after a screen appears: the one before may hold it until it's gone
    static let retryDelays = [0, 0.7, 2]

    /// It takes the keyboard again when this changes
    var trigger: AnyHashable = 0
    /// Whether it leaves the keyboard with another view that holds it, as the one under every screen does
    var yields = false
    /// Whether it takes the keyboard at all; false while the screen has a holder of its own that yields too, as a tab does
    var isActive = true
    /// Does what a key that `onKey` took is for again while it's held down; nil if none repeat
    var onRepeat: ((HeldKey) -> Void)?
    /// Does what a key is for, or returns false if that's nothing here
    let onKey: (HeldKey) -> Bool

    func makeUIView(context: Context) -> HolderView { HolderView() }

    func updateUIView(_ view: HolderView, context: Context) {
        view.onKey = onKey
        view.onRepeat = onRepeat
        view.yields = yields
        view.isActive = isActive
        guard view.trigger != trigger else { return }
        view.trigger = trigger
        view.takeKeyboard()
    }

    static func dismantleUIView(_ view: HolderView, coordinator: ()) { view.giveBack() }

    final class HolderView: UIView, HoldsKeyboard {
        var onKey: (HeldKey) -> Bool = { _ in false }
        var onRepeat: ((HeldKey) -> Void)?
        var yields = false
        var isActive = true {
            didSet {
                // another one yields to this, so it only gets the keyboard once this lets go of it
                guard !isActive, oldValue, isFirstResponder else { return }
                resignFirstResponder()
                NotificationCenter.default.post(name: .keyHolderLeft, object: nil)
            }
        }
        var trigger: AnyHashable?
        /// What had the keyboard before, which gets it back
        private weak var previous: UIView?
        /// Whether it ever had the keyboard
        private var hasHeld = false
        /// Whether it's waiting for what's over its screen to close
        private var isWaiting = false
        private let repeater = KeyRepeater()

        override init(frame: CGRect) {
            super.init(frame: frame)
            for name in [UIResponder.keyboardDidHideNotification, .keyHolderLeft] {
                NotificationCenter.default.addObserver(self, selector: #selector(keyboardIsFree), name: name, object: nil)
            }
        }

        @available(*, unavailable) required init?(coder: NSCoder) { fatalError("not used from a storyboard") }

        override var canBecomeFirstResponder: Bool { isActive }

        private let noKeyboard = UIView()
        /// Empty, as iOS otherwise opens the keyboard for this when a menu opens after a search, though nothing can be typed here
        override var inputView: UIView? { noKeyboard }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if window != nil {
                takeKeyboard()
            } else if hasHeld {
                // a screen that another covers isn't dismantled, and the other's may have yielded to this
                NotificationCenter.default.post(name: .keyHolderLeft, object: nil)
            }
        }

        @objc private func keyboardIsFree() { takeKeyboard() }

        /// Takes the keyboard unless it's being typed on. Tries again later, as the screen before only lets go of it once it's gone.
        func takeKeyboard() {
            for delay in KeyHolder.retryDelays {
                DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in self?.takeIfFree() }
            }
        }

        /// `takeKeyboard`, once
        private func takeIfFree() {
            guard isActive, let window, window.isKeyWindow, !isFirstResponder else { return }
            guard isInFront(in: window) else {
                takeKeyboardOnceInFront()
                return
            }
            let holder = UIResponder.current
            if holder is any UITextInput || (yields && holder is any HoldsKeyboard) { return }
            previous = holder as? UIView
            hasHeld = becomeFirstResponder() || hasHeld
        }

        /// Looks every second, as nothing tells when a sheet without a keyboard closes
        private func takeKeyboardOnceInFront() {
            if isWaiting { return }
            isWaiting = true
            DispatchQueue.main.asyncAfter(deadline: .now() + 1) { [weak self] in
                self?.isWaiting = false
                self?.takeIfFree()
            }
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
            repeater.stop()
            let resigned = super.resignFirstResponder()
            if resigned && window != nil { takeKeyboard() }
            return resigned
        }

        func giveBack() {
            guard hasHeld else { return }
            // which lets go of the keyboard too
            isActive = false
            // nothing else took it in the meantime
            if !(UIResponder.current is UIView) || UIResponder.current is UIWindow { previous?.becomeFirstResponder() }
            NotificationCenter.default.post(name: .keyHolderLeft, object: nil)
        }

        /// ⌘A when it comes from the system's Edit menu
        override func selectAll(_ sender: Any?) { _ = onKey(.selectAll) }

        override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
            for key in presses.compactMap(\.key) {
                guard let held = HeldKey(code: key.keyCode, modifiers: key.modifierFlags), onKey(held) else { continue }
                if onRepeat != nil { repeater.start { [weak self] in self?.onRepeat?(held) } }
                return
            }
            super.pressesBegan(presses, with: event)
        }

        override func pressesEnded(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
            repeater.stop()
            super.pressesEnded(presses, with: event)
        }

        override func pressesCancelled(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
            repeater.stop()
            super.pressesCancelled(presses, with: event)
        }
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
