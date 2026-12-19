import Foundation

/// `ui.tab.CastScrollFollower`: where a phone showing the tab the TV shows should be scrolled to, in content
/// positions, so it keeps up with the TV between its updates. While the user scrolls the phone it leads instead, and
/// the TV's states sent before the TV caught up are ignored. Times are in milliseconds (a test checks it's Kotlin's).
public final class CastScrollFollower {
    /// How long after the user last scrolled the TV's states are ignored, unless one shows the TV has caught up
    private let graceMs: Double
    /// How close, in content blocks, a TV state must be to where the user scrolled to show the TV has caught up
    private let caughtUpBlocks: Double
    /// How far ahead of the TV's last state to guess, at most; past it the TV has probably stopped
    private let maxGuessMs: Double
    /// The TV's last position taken, or nil before the first or while the user leads
    private var tvPosition: Double?
    /// When `tvPosition` arrived
    private var tvAtMs: Double = 0
    /// How fast the TV scrolls, in content blocks per millisecond, while it autoscrolls
    private var velocity: Double = 0
    /// Where the user last scrolled to, while their scrolling leads
    private var userPosition: Double?
    /// When the user last scrolled
    private var userAtMs: Double = 0

    /// Weight of each new measurement of the TV's speed, which arrives a little unevenly
    private static let smoothing = 0.4
    /// More than this between two states is a jump, not autoscroll
    private static let maxAutoscrollStepBlocks = 2.0

    public init(graceMs: Double = 1_500, caughtUpBlocks: Double = 0.5, maxGuessMs: Double = 400) {
        self.graceMs = graceMs
        self.caughtUpBlocks = caughtUpBlocks
        self.maxGuessMs = maxGuessMs
    }

    /// Whether the user's scrolling leads, and the TV's states are being ignored
    public var leading: Bool { userPosition != nil }

    /// The TV said it's at `position` at `nowMs`, autoscrolling if `autoscrolling`
    public func onTvPosition(_ position: Double, nowMs: Double, autoscrolling: Bool) {
        if let sent = userPosition {
            if abs(position - sent) > caughtUpBlocks && nowMs - userAtMs < graceMs { return }
            userPosition = nil
            tvPosition = nil
        }
        let elapsed = nowMs - tvAtMs
        if !autoscrolling {
            velocity = 0
        } else if let previous = tvPosition, elapsed > 0, abs(position - previous) <= Self.maxAutoscrollStepBlocks {
            let measured = max((position - previous) / elapsed, 0)
            velocity = velocity == 0 ? measured : velocity * (1 - Self.smoothing) + measured * Self.smoothing
        }
        tvPosition = position
        tvAtMs = nowMs
    }

    /// The user scrolled the phone to `position` at `nowMs`; the phone leads until the TV catches up
    public func onUserScrolled(_ position: Double, nowMs: Double) {
        userPosition = position
        userAtMs = nowMs
    }

    /// Where the phone should be at `nowMs`, or nil to leave it where it is (the user leads, or the TV hasn't said)
    public func target(nowMs: Double) -> Double? {
        guard userPosition == nil, let position = tvPosition else { return nil }
        return position + velocity * min(max(nowMs - tvAtMs, 0), maxGuessMs)
    }
}
