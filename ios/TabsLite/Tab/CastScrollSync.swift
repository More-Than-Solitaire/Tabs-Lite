import SharedStubs
import UIKit

/// Positions in the tab's content (`contentPosition` in `TabRemoteState.kt`): the index of the content block at a
/// point plus how far through it, which line up across screens of different sizes and fonts. -1...0 is the header.
enum ContentPosition {
    /// The position at `y` in the scroll view's content, from the blocks' frames there; nil before they're laid out
    static func at(y: CGFloat, blockFrames: [Int: CGRect]) -> Double? {
        guard let first = blockFrames[0] else { return nil }
        if y < first.minY {
            return first.minY > 0 ? Double(max(y, 0) / first.minY) - 1 : 0
        }
        guard let (index, frame) = blockFrames.filter({ $0.value.minY <= y }).max(by: { $0.key < $1.key }) else { return nil }
        let fraction = frame.height > 0 ? min(max((y - frame.minY) / frame.height, 0), 1) : 0
        return Double(index) + Double(fraction)
    }

    /// Where `position` is in the scroll view's content, or nil if its block isn't laid out
    static func y(of position: Double, blockFrames: [Int: CGRect]) -> CGFloat? {
        if position < 0 {
            guard let first = blockFrames[0] else { return nil }
            return CGFloat(position + 1) * first.minY
        }
        let index = Int(position)
        if let frame = blockFrames[index] {
            return frame.minY + CGFloat(position - Double(index)) * frame.height
        }
        // past the last block, at what follows the content
        guard let last = blockFrames.max(by: { $0.key < $1.key }), index > last.key else { return nil }
        return last.value.maxY
    }
}

/// Keeps the phone's tab in step with the TV showing it while casting (`CastScrollSync.kt`): it follows the TV, and
/// whatever the user scrolls it to, the TV goes to.
@MainActor
final class CastScrollSyncer: NSObject {
    /// The tab's autoscroll, for its scroll view and whether the user is scrolling it
    weak var driver: AutoscrollDriver?
    /// Where each content block is in the scroll view's content (`TabContentView.onBlockFrames`)
    var blockFrames: [Int: CGRect] = [:]
    /// Called with the content position and how far through the tab (0...1) the user scrolled to
    var onScrolledTo: ((Double, Double) -> Void)?
    private let follower = CastScrollFollower()
    private var displayLink: CADisplayLink?
    /// The TV's position last given to the follower, to give it each new one once
    private var lastTvPosition: Double?
    /// The TV's latest position, and whether it autoscrolls, not yet given to the follower
    private var pendingTv: (position: Double, autoscrolling: Bool)?
    /// Whether the user scrolled during the last frame
    private var userScrolled = false

    /// How long the phone takes to close most of the gap to where the TV is, in seconds
    private static let followTimeConstant = 0.08

    /// Follows `remote` while it shows `tabId`, this screen's, and stops otherwise
    func update(remote: TabRemoteUiState?, tabId: String?) {
        guard let remote, remote.scrollsWith(tabId: tabId) else {
            stop()
            return
        }
        if let position = remote.position, position != lastTvPosition {
            lastTvPosition = position
            pendingTv = (position, remote.isAutoscrolling)
        }
        if displayLink == nil {
            let link = CADisplayLink(target: self, selector: #selector(step))
            link.add(to: .main, forMode: .common)
            displayLink = link
        }
    }

    /// Stops following the TV, until `update` is given one showing this tab again
    func stop() {
        displayLink?.invalidate()
        displayLink = nil
        lastTvPosition = nil
        pendingTv = nil
    }

    @objc private func step(_ link: CADisplayLink) {
        guard let driver, let scrollView = driver.scrollView else { return }
        let nowMs = link.timestamp * 1000
        // the line the two screens line up at: the top of what's visible, under the bars and pinned chords
        let line = scrollView.contentOffset.y + scrollView.adjustedContentInset.top
        let position = ContentPosition.at(y: line, blockFrames: blockFrames)

        if driver.userIsScrolling || driver.isAnimatingPage {
            if let position {
                follower.onUserScrolled(position, nowMs: nowMs)
                onScrolledTo?(position, progress(scrollView))
            }
            userScrolled = true
            return
        }
        if userScrolled, let position {
            // where it came to rest, in case the last one sent was dropped as too soon after another
            follower.onUserScrolled(position, nowMs: nowMs)
            onScrolledTo?(position, progress(scrollView))
        }
        userScrolled = false

        if let tv = pendingTv {
            pendingTv = nil
            follower.onTvPosition(tv.position, nowMs: nowMs, autoscrolling: tv.autoscrolling)
        }
        guard let target = follower.target(nowMs: nowMs), let targetY = ContentPosition.y(of: target, blockFrames: blockFrames) else { return }
        let maxY = max(scrollView.contentSize.height + scrollView.adjustedContentInset.bottom - scrollView.bounds.height, -scrollView.adjustedContentInset.top)
        let wanted = min(max(targetY - scrollView.adjustedContentInset.top, -scrollView.adjustedContentInset.top), maxY)
        let gap = wanted - scrollView.contentOffset.y
        guard abs(gap) >= 0.5 else { return }
        let elapsed = min(max(link.targetTimestamp - link.timestamp, 0), 0.1)
        let step = gap * CGFloat(1 - exp(-elapsed / Self.followTimeConstant))
        scrollView.contentOffset.y += abs(step) < 0.5 ? gap : step
    }

    /// How far through the tab the scroll view is, 0...1, for TVs that don't know content positions
    private func progress(_ scrollView: UIScrollView) -> Double {
        let top = -scrollView.adjustedContentInset.top
        let end = scrollView.contentSize.height + scrollView.adjustedContentInset.bottom - scrollView.bounds.height
        guard end > top else { return 0 }
        return Double(min(max((scrollView.contentOffset.y - top) / (end - top), 0), 1))
    }
}
