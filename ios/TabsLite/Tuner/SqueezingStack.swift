import SwiftUI

/// Stacks its children, centered, as a `VStack` does. If that's taller than `height`, the gaps and the children with `squeezes` all get
/// shorter by the same share of what they can, until it fits or they're as short as they get.
struct SqueezingStack: Layout {
    /// The gap between the children when everything fits
    let spacing: CGFloat
    /// The smallest gap
    let minSpacing: CGFloat
    /// The height to fit in, or nil if it isn't known yet, which squeezes nothing
    let height: CGFloat?

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let arranged = arrange(width: proposal.width, subviews: subviews)
        let width = proposal.width ?? subviews.map { $0.sizeThatFits(.unspecified).width }.max() ?? 0
        return CGSize(width: width, height: arranged.heights.reduce(0, +) + arranged.spacing * CGFloat(max(subviews.count - 1, 0)))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let arranged = arrange(width: bounds.width, subviews: subviews)
        var y = bounds.minY
        for (subview, height) in zip(subviews, arranged.heights) {
            subview.place(at: CGPoint(x: bounds.midX, y: y), anchor: .top, proposal: ProposedViewSize(width: bounds.width, height: height))
            y += height + arranged.spacing
        }
    }

    /// The height of each child and the gap between them, at this width
    private func arrange(width: CGFloat?, subviews: Subviews) -> (heights: [CGFloat], spacing: CGFloat) {
        let ranges = subviews.map { subview -> ClosedRange<CGFloat> in
            if let range = subview[SqueezeRange.self] { return range }
            let height = subview.sizeThatFits(ProposedViewSize(width: width, height: nil)).height
            return height...height
        }
        let gaps = CGFloat(max(subviews.count - 1, 0))
        let kept = subviews.map { $0[KeptHeight.self] }.reduce(0, +)
        let full = ranges.map(\.upperBound).reduce(0, +) + gaps * spacing + kept
        let canLose = ranges.map { $0.upperBound - $0.lowerBound }.reduce(0, +) + gaps * (spacing - minSpacing)
        let share = canLose > 0 ? min(max((full - (height ?? full)) / canLose, 0), 1) : 0
        return (ranges.map { $0.upperBound - share * ($0.upperBound - $0.lowerBound) }, spacing - share * (spacing - minSpacing))
    }
}

/// The heights a child of a `SqueezingStack` can have, or nil if it always has its own
private struct SqueezeRange: LayoutValueKey {
    static let defaultValue: ClosedRange<CGFloat>? = nil
}

/// How much taller a child of a `SqueezingStack` may become
private struct KeptHeight: LayoutValueKey {
    static let defaultValue: CGFloat = 0
}

extension View {
    /// In a `SqueezingStack`, is as high as the top of `heights`, or as little as its bottom when there's less room. Call it last.
    func squeezes(_ heights: ClosedRange<CGFloat>) -> some View { layoutValue(key: SqueezeRange.self, value: heights) }

    /// In a `SqueezingStack`, counts as this much taller, so the others don't change size when it becomes that. Call it last.
    func keepsFree(_ height: CGFloat) -> some View { layoutValue(key: KeptHeight.self, value: height) }
}
