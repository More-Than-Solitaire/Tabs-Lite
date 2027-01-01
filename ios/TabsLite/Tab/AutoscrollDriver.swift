import SwiftUI
import UIKit

/// Scrolls the tab smoothly, a fraction of a point each frame, as Android's autoscroll does a pixel at a time.
/// SwiftUI's `ScrollView` on iOS 17 has no way to set a fractional offset, so this drives the `UIScrollView`
/// behind it, found by `ScrollViewFinder`.
final class AutoscrollDriver: NSObject, UIGestureRecognizerDelegate {
    weak var scrollView: UIScrollView? {
        didSet {
            guard scrollView !== oldValue else { return }
            oldValue?.panGestureRecognizer.removeTarget(self, action: #selector(userPanned))
            scrollView?.panGestureRecognizer.addTarget(self, action: #selector(userPanned))
            oldValue?.removeGestureRecognizer(tap)
            scrollView?.addGestureRecognizer(tap)
        }
    }
    /// The user tapping the tab, on the scroll view itself, so a tap below a short tab's end counts too
    private lazy var tap: UITapGestureRecognizer = {
        let tap = UITapGestureRecognizer(target: self, action: #selector(userTapped))
        // chords and links in the tab still get their taps
        tap.cancelsTouchesInView = false
        tap.delegate = self
        return tap
    }()
    var pointsPerSecond: Double = 30
    private var displayLink: CADisplayLink?
    private var lastTimestamp: CFTimeInterval?
    private var position: Double = 0
    /// Until when a page turner's animated scroll is moving the tab, which autoscroll leaves to finish
    private var animatingUntil: CFTimeInterval = 0
    /// Called when the user taps the tab or starts dragging it
    var onUserTouch: (() -> Void)?
    /// Called when the user starts dragging the tab, with its offset before that
    var onUserDrag: ((CGFloat) -> Void)?

    var isRunning: Bool { displayLink != nil }

    /// Whether a page turner's animated scroll is moving the tab, which counts as the user's scrolling
    var isAnimatingPage: Bool { CACurrentMediaTime() < animatingUntil }

    /// Whether the user is dragging the tab, or it's still moving from their fling
    var userIsScrolling: Bool {
        guard let scrollView else { return false }
        return scrollView.isTracking || scrollView.isDragging || scrollView.isDecelerating
    }

    @objc private func userPanned(_ recognizer: UIPanGestureRecognizer) {
        guard recognizer.state == .began else { return }
        onUserTouch?()
        if let scrollView { onUserDrag?(scrollView.contentOffset.y) }
    }

    @objc private func userTapped() { onUserTouch?() }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

    func start() {
        guard displayLink == nil else { return }
        position = Double(scrollView?.contentOffset.y ?? 0)
        lastTimestamp = nil
        let link = CADisplayLink(target: self, selector: #selector(step))
        link.add(to: .main, forMode: .common)
        displayLink = link
    }

    func stop() {
        displayLink?.invalidate()
        displayLink = nil
    }

    /// Scroll by a distance at once, for page turner presses (negative scrolls up)
    func scroll(by distance: CGFloat) {
        guard let scrollView else { return }
        let maxY = Self.maxOffsetY(scrollView)
        let y = min(max(scrollView.contentOffset.y + distance, -scrollView.adjustedContentInset.top), maxY)
        scrollView.setContentOffset(CGPoint(x: scrollView.contentOffset.x, y: y), animated: true)
        position = Double(y)
        // setting the offset each frame would cut the animation short; carry on from its end
        animatingUntil = CACurrentMediaTime() + 0.35
    }

    /// The offset at the end of the tab. A tab shorter than the screen can't scroll: its end is where it starts.
    private static func maxOffsetY(_ scrollView: UIScrollView) -> CGFloat {
        max(scrollView.contentSize.height + scrollView.adjustedContentInset.bottom - scrollView.bounds.height, -scrollView.adjustedContentInset.top)
    }

    /// How much more of the tab is on the screen than the scroll view is tall, in the columns after the first
    var heightInOtherColumns: CGFloat = 0

    var pageHeight: CGFloat { ((scrollView?.bounds.height ?? 600) + heightInOtherColumns) * 0.85 }

    /// Scrolls so that `frame`, in the scroll view's content, starts at the top of the screen, under the bars
    func scrollToTop(of frame: CGRect) {
        guard let scrollView else { return }
        let top = -scrollView.adjustedContentInset.top
        scrollView.contentOffset.y = max(min(frame.minY + top, Self.maxOffsetY(scrollView)), top)
        position = Double(scrollView.contentOffset.y)
    }

    @objc private func step(_ link: CADisplayLink) {
        guard let scrollView else { return }
        // after a stall (or time in the background), carry on as if at most 0.1 s had passed, so the tab doesn't jump
        let elapsed = min(link.timestamp - (lastTimestamp ?? link.timestamp), 0.1)
        lastTimestamp = link.timestamp
        // while the user drags or flings the tab, or a page turner's scroll animates, leave it alone and carry on
        // from where it ends up (Android skips frames while `isScrollInProgress`)
        if userIsScrolling || CACurrentMediaTime() < animatingUntil {
            position = Double(scrollView.contentOffset.y)
            return
        }
        // the tab may have moved some other way since the last frame (scrolling to the top)
        if abs(Double(scrollView.contentOffset.y) - position) > 2 { position = Double(scrollView.contentOffset.y) }
        position += pointsPerSecond * elapsed
        // at the end it stays on, as on Android, so it carries on if the user scrolls back up
        position = min(position, Double(Self.maxOffsetY(scrollView)))
        if scrollView.contentOffset.y != CGFloat(position) { scrollView.contentOffset.y = CGFloat(position) }
    }
}

/// Finds the `UIScrollView` a SwiftUI `ScrollView`'s content is in. Put it in the background of the content.
struct ScrollViewFinder: UIViewRepresentable {
    let onFind: (UIScrollView) -> Void

    func makeUIView(context: Context) -> FinderView {
        let view = FinderView()
        view.onFind = onFind
        view.isUserInteractionEnabled = false
        return view
    }

    func updateUIView(_ uiView: FinderView, context: Context) {}

    final class FinderView: UIView {
        var onFind: ((UIScrollView) -> Void)?
        override func didMoveToWindow() {
            super.didMoveToWindow()
            var view = superview
            while let current = view {
                if let scrollView = current as? UIScrollView {
                    onFind?(scrollView)
                    return
                }
                view = current.superview
            }
        }
    }
}
