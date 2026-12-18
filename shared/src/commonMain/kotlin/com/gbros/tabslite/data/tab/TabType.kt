package com.gbros.tabslite.data.tab

/**
 * Other kinds (Guitar Pro, Power Tab, video lessons) need a player the app doesn't have, so they're
 * never searched for or listed. [ugId] is the number ultimate-guitar.com's search takes in `type[]`.
 */
enum class TabType(val ugId: Int, val serverName: String) {
    Chords(300, "Chords"),
    Tabs(200, "Tabs"),
    Ukulele(800, "Ukulele Chords"),
    Bass(400, "Bass Tabs"),
    Drums(700, "Drum Tabs"),
    ;

    companion object {
        /** What search shows until the user picks other types: the only type the app used to show */
        val DEFAULT_SEARCH_TYPES: Set<TabType> = setOf(Chords)

        /** The kinds a new tab can be created as, in the order they're offered: Ukulele Chords is retired */
        val CREATABLE: List<TabType> = listOf(Chords, Tabs, Bass, Drums)

        /** Null for kinds the app can't show */
        fun fromServerName(serverName: String): TabType? =
            entries.firstOrNull { it.serverName.equals(serverName.trim(), ignoreCase = true) }
    }
}

/** Null if the app can't show it */
val Tab.tabType: TabType? get() = TabType.fromServerName(type)
