import SharedStubs
import SwiftUI
import UIKit

/// A text view the tab's content is written in (rather than one of its details), whose keyboard can have the
/// details' room
protocol ContentTextInput: UITextView {}

/// A plain text view the content is written in
final class ContentTextView: UITextView, ContentTextInput {
    let editorUndoManager = EditorUndoManager()
    override var undoManager: UndoManager? { editorUndoManager }
}

/// Reports a text view's text, selection and the text the keyboard is composing (its marked text), and keeps the
/// view in step with the state without disturbing that composition
final class EditorTextCoordinator: NSObject, UITextViewDelegate {
    var onChange: (String, Range<Int>, Range<Int>?) -> Void = { _, _, _ in }
    var onFocus: () -> Void = {}
    var restyle: ((UITextView) -> Void)?
    /// Scroll the text view's scrolling container to keep the caret in sight (it doesn't scroll itself)
    var revealsCaret = false
    private var isUpdating = false
    private var handledFocusRequest = 0
    /// The revision the view last took the text of, nil until it has
    private var shownRevision: Int?
    /// What was reported last, nil once the view has taken a new revision
    private var reported: Report?

    /// What the view shows, as `onChange` is told
    private struct Report: Equatable {
        let text: String
        let selection: Range<Int>
        let composition: Range<Int>?
    }

    /// Show `text` and `selection` if `revision` went up since the view last took them. Otherwise the view keeps
    /// what it shows: what it reported reaches the state a moment later, by which time more may have been typed.
    func sync(_ view: UITextView, text: String, selection: Range<Int>?, revision: Int, setText: (String) -> Void) {
        // the keyboard is composing: the view has the newest text
        guard view.markedTextRange == nil, shownRevision != revision else { return }
        shownRevision = revision
        reported = nil
        isUpdating = true
        defer { isUpdating = false }
        if view.text != text { setText(text) }
        if let selection {
            let length = (text as NSString).length
            let start = min(selection.lowerBound, length)
            let range = NSRange(location: start, length: min(selection.upperBound, length) - start)
            if view.selectedRange != range { view.selectedRange = range }
        }
    }

    func syncFocus(_ view: UITextView, _ focus: FocusRequest) {
        if focus.resign {
            if view.isFirstResponder { DispatchQueue.main.async { view.resignFirstResponder() } }
            return
        }
        guard focus.request != handledFocusRequest else { return }
        handledFocusRequest = focus.request
        if focus.wanted && focus.request > 0 && !view.isFirstResponder {
            DispatchQueue.main.async { view.becomeFirstResponder() }
        }
    }

    func textViewDidChange(_ textView: UITextView) {
        if textView.markedTextRange == nil { restyle?(textView) }
        report(textView)
        revealCaretSoon(textView)
    }

    func textViewDidChangeSelection(_ textView: UITextView) {
        report(textView)
        revealCaretSoon(textView)
    }

    /// Once the view has been laid out again (it widens as lines get longer), scroll it into sight
    func revealCaretSoon(_ textView: UITextView) {
        guard revealsCaret else { return }
        DispatchQueue.main.async { [weak textView] in
            if let textView { Self.revealCaret(textView) }
        }
    }

    /// Scroll the nearest scroll view `view` is in so its caret, and a couple of characters around it, are in sight
    static func revealCaret(_ view: UITextView) {
        guard view.isFirstResponder, let position = view.selectedTextRange?.end else { return }
        var ancestor = view.superview
        while let candidate = ancestor, !(candidate is UIScrollView) { ancestor = candidate.superview }
        guard let scrollView = ancestor as? UIScrollView else { return }
        let margin = EditorFont.charWidth(view.font ?? EditorFont.mono()) * 2
        let caret = view.caretRect(for: position).insetBy(dx: -margin, dy: 0)
        scrollView.scrollRectToVisible(view.convert(caret, to: scrollView), animated: false)
    }

    func textViewDidBeginEditing(_ textView: UITextView) {
        if !isUpdating { onFocus() }
    }

    private func report(_ textView: UITextView) {
        guard !isUpdating else { return }
        let range = textView.selectedRange
        var composition: Range<Int>?
        if let marked = textView.markedTextRange {
            let start = textView.offset(from: textView.beginningOfDocument, to: marked.start)
            composition = start..<textView.offset(from: textView.beginningOfDocument, to: marked.end)
        }
        // an edit is reported for the selection and again for the text; the state may have changed it (Backspace after a
        // chord deletes the chord), so the second would be taken for another edit
        let report = Report(text: textView.text, selection: range.location..<(range.location + range.length), composition: composition)
        guard report != reported else { return }
        reported = report
        onChange(report.text, report.selection, report.composition)
    }
}
