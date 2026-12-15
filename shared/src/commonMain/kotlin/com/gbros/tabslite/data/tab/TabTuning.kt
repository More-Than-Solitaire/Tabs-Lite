package com.gbros.tabslite.data.tab

/**
 * The guitar tunings a tab can be written for
 *
 * @param notes The note each string is tuned to, lowest string first. This is what's stored and sent for a tab's
 * tuning. Not URL safe (some contain `#`).
 */
enum class TabTuning(val notes: String) {
    Standard("E A D G B E"),
    DropD("D A D G B E"),
    Celtic("D A D G A D"),
    OpenG("D G D G B D"),
    OpenD("D A D F# A D"),
    HalfStepDown("D# G# C# F# A# D#"),
    DoubleDropD("D A D G B D"),
    OpenC("C G C G C E");

    override fun toString(): String = notes

    /**
     * The note each string is tuned to, lowest string first
     */
    val strings: List<String> get() = notes.split(' ')

    companion object {
        /**
         * The tuning with this name (`DropD`) or these [notes] (`D A D G B E`)
         *
         * @throws IllegalArgumentException if there's no such tuning
         */
        fun fromString(tuning: String): TabTuning =
            fromStringOrNull(tuning) ?: throw IllegalArgumentException("Invalid tuning string: $tuning")

        /**
         * Like [fromString], but null for a tuning that isn't one of these (a ukulele or bass tuning, Drop C, …), as
         * tabs from other sources can have. The form then asks for a tuning instead of failing to open.
         */
        fun fromStringOrNull(tuning: String): TabTuning? =
            entries.firstOrNull { it.name == tuning || it.notes == tuning }
    }
}
