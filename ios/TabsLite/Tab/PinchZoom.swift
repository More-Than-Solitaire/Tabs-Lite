import SharedStubs

/// Turns `MagnifyGesture`'s magnification, which is since the pinch started, into each event's change, since
/// `onZoom` multiplies the current font size (`TabViewModel.onZoom`). Each pinch starts with a new one.
struct PinchZoom {
    /// The text size when the pinch started, or nil when there's none
    var startSize: Double?
    private var last: Double = 1

    mutating func factor(magnification: Double) -> Double {
        guard magnification > 0 else { return 1 }
        defer { last = magnification }
        return magnification / last
    }
}

extension TabViewModeling {
    /// Makes the text a step bigger or smaller, and saves that
    @MainActor func stepTextSize(bigger: Bool) {
        onZoom(zoomFactor: bigger ? 1.1 : 1 / 1.1)
        onZoomFinished()
    }
}
