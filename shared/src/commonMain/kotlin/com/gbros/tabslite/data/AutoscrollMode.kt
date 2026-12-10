package com.gbros.tabslite.data

/**
 * How autoscroll moves through a tab
 */
enum class AutoscrollMode {
    /**
     * Scroll at the speed set with the slider
     */
    Timed,

    /**
     * Listen through the microphone and keep the chord being played in view
     */
    FollowChords,
}
