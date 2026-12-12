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
