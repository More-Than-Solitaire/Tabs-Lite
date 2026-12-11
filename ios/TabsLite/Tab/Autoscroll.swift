import SharedStubs
import SwiftUI
import UIKit

/// Scrolls the tab smoothly, a fraction of a point each frame, as Android's autoscroll does a pixel at a time.
/// SwiftUI's `ScrollView` on iOS 17 has no way to set a fractional offset, so this drives the `UIScrollView`
/// behind it, found by `ScrollViewFinder`.
final class AutoscrollDriver: NSObject {
    weak var scrollView: UIScrollView?
    var pointsPerSecond: Double = 30
    /// Called when autoscroll reaches the end of the tab
    var onReachedEnd: (() -> Void)?
    /// Where the pages are while the tab is shown in columns, or nil in one column. In columns, scrolling would
    /// move the top of the next column off the screen before it's read, so autoscroll turns a page each time it
    /// would have scrolled a page's height instead.
    var pages: TabPagePositions?
    private var displayLink: CADisplayLink?
    private var lastTimestamp: CFTimeInterval?
    private var position: Double = 0
    /// How far autoscroll would have scrolled since the last page turn, in columns
    private var pageProgress: Double = 0

    var isRunning: Bool { displayLink != nil }

    func start() {
        guard displayLink == nil else { return }
        position = Double(scrollView?.contentOffset.y ?? 0)
        lastTimestamp = nil
        pageProgress = 0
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
        let maxY = max(scrollView.contentSize.height + scrollView.adjustedContentInset.bottom - scrollView.bounds.height, -scrollView.adjustedContentInset.top)
        let y = min(max(scrollView.contentOffset.y + distance, -scrollView.adjustedContentInset.top), maxY)
        scrollView.setContentOffset(CGPoint(x: scrollView.contentOffset.x, y: y), animated: true)
        position = Double(y)
    }

    var pageHeight: CGFloat { (scrollView?.bounds.height ?? 600) * 0.85 }

    /// How far to scroll to turn to the next (or previous) page of columns, or nil if the tab isn't in columns or
    /// there's no page that way
    func pageTurnDistance(forward: Bool) -> CGFloat? {
        guard let pages, let scrollView else { return nil }
        // the top of what's shown, below the navigation bar, in the window
        let visibleTop = scrollView.convert(CGPoint(x: 0, y: scrollView.contentOffset.y + scrollView.adjustedContentInset.top), to: nil).y
        return pages.turnDistance(forward: forward, visibleTop: visibleTop)
    }

    @objc private func step(_ link: CADisplayLink) {
        guard let scrollView else { return }
        // after a stall (or time in the background), carry on as if at most 0.1 s had passed, so the tab doesn't jump
        let elapsed = min(link.timestamp - (lastTimestamp ?? link.timestamp), 0.1)
        lastTimestamp = link.timestamp
        if let pages, pages.pageHeight > 0 {
            turnPageWhenDue(scrollView, pageHeight: pages.pageHeight, elapsed: elapsed)
            return
        }
        // the user may have dragged the tab since the last frame
        if abs(Double(scrollView.contentOffset.y) - position) > 2 { position = Double(scrollView.contentOffset.y) }
        position += pointsPerSecond * elapsed
        let maxY = Double(scrollView.contentSize.height + scrollView.adjustedContentInset.bottom - scrollView.bounds.height)
        if position >= maxY {
            position = maxY
            scrollView.contentOffset.y = CGFloat(maxY)
            stop()
            onReachedEnd?()
            return
        }
        scrollView.contentOffset.y = CGFloat(position)
    }

    /// In columns: turn to the next page once autoscroll would have scrolled a page's height
    private func turnPageWhenDue(_ scrollView: UIScrollView, pageHeight: CGFloat, elapsed: Double) {
        // stay still while the user is scrolling
        guard !scrollView.isDragging && !scrollView.isDecelerating else { return }
        pageProgress += pointsPerSecond * elapsed
        guard pageProgress >= Double(pageHeight) else { return }
        pageProgress = 0
        let maxY = scrollView.contentSize.height + scrollView.adjustedContentInset.bottom - scrollView.bounds.height
        if scrollView.contentOffset.y >= maxY - 1 {
            stop()
            onReachedEnd?()
            return
        }
        scroll(by: pageTurnDistance(forward: true) ?? pageHeight)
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
/// scrolling the buttons fade to the opacity set in advanced settings.
struct AutoscrollControls: View {
    let autoscroll: AutoscrollUiState
    let onToggle: () -> Void
    let onSpeedChange: (Double) -> Void
    let onSpeedChangeFinished: () -> Void
    @State private var showingSpeed = false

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
                    // longer on an iPad, for finer control
                    .frame(maxWidth: DeviceScreen.isTablet ? 320 : 200)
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
                    .foregroundStyle(.white)
                    .shadow(radius: 3, y: 1)
            }
            .accessibilityLabel(autoscroll.paused ? L.s("generic_action_play") : L.s("generic_action_pause"))
        }
        .opacity(autoscroll.paused || showingSpeed ? 1 : max(autoscroll.buttonOpacity, 0.05))
        .allowsHitTesting(autoscroll.paused || showingSpeed || autoscroll.buttonOpacity > 0)
        .animation(.easeInOut(duration: 0.2), value: autoscroll.paused)
    }
}
