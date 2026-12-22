import SharedStubs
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
    /// The user tapping the tab. On the scroll view itself, since SwiftUI's tap gesture on a `ScrollView` isn't
    /// recognized while this moves it.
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
    /// When the user last dragged the tab (`CACurrentMediaTime`)
    private(set) var lastUserScroll: CFTimeInterval?

    var isRunning: Bool { displayLink != nil }

    /// Whether a page turner's animated scroll is moving the tab, which counts as the user's scrolling
    var isAnimatingPage: Bool { CACurrentMediaTime() < animatingUntil }

    /// Whether the user is dragging the tab, or it's still moving from their fling
    var userIsScrolling: Bool {
        guard let scrollView else { return false }
        return scrollView.isTracking || scrollView.isDragging || scrollView.isDecelerating
    }

    @objc private func userPanned(_ recognizer: UIPanGestureRecognizer) {
        lastUserScroll = CACurrentMediaTime()
        if recognizer.state == .began { onUserTouch?() }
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

    var pageHeight: CGFloat { (scrollView?.bounds.height ?? 600) * 0.85 }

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

/// The autoscroll button, with a speed button that shows the slider (`AutoscrollFloatingActionButton.kt`). While
/// scrolling the buttons fade to the opacity set in advanced settings, which can be none at all, until `revealed`.
struct AutoscrollControls: View {
    let autoscroll: AutoscrollUiState
    /// Shows the buttons in full while scrolling
    var revealed = false
    let onToggle: () -> Void
    let onSpeedChange: (Double) -> Void
    let onSpeedChangeFinished: () -> Void
    @State private var showingSpeed = false

    private var isFaded: Bool { !autoscroll.paused && !showingSpeed && !revealed }

    var body: some View {
        HStack(spacing: 10) {
            if showingSpeed && autoscroll.mode == .timed {
                HStack(spacing: 8) {
                    Image(systemName: "tortoise").foregroundStyle(.secondary).accessibilityHidden(true)
                    Slider(
                        value: Binding(get: { autoscroll.sliderPosition }, set: onSpeedChange),
                        in: 0...1,
                        onEditingChanged: { editing in if !editing { onSpeedChangeFinished() } }
                    )
                    .frame(maxWidth: 200)
                    .accessibilityLabel(L.s("smart_scroll_title"))
                    Image(systemName: "hare").foregroundStyle(.secondary).accessibilityHidden(true)
                }
                .padding(.horizontal, 14)
                .frame(height: 48)
                .background(.regularMaterial, in: Capsule())
                .transition(.move(edge: .trailing).combined(with: .opacity))
            } else if autoscroll.mode == .followChords, !autoscroll.paused, let status = autoscroll.followStatus {
                Label(status.label, systemImage: "waveform")
                    .font(.footnote)
                    .padding(.horizontal, 12)
                    .frame(height: 36)
                    .background(.regularMaterial, in: Capsule())
            }
            if autoscroll.mode == .timed {
                Button { withAnimation(.easeInOut(duration: 0.2)) { showingSpeed.toggle() } } label: {
                    Image(systemName: "gauge.with.dots.needle.50percent")
                        .font(.title3)
                        .frame(width: 44, height: 44)
                        .background(.regularMaterial, in: Circle())
                }
                .accessibilityLabel(L.s("smart_scroll_title"))
            }
            Button(action: onToggle) {
                Image(systemName: autoscroll.paused ? (autoscroll.mode == .timed ? "play.fill" : "waveform") : "pause.fill")
                    .font(.title2)
                    .frame(width: 56, height: 56)
                    .background(.tint, in: Circle())
                    .onTint()
                    .shadow(radius: 3, y: 1)
            }
            .accessibilityLabel(autoscroll.paused ? L.s("generic_action_play") : L.s("generic_action_pause"))
        }
        .opacity(isFaded ? autoscroll.buttonOpacity : 1)
        .allowsHitTesting(!isFaded || autoscroll.buttonOpacity > 0)
        .animation(.easeInOut(duration: 0.2), value: autoscroll.paused)
    }
}
