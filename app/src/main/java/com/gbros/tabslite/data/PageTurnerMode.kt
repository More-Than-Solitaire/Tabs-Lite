package com.gbros.tabslite.data

/**
 * What a Bluetooth page turner, foot pedal, or keyboard press does on the tab screen
 */
enum class PageTurnerMode {
    /**
     * Ignore page turner presses
     */
    Off,

    /**
     * Forward starts or pauses autoscroll; back scrolls up a couple of lines
     */
    Autoscroll,

    /**
     * Forward scrolls down a page; back scrolls up a page
     */
    PageDown,

    /**
     * Forward scrolls down a line; back scrolls up a line
     */
    LineDown;

    companion object {
        /**
         * Parse a stored preference value, falling back to [Autoscroll] if it's missing or unknown
         */
        fun fromPreferenceValue(value: String?): PageTurnerMode =
            entries.firstOrNull { it.name == value } ?: Autoscroll
    }
}
