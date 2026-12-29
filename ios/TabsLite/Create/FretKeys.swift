import SharedStubs
import SwiftUI
import UIKit

/// Whether the fret pad shows while a staff has the cursor, which writing with a keyboard changes (`FretPadDisplay.kt`)
enum FretPadDisplay {
    /// It shows until a keyboard is used
    case shown
    /// A keyboard was used, so a message that it's hidden is in its place
    case replaced
    /// The message was closed too
    case hidden
    /// The user asked for it back, so it stays whatever is typed
    case kept

    /// Whether the pad itself shows
    var showsPad: Bool { self == .shown || self == .kept }

    /// What it is once a key is typed on a keyboard
    var afterTyping: FretPadDisplay { self == .shown ? .replaced : self }
}

/// In the fret pad's place once a keyboard is used: says that it's hidden, with buttons to show it or close this
struct FretPadHiddenBar: View {
    let history: EditorUndoRedo
    let onShow: () -> Void
    let onClose: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            UndoRedoButtons(history: history)
            Text(L.s("message_fret_pad_hidden"))
                .font(.footnote)
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button(L.s("action_show_fret_pad"), action: onShow)
            Button(action: onClose) {
                Image(systemName: "xmark").frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .accessibilityLabel(L.s("generic_action_close"))
        }
        .buttonStyle(.borderless)
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(.bar)
    }
}

extension FretPadKey {
    /// The fret pad's key that a key on a keyboard stands for, or nil; the same as Android's `fretPadKey`
    init?(code: UIKeyboardHIDUsage, characters: String, modifiers: UIKeyModifierFlags) {
        if !modifiers.isDisjoint(with: [.command, .control]) { return nil }
        switch code {
        case .keyboardLeftArrow: self = .left
        case .keyboardRightArrow: self = .right
        case .keyboardUpArrow: self = .up
        case .keyboardDownArrow: self = .down
        case .keyboardDeleteOrBackspace, .keyboardDeleteForward: self = .clear
        case .keyboardInsert: self = .insertColumn
        default:
            // by what it types rather than which key it is, as symbols are on different keys around the world
            guard characters.count == 1, let character = characters.lowercased().first else { return nil }
            if character.isASCII, let digit = character.wholeNumberValue {
                self = .digit(digit)
            } else if character == "|" {
                self = .bar
            } else if character == "-" {
                self = .clear
            } else if TabStaff.symbols.contains(character) {
                self = .symbol(character)
            } else {
                return nil
            }
        }
    }
}

/// Takes the keys of a hardware keyboard while a staff has the cursor. It isn't a text field, so it doesn't open the keyboard on
/// the screen.
struct FretKeyCatcher: UIViewRepresentable {
    /// Where the cursor is: it takes the keyboard back when this changes, as when a staff is tapped after typing elsewhere
    let cursor: AnyHashable
    let onKey: (FretPadKey) -> Void
    let onEscape: () -> Void

    init(cursor: some Hashable, onKey: @escaping (FretPadKey) -> Void, onEscape: @escaping () -> Void) {
        self.cursor = AnyHashable(cursor)
        self.onKey = onKey
        self.onEscape = onEscape
    }

    func makeUIView(context: Context) -> CatcherView { CatcherView() }

    func updateUIView(_ view: CatcherView, context: Context) {
        view.onKey = onKey
        view.onEscape = onEscape
        guard view.cursor != cursor else { return }
        view.cursor = cursor
        view.takeKeyboard()
    }

    static func dismantleUIView(_ view: CatcherView, coordinator: ()) {
        view.stopRepeating()
        NotificationCenter.default.post(name: .keyHolderLeft, object: nil)
    }

    final class CatcherView: UIView, HoldsKeyboard {
        var onKey: (FretPadKey) -> Void = { _ in }
        var onEscape: () -> Void = {}
        var cursor: AnyHashable?
        /// Presses the key held down again and again, as the system only does for text fields
        private var repeating: Timer?

        /// How long a key is held before it repeats, and how often it then does, in seconds
        private static let repeatDelay = 0.4, repeatInterval = 0.07

        override var canBecomeFirstResponder: Bool { true }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if window != nil { takeKeyboard() }
        }

        /// Becomes what the keyboard types in, after the update that asked for it, when a text view may give it up
        func takeKeyboard() {
            DispatchQueue.main.async { [weak self] in
                guard let self, self.window != nil, !self.isFirstResponder else { return }
                self.becomeFirstResponder()
            }
        }

        override func resignFirstResponder() -> Bool {
            stopRepeating()
            return super.resignFirstResponder()
        }

        override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
            if presses.contains(where: { $0.key?.keyCode == .keyboardEscape }) {
                onEscape()
                return
            }
            guard let key = presses.compactMap(\.key).lazy.compactMap({ FretPadKey(code: $0.keyCode, characters: $0.characters, modifiers: $0.modifierFlags) }).first else {
                super.pressesBegan(presses, with: event)
                return
            }
            onKey(key)
            stopRepeating()
            repeating = Timer.scheduledTimer(withTimeInterval: Self.repeatDelay, repeats: false) { [weak self] _ in
                MainActor.assumeIsolated { self?.startRepeating(key) }
            }
        }

        private func startRepeating(_ key: FretPadKey) {
            repeating = Timer.scheduledTimer(withTimeInterval: Self.repeatInterval, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated { self?.onKey(key) }
            }
        }

        override func pressesEnded(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
            stopRepeating()
            super.pressesEnded(presses, with: event)
        }

        override func pressesCancelled(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
            stopRepeating()
            super.pressesCancelled(presses, with: event)
        }

        func stopRepeating() {
            repeating?.invalidate()
            repeating = nil
        }
    }
}
