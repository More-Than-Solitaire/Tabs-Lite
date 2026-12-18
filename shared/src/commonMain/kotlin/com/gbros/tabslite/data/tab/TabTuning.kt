package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.chord.Instrument

/**
 * [notes] (lowest string first) is what's stored and sent for a tab's tuning. Not URL safe (some contain `#`). Each
 * instrument's are the tunings it has chord shapes in ([com.gbros.tabslite.data.chord.ChordTuning]), as the backend's rules require.
 */
enum class TabTuning(val notes: String, val instrument: Instrument = Instrument.Guitar) {
    Standard("E A D G B E"),
    DropD("D A D G B E"),
    Celtic("D A D G A D"),
    OpenG("D G D G B D"),
    OpenD("D A D F# A D"),
    HalfStepDown("Eb Ab Db Gb Bb Eb"),
    DoubleDropD("D A D G B D"),
    OpenC("C G C G C E"),
    OpenE("E B E G# B E"),
    DropC("C G C F A D"),
    CSharpStandard("C# F# B E G# C#"),
    CStandard("C F Bb Eb G C"),
    BStandard("B E A D F# B"),
    DropB("B F# B E G# C#"),
    DropBFlat("Bb F Bb Eb G C"),

    BassStandard("E A D G", Instrument.Bass),
    BassDropD("D A D G", Instrument.Bass),
    BassHalfStepDown("Eb Ab Db Gb", Instrument.Bass),
    BassDropC("C G C F", Instrument.Bass),

    /** Only for existing Ukulele Chords tabs, since new tabs can't have that type */
    UkuleleStandard("G C E A", Instrument.Ukulele),
    UkuleleBaritone("D G B E", Instrument.Ukulele),
    ;

    override fun toString(): String = notes

    /** The note each string is tuned to, lowest string first */
    val strings: List<String> get() = notes.split(' ')

    companion object {
        /** What's stored and sent as the tuning of a drum tab, which has none */
        const val NO_TUNING = ""

        /** The tunings a tab of [type] can have, the standard one first; empty for drums */
        fun forType(type: TabType): List<TabTuning> {
            val instrument = type.tuningInstrument ?: return emptyList()
            return entries.filter { it.instrument == instrument }
        }

        /** @throws IllegalArgumentException if there's no such tuning */
        fun fromString(tuning: String): TabTuning =
            fromStringOrNull(tuning) ?: throw IllegalArgumentException("Invalid tuning string: $tuning")

        /**
         * Null for a tuning that isn't one of these (Drop C, a 5-string bass, …), as tabs from other sources
         * can have. The form then asks for a tuning instead of failing to open.
         */
        fun fromStringOrNull(tuning: String): TabTuning? =
            entries.firstOrNull { it.name == tuning || it.notes == tuning } ?: HalfStepDown.takeIf { tuning == HALF_STEP_DOWN_SHARPS }

        /** How older app versions wrote [HalfStepDown], which the rules refuse; tabs saved before then may have it */
        private const val HALF_STEP_DOWN_SHARPS = "D# G# C# F# A# D#"
    }
}

/** The instrument whose tunings a tab of this type is written in; null for drums, which have none */
val TabType.tuningInstrument: Instrument?
    get() = when (this) {
        TabType.Chords, TabType.Tabs -> Instrument.Guitar
        TabType.Bass -> Instrument.Bass
        TabType.Ukulele -> Instrument.Ukulele
        TabType.Drums -> null
    }
