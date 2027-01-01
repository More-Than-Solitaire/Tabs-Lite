import Foundation
import SharedStubs
import SwiftUI

/// While following chords, keeps the line of the chord being played on a reading line about a third of the way down
/// the screen, moving smoothly as the player moves on to the next line (`FollowChordsScroll.kt`). When the user
/// scrolls by hand, following picks up again from the chord on the reading line once they've stopped for a moment.
@MainActor final class FollowChordsScroller {
    /// How far down the visible part of the tab the chord being played is kept, leaving the lines after it in view
    static let readingLine: CGFloat = 0.3
    /// How long a move to the next line takes
    private static let scrollSeconds = 0.6
    /// After the user scrolls by hand, how long to wait before following again from where they left it
    private static let manualScrollSettleTime = Duration.milliseconds(700)

    /// Where each block of the tab is, in `TabContentView.coordinateSpace`
    var blockFrames: [Int: CGRect] = [:]
    /// The line last moved to, so other chords on the same line don't move the tab
    private var lastAnchor: FollowAnchor?
    /// Where the tab was before the user scrolled it by hand, or nil if they aren't
    private var scrolledFrom: CGFloat?
    /// Waits for the user to have stopped scrolling
    private var settling: Task<Void, Never>?
    /// The last chord on screen last given to `reportLastVisible`'s `report`
    private var lastReported: Int??

    /// Following started: pick up from wherever the tab is. `onSettled` is called each time the user has scrolled by hand and
    /// stopped, for `settle`.
    func start(driver: AutoscrollDriver, sequence: ChordSequence, onFollowPositionSet: (Int) -> Void, onSettled: @escaping () -> Void) {
        stop(driver: driver)
        lastAnchor = nil
        driver.onUserDrag = { [weak self, weak driver] offset in
            guard let self, let driver else { return }
            // a drag that goes on from another keeps where the first one started
            if scrolledFrom == nil { scrolledFrom = offset }
            settling?.cancel()
            settling = Task { @MainActor in
                do {
                    // let a fling finish, then give the player a moment
                    while driver.userIsScrolling { try await Task.sleep(for: .milliseconds(50)) }
                    try await Task.sleep(for: Self.manualScrollSettleTime)
                } catch { return }
                onSettled()
            }
        }
        if let index = chordAtReadingLine(driver: driver, sequence: sequence) { onFollowPositionSet(index) }
    }

    /// Following stopped, so scrolling by hand doesn't matter any more
    func stop(driver: AutoscrollDriver) {
        driver.onUserDrag = nil
        settling?.cancel()
        scrolledFrom = nil
    }

    /// The user stopped scrolling by hand: follows from the chord they left on the reading line, or if that's still on the line
    /// it was on, goes back to `current`, the chord being played
    func settle(
        current: ChordEvent?,
        blocks: [TabContentBlock],
        sequence: ChordSequence,
        driver: AutoscrollDriver,
        proxy: ScrollViewProxy,
        onFollowPositionSet: (Int) -> Void
    ) {
        guard let from = scrolledFrom else { return }
        scrolledFrom = nil
        lastAnchor = nil
        func line(_ index: Int?) -> FollowAnchor? {
            sequence.events.first { $0.index == index }.flatMap { Self.anchor(of: $0, blocks: blocks) }
        }
        let index = chordAtReadingLine(driver: driver, sequence: sequence)
        let moved = index != nil && line(index) != line(chordAtReadingLine(driver: driver, sequence: sequence, offset: from))
        if moved, let index { onFollowPositionSet(index) }
        // a new position becomes the chord being played, which is followed then
        if let current, !moved || current.index == index { follow(current, blocks: blocks, proxy: proxy) }
    }

    /// The player moved on to `chord`: move its line to the reading line, unless the user is scrolling by hand
    func follow(_ chord: ChordEvent, blocks: [TabContentBlock], proxy: ScrollViewProxy) {
        guard scrolledFrom == nil, let anchor = Self.anchor(of: chord, blocks: blocks), anchor != lastAnchor else { return }
        lastAnchor = anchor
        withAnimation(.easeInOut(duration: Self.scrollSeconds)) {
            proxy.scrollTo(anchor, anchor: UnitPoint(x: 0, y: Self.readingLine))
        }
    }

    /// The line `chord` is on, or nil if the tab doesn't have its block any more
    private static func anchor(of chord: ChordEvent, blocks: [TabContentBlock]) -> FollowAnchor? {
        guard blocks.indices.contains(chord.blockIndex) else { return nil }
        let block = blocks[chord.blockIndex]
        let line = block.tab ? TabLineLayout.lineIndex(ofOffset: chord.charOffset, in: block.text) : 0
        return FollowAnchor(block: chord.blockIndex, line: line)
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
        let bottomY = scrollView.contentOffset.y + scrollView.bounds.height - insets.bottom + driver.heightInOtherColumns
        guard let last = blockFrames.filter({ $0.value.minY < bottomY }).max(by: { $0.key < $1.key }) else { return nil }
        let block = last.key
        let frame = last.value
        // a block can be many lines, so of the last one on screen count the share of its chords that's shown
        let inBlock = sequence.events.filter { $0.blockIndex == block }
        let shown = min(max((bottomY - frame.minY) / max(frame.height, 1), 0), 1)
        let shownCount = Int(CGFloat(inBlock.count) * shown)
        return shownCount > 0 ? inBlock[shownCount - 1].index : sequence.events.last { $0.blockIndex < block }?.index
    }

    /// The index in `sequence` of the chord at the reading line, about, or of the next one; nil if there are no more. `offset` is
    /// how far the tab is scrolled, or nil for where it is now.
    private func chordAtReadingLine(driver: AutoscrollDriver, sequence: ChordSequence, offset: CGFloat? = nil) -> Int? {
        guard let scrollView = driver.scrollView else { return nil }
        let insets = scrollView.adjustedContentInset
        let visible = scrollView.bounds.height - insets.top - insets.bottom
        // the content's coordinates: the top of the content is at offset -insets.top
        let readingY = (offset ?? scrollView.contentOffset.y) + insets.top + visible * Self.readingLine
        guard let (block, frame) = blockFrames.filter({ $0.value.maxY > readingY }).min(by: { $0.key < $1.key }) else { return nil }
        // a block can be a whole verse, so pick its chord about as far through it as the reading line is
        let inBlock = sequence.events.filter { $0.blockIndex == block }
        if inBlock.isEmpty { return sequence.events.first { $0.blockIndex >= block }?.index }
        let through = min(max((readingY - frame.minY) / max(frame.height, 1), 0), 1)
        return inBlock[min(Int(CGFloat(inBlock.count) * through), inBlock.count - 1)].index
    }
}
