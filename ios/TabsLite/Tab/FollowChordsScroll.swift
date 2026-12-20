import QuartzCore
import SharedStubs
import SwiftUI

/// A line of tab content, as the id `TabContentView` gives it for scrolling to
struct FollowAnchor: Hashable {
    var block: Int
    var line: Int
}

/// Where each block of tab content is, by its index (`TabContentView.onBlockFrames`)
struct BlockFramesKey: PreferenceKey {
    static let defaultValue: [Int: CGRect] = [:]
    static func reduce(value: inout [Int: CGRect], nextValue: () -> [Int: CGRect]) {
        value.merge(nextValue()) { $1 }
    }
}

/// While following chords, keeps the line of the chord being played on a reading line about a third of the way down
/// the screen, moving smoothly as the player moves on to the next line (`FollowChordsScroll.kt`). When the user
/// scrolls by hand, following picks up again from the chord on the reading line once they've stopped for a moment.
final class FollowChordsScroller {
    /// How far down the visible part of the tab the chord being played is kept, leaving the lines after it in view
    static let readingLine: CGFloat = 0.3
    /// How long a move to the next line takes
    private static let scrollSeconds = 0.6
    /// After the user scrolls by hand, how long to wait before following again from where they left it
    private static let manualScrollSettleSeconds: CFTimeInterval = 1.5

    /// Where each block of the tab is, in `TabContentView.coordinateSpace`
    var blockFrames: [Int: CGRect] = [:]
    /// The line last moved to, so other chords on the same line don't move the tab
    private var lastAnchor: FollowAnchor?
    /// When following last picked up from the reading line
    private var pickedUpAt: CFTimeInterval = 0
    /// The last chord on screen last given to `reportLastVisible`'s `report`
    private var lastReported: Int??

    /// Following started: pick up from wherever the tab is
    func start(driver: AutoscrollDriver, sequence: ChordSequence, onFollowPositionSet: (Int) -> Void) {
        lastAnchor = nil
        pickedUpAt = CACurrentMediaTime()
        if let index = chordAtReadingLine(driver: driver, sequence: sequence) { onFollowPositionSet(index) }
    }

    /// The player moved on to `chord`: move its line to the reading line, unless the user is scrolling by hand
    func follow(
        _ chord: ChordEvent,
        blocks: [TabContentBlock],
        sequence: ChordSequence,
        driver: AutoscrollDriver,
        proxy: ScrollViewProxy,
        onFollowPositionSet: (Int) -> Void
    ) {
        if driver.userIsScrolling { return }
        // after the user scrolled by hand, wait for them to settle, then follow from the chord they left on the
        // reading line rather than pulling the tab back to where the player was
        if let scrolled = driver.lastUserScroll, scrolled > pickedUpAt {
            let now = CACurrentMediaTime()
            guard now - scrolled >= Self.manualScrollSettleSeconds else { return }
            pickedUpAt = now
            lastAnchor = nil
            if let index = chordAtReadingLine(driver: driver, sequence: sequence) {
                onFollowPositionSet(index)
                return
            }
        }

        guard blocks.indices.contains(chord.blockIndex) else { return }
        let block = blocks[chord.blockIndex]
        let line = block.tab ? TabLineLayout.lineIndex(ofOffset: chord.charOffset, in: block.text) : 0
        let anchor = FollowAnchor(block: chord.blockIndex, line: line)
        guard anchor != lastAnchor else { return }
        lastAnchor = anchor
        withAnimation(.easeInOut(duration: Self.scrollSeconds)) {
            proxy.scrollTo(anchor, anchor: UnitPoint(x: 0, y: Self.readingLine))
        }
    }

    /// Calls `report` with the index in `sequence` of the last chord wholly on screen (nil if none) when it has changed,
    /// so following doesn't move past what the player can see
    func reportLastVisible(driver: AutoscrollDriver, sequence: ChordSequence, report: (Int?) -> Void) {
        let last = lastVisibleChord(driver: driver, sequence: sequence)
        guard last != lastReported else { return }
        lastReported = last
        report(last)
    }

    /// The index in `sequence` of the last chord in a block wholly on screen, or nil if none is
    private func lastVisibleChord(driver: AutoscrollDriver, sequence: ChordSequence) -> Int? {
        guard let scrollView = driver.scrollView else { return nil }
        let insets = scrollView.adjustedContentInset
        let bottomY = scrollView.contentOffset.y + scrollView.bounds.height - insets.bottom
        guard let last = blockFrames.filter({ $0.value.minY < bottomY }).max(by: { $0.key < $1.key }) else { return nil }
        let block = last.key
        let frame = last.value
        // a block can be many lines, so of the last one on screen count the share of its chords that's shown
        let inBlock = sequence.events.filter { $0.blockIndex == block }
        let shown = min(max((bottomY - frame.minY) / max(frame.height, 1), 0), 1)
        let shownCount = Int(CGFloat(inBlock.count) * shown)
        return shownCount > 0 ? inBlock[shownCount - 1].index : sequence.events.last { $0.blockIndex < block }?.index
    }

    /// The index in `sequence` of the first chord at or after the reading line
    private func chordAtReadingLine(driver: AutoscrollDriver, sequence: ChordSequence) -> Int? {
        guard let scrollView = driver.scrollView else { return nil }
        let insets = scrollView.adjustedContentInset
        let visible = scrollView.bounds.height - insets.top - insets.bottom
        // the content's coordinates: the top of the content is at offset -insets.top
        let readingY = scrollView.contentOffset.y + insets.top + visible * Self.readingLine
        guard let block = blockFrames.filter({ $0.value.maxY > readingY }).min(by: { $0.key < $1.key })?.key else { return nil }
        return sequence.events.first { $0.blockIndex >= block }?.index
    }
}
