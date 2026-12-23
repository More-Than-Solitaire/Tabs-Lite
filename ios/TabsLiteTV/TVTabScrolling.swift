import Shared
import SwiftUI
import UIKit

/// Scrolls the tab for the remote, autoscroll and the phone, and says where it is as it scrolls
@MainActor
final class TVTabScroller: NSObject {
    let driver = AutoscrollDriver()
    /// Where each content block is in the scroll view's content (`TabContentView.onBlockFrames`)
    var blockFrames: [Int: CGRect] = [:] { didSet { report() } }
    /// How far a line is, in points, for a phone that scrolls by lines
    var lineHeight: CGFloat = 40
    /// Called with how far through the tab it's scrolled (0...1) and the content position (`ContentPosition`)
    var onScrolled: ((Float, Float) -> Void)? { didSet { report() } }
    private var observation: NSKeyValueObservation?
    /// Where the last animated scroll ends, which the next one adds to if it's still moving
    private var target: CGFloat = 0
    private var lastReported: (Float, Float)?

    var scrollView: UIScrollView? {
        get { driver.scrollView }
        set {
            guard driver.scrollView !== newValue else { return }
            driver.scrollView = newValue
            observation = newValue?.observe(\.contentOffset) { [weak self] _, _ in
                MainActor.assumeIsolated { self?.report() }
            }
            // the blocks may be laid out before the scroll view is found
            report()
        }
    }

    private var maxY: CGFloat {
        guard let scrollView else { return 0 }
        return max(scrollView.contentSize.height - scrollView.bounds.height, 0)
    }

    var isAtTop: Bool { (scrollView?.contentOffset.y ?? 0) <= 1 }

    /// Scrolls by `distance` with a short animation; quick presses add up
    func scroll(by distance: CGFloat) {
        guard let scrollView else { return }
        let from = driver.isAnimatingPage ? target : scrollView.contentOffset.y
        scroll(to: from + distance)
    }

    /// Scrolls by a part of the screen, down if positive
    func page(_ fraction: CGFloat) { scroll(by: fraction * (scrollView?.bounds.height ?? 800)) }

    fileprivate func scroll(to y: CGFloat) {
        guard let scrollView else { return }
        target = min(max(y, 0), maxY)
        driver.scroll(by: target - scrollView.contentOffset.y)
    }

    /// Moves with a finger on the remote, at once
    fileprivate func drag(to y: CGFloat) {
        guard let scrollView else { return }
        scrollView.contentOffset.y = min(max(y, 0), maxY)
    }

    private func report() {
        guard let onScrolled, let scrollView, let position = ContentPosition.at(y: scrollView.contentOffset.y, blockFrames: blockFrames) else { return }
        let progress = maxY > 0 ? Double(min(max(scrollView.contentOffset.y / maxY, 0), 1)) : 0
        // a hundredth is plenty for a progress bar, and for the phone to follow
        let rounded = (Float((progress * 100).rounded() / 100), Float((position * 100).rounded() / 100))
        if let last = lastReported, last == rounded { return }
        lastReported = rounded
        onScrolled(rounded.0, rounded.1)
    }
}

/// What the phone asks for; Kotlin calls it on the main thread
extension TVTabScroller: @preconcurrency Shared.TvTabScroller {
    func scrollBy(pages: Float, lines: Int32) {
        page(CGFloat(pages) + CGFloat(lines) * lineHeight / max(scrollView?.bounds.height ?? 800, 1))
    }

    func seekTo(percent: Float, position: KotlinFloat?) {
        if let position, let y = ContentPosition.y(of: Double(position.floatValue), blockFrames: blockFrames) {
            scroll(to: y)
        } else {
            scroll(to: CGFloat(percent) * maxY)
        }
    }
}

/// Lies over the tab and takes the remote's focus, so up and down scroll the tab instead of moving between buttons
struct TVTabSurface: UIViewRepresentable {
    let scroller: TVTabScroller
    /// Whether there are chords at the end of the tab, which right moves to
    let hasChordsBeside: Bool
    /// The middle of the remote's clickpad was pressed
    let onSelect: () -> Void

    func makeUIView(context: Context) -> SurfaceView { SurfaceView(scroller: scroller) }
    func updateUIView(_ uiView: SurfaceView, context: Context) {
        uiView.hasChordsBeside = hasChordsBeside
        uiView.onSelect = onSelect
    }

    final class SurfaceView: UIView {
        private let scroller: TVTabScroller
        var hasChordsBeside = false
        var onSelect: () -> Void = {}
        /// Where the tab was when the finger touched the remote
        private var dragStart: CGFloat = 0

        /// How much of the screen a press of up or down scrolls: enough stays to keep your place
        private static let pagePart: CGFloat = 0.45
        /// How far a flick carries on, in seconds at its speed
        private static let flickSeconds: CGFloat = 0.25

        init(scroller: TVTabScroller) {
            self.scroller = scroller
            super.init(frame: .zero)
            let pan = UIPanGestureRecognizer(target: self, action: #selector(panned))
            pan.allowedTouchTypes = [NSNumber(value: UITouch.TouchType.indirect.rawValue)]
            addGestureRecognizer(pan)
            isAccessibilityElement = true
            accessibilityIdentifier = "tab-surface"
        }

        @available(*, unavailable) required init?(coder: NSCoder) { fatalError("init(coder:) isn't used") }

        override var canBecomeFocused: Bool { true }

        /// Focus stays here while the remote scrolls. Up leaves for the controls once the tab is at its top.
        override func shouldUpdateFocus(in context: UIFocusUpdateContext) -> Bool {
            guard context.previouslyFocusedItem === self else { return super.shouldUpdateFocus(in: context) }
            if context.focusHeading.contains(.up) { return scroller.isAtTop }
            if context.focusHeading == .right { return hasChordsBeside }
            return context.focusHeading.isDisjoint(with: [.down, .left, .right])
        }

        override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
            switch presses.first?.type {
            case .select: onSelect()
            case .downArrow: scroller.page(Self.pagePart)
            case .upArrow where !scroller.isAtTop: scroller.page(-Self.pagePart)
            default: super.pressesBegan(presses, with: event)
            }
        }

        @objc private func panned(_ pan: UIPanGestureRecognizer) {
            switch pan.state {
            case .began: dragStart = scroller.scrollView?.contentOffset.y ?? 0
            case .changed: scroller.drag(to: dragStart - pan.translation(in: self).y)
            case .ended: scroller.scroll(by: -pan.velocity(in: self).y * Self.flickSeconds)
            default: break
            }
        }
    }
}
