package com.gbros.tabslite.data

/** What a page turner, foot pedal or keyboard press does on the tab screen */
enum class PageTurnerMode {
    Off,
    Autoscroll,
    PageDown,
    LineDown;

    /** Whether choosing it needs Pro: without it, page turners can only be left on (the default mode) or turned off */
    val needsPro: Boolean get() = this == PageDown || this == LineDown
}
