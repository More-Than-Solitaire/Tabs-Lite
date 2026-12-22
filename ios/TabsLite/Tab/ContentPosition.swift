import CoreGraphics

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
