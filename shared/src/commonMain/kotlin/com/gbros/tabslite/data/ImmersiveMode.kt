package com.gbros.tabslite.data

/** When the system bars are hidden on the tab screen */
enum class ImmersiveMode {
    Off,
    WhileAutoscrolling,
    Always;

    /** Whether choosing it needs Pro */
    val needsPro: Boolean get() = this == Always

    /** Whether the bars are hidden now, by whether the tab is [autoscrolling] */
    fun hidesBars(autoscrolling: Boolean): Boolean = this == Always || this == WhileAutoscrolling && autoscrolling
}
