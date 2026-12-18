package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.Instrument

/**
 * The tunings a tab can be written for. A tab's [TabType] decides which it can have ([forType]); the backend's
 * rules check the same (`tuningFitsType` in its `firestore.rules`).
 *
 * @param notes The note each string is tuned to, lowest string first. This is what's stored and sent for a tab's
 * tuning. Not URL safe (some contain `#`).
 * @param instrument The instrument it's a tuning of
 */
enum class TabTuning(val notes: String, val instrument: Instrument = Instrument.Guitar) {
    Standard("E A D G B E"),
    DropD("D A D G B E"),
    Celtic("D A D G A D"),
    OpenG("D G D G B D"),
    OpenD("D A D F# A D"),
    HalfStepDown("D# G# C# F# A# D#"),
    DoubleDropD("D A D G B D"),
    OpenC("C G C G C E"),

    BassStandard("E A D G", Instrument.Bass),
    BassDropD("D A D G", Instrument.Bass),
    BassHalfStepDown("Eb Ab Db Gb", Instrument.Bass),
    BassDropC("C G C F", Instrument.Bass),

    /** Only for existing Ukulele Chords tabs, since new tabs can't have that type */
    UkuleleStandard("G C E A", Instrument.Ukulele),
    UkuleleBaritone("D G B E", Instrument.Ukulele),
    ;

    override fun toString(): String = notes

    /**
     * The note each string is tuned to, lowest string first
     */
    val strings: List<String> get() = notes.split(' ')

    companion object {
        /**
         * What's stored and sent as the tuning of a tab with none: a drum tab
         */
        const val NO_TUNING = ""

        /**
         * The tunings a tab of [type] can have, the standard one first; none for drums
         */
        fun forType(type: TabType): List<TabTuning> {
            val instrument = type.tuningInstrument ?: return emptyList()
            return entries.filter { it.instrument == instrument }
        }

        /**
         * The tuning with this name (`DropD`) or these [notes] (`D A D G B E`)
         *
         * @throws IllegalArgumentException if there's no such tuning
         */
        fun fromString(tuning: String): TabTuning =
            fromStringOrNull(tuning) ?: throw IllegalArgumentException("Invalid tuning string: $tuning")

        /**
         * Like [fromString], but null for a tuning that isn't one of these (Drop C, a 5-string bass, …), as
         * tabs from other sources can have. The form then asks for a tuning instead of failing to open.
         */
        fun fromStringOrNull(tuning: String): TabTuning? =
            entries.firstOrNull { it.name == tuning || it.notes == tuning }
    }
}

/**
 * The instrument whose tunings a tab of this type is written in; null for drums, which have none
 */
val TabType.tuningInstrument: Instrument?
    get() = when (this) {
        TabType.Chords, TabType.Tabs -> Instrument.Guitar
        TabType.Bass -> Instrument.Bass
        TabType.Ukulele -> Instrument.Ukulele
        TabType.Drums -> null
    }
