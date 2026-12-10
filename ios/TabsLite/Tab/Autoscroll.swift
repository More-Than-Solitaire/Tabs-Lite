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
    private var displayLink: CADisplayLink?
    private var lastTimestamp: CFTimeInterval?
    private var position: Double = 0

    var isRunning: Bool { displayLink != nil }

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
        let maxY = max(scrollView.contentSize.height + scrollView.adjustedContentInset.bottom - scrollView.bounds.height, -scrollView.adjustedContentInset.top)
        let y = min(max(scrollView.contentOffset.y + distance, -scrollView.adjustedContentInset.top), maxY)
        scrollView.setContentOffset(CGPoint(x: scrollView.contentOffset.x, y: y), animated: true)
        position = Double(y)
    }

    var pageHeight: CGFloat { (scrollView?.bounds.height ?? 600) * 0.85 }

    @objc private func step(_ link: CADisplayLink) {
        guard let scrollView else { return }
        // after a stall (or time in the background), carry on as if at most 0.1 s had passed, so the tab doesn't jump
        let elapsed = min(link.timestamp - (lastTimestamp ?? link.timestamp), 0.1)
        lastTimestamp = link.timestamp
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

/// The autoscroll button with its speed slider (`AutoscrollFloatingActionButton.kt`). While scrolling it fades
/// to the opacity set in advanced settings; touching it brings it back.
struct AutoscrollControls: View {
    let autoscroll: AutoscrollUiState
    let onToggle: () -> Void
    let onSpeedChange: (Double) -> Void
    let onSpeedChangeFinished: () -> Void
    @State private var expanded = false

    var body: some View {
        HStack(spacing: 12) {
            if expanded || autoscroll.paused {
                if autoscroll.mode == .timed {
                    Image(systemName: "tortoise").foregroundStyle(.secondary).accessibilityHidden(true)
                    Slider(
                        value: Binding(get: { autoscroll.sliderPosition }, set: onSpeedChange),
                        in: 0...1,
                        onEditingChanged: { editing in if !editing { onSpeedChangeFinished() } }
                    )
                    .frame(maxWidth: 220)
                    .accessibilityLabel(L.s("smart_scroll_title"))
                    Image(systemName: "hare").foregroundStyle(.secondary).accessibilityHidden(true)
                } else if let status = autoscroll.followStatus {
                    Label(status.label, systemImage: "waveform")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            Button(action: onToggle) {
                Image(systemName: autoscroll.paused ? (autoscroll.mode == .timed ? "play.fill" : "waveform") : "pause.fill")
                    .font(.title2)
                    .frame(width: 52, height: 52)
                    .background(.tint, in: Circle())
                    .foregroundStyle(.white)
            }
            .accessibilityLabel(autoscroll.paused ? L.s("generic_action_play") : L.s("generic_action_pause"))
        }
        .padding(.leading, (expanded || autoscroll.paused) ? 16 : 0)
        .padding(4)
        .background((expanded || autoscroll.paused) ? AnyShapeStyle(.regularMaterial) : AnyShapeStyle(.clear), in: Capsule())
        .opacity(autoscroll.paused || expanded ? 1 : max(autoscroll.buttonOpacity, 0.05))
        .allowsHitTesting(autoscroll.paused || autoscroll.buttonOpacity > 0 || expanded)
        .simultaneousGesture(TapGesture().onEnded { expanded = !autoscroll.paused && !expanded })
        .animation(.easeInOut(duration: 0.2), value: autoscroll.paused)
        .animation(.easeInOut(duration: 0.2), value: expanded)
    }
}
