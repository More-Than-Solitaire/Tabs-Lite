package com.gbros.tabslite.data.chord

import com.gbros.tabslite.data.tuner.TuningName

/**
 * A tuning chord shapes are available in, for one [Instrument]
 *
 * @param notes The open strings from the lowest-numbered course on the left (`E A D G B E`), which
 * is also the tuning's collection under `chordVariations/{instrument}` in Firestore
 * @param isPlus Whether showing chords in this tuning needs Tabs Lite Pro
 * @param name The tuning's name, if it has one people know it by
 */
data class ChordTuning(
    val instrument: Instrument,
    val notes: String,
    val isPlus: Boolean,
    val name: TuningName? = null,
) {
    /**
     * The open strings' note names, string 1 (the highest course) first, matching the chord data
     */
    val stringNames: List<String> get() = notes.split(' ').reversed()

    /**
     * The labels under a chord diagram's strings, string 1 first: [stringNames], with the highest
     * string in lowercase when its note name is also another string's (`e` on guitar, the 5-string
     * banjo's short `g`)
     */
    val stringLabels: List<String> get() = stringLabels(instrument, notes)

    /**
     * Whether someone can show chords in this tuning
     */
    fun isAvailable(isPlus: Boolean): Boolean = isPlus || (!this.isPlus && !instrument.isPlus)

    companion object {
        /**
         * Every tuning, by instrument. Each instrument's standard tuning is first and the only free
         * one. Firestore subcollections can't be listed from the app, so these must match the
         * collections under `chordVariations`, which the backend makes from its
         * `functions/src/chords/instruments.ts`. The iOS app's stand-in in
         * `ios/SharedStubs/ChordModels.swift` lists them too.
         */
        private val ALL: Map<Instrument, List<ChordTuning>> = mapOf(
            Instrument.Guitar to listOf(
                ChordTuning(Instrument.Guitar, "E A D G B E", isPlus = false, TuningName.Standard),
                ChordTuning(Instrument.Guitar, "D A D G B E", isPlus = true, TuningName.DropD),
                ChordTuning(Instrument.Guitar, "Eb Ab Db Gb Bb Eb", isPlus = true, TuningName.HalfStepDown),
                ChordTuning(Instrument.Guitar, "D A D G A D", isPlus = true, TuningName.Dadgad),
                ChordTuning(Instrument.Guitar, "D A D F# A D", isPlus = true, TuningName.OpenD),
                ChordTuning(Instrument.Guitar, "D G D G B D", isPlus = true, TuningName.OpenG),
                ChordTuning(Instrument.Guitar, "E B E G# B E", isPlus = true, TuningName.OpenE),
                ChordTuning(Instrument.Guitar, "C G C F A D", isPlus = true, TuningName.DropC),
                ChordTuning(Instrument.Guitar, "C# F# B E G# C#", isPlus = true, TuningName.CSharpStandard),
                ChordTuning(Instrument.Guitar, "C F Bb Eb G C", isPlus = true, TuningName.CStandard),
                ChordTuning(Instrument.Guitar, "B E A D F# B", isPlus = true, TuningName.BStandard),
                ChordTuning(Instrument.Guitar, "B F# B E G# C#", isPlus = true, TuningName.DropB),
                ChordTuning(Instrument.Guitar, "Bb F Bb Eb G C", isPlus = true, TuningName.DropBFlat),
            ),
            Instrument.SevenStringGuitar to listOf(
                ChordTuning(Instrument.SevenStringGuitar, "B E A D G B E", isPlus = false, TuningName.Standard),
                ChordTuning(Instrument.SevenStringGuitar, "A E A D G B E", isPlus = true, TuningName.DropA),
                ChordTuning(Instrument.SevenStringGuitar, "A D G C F A D", isPlus = true, TuningName.FullStepDown),
                ChordTuning(Instrument.SevenStringGuitar, "C E A D G B E", isPlus = true, TuningName.LowC),
                ChordTuning(Instrument.SevenStringGuitar, "D G B D G B D", isPlus = true, TuningName.RussianOpenG),
            ),
            Instrument.Bass to listOf(
                ChordTuning(Instrument.Bass, "E A D G", isPlus = false, TuningName.Standard),
                ChordTuning(Instrument.Bass, "D A D G", isPlus = true, TuningName.DropD),
                ChordTuning(Instrument.Bass, "Eb Ab Db Gb", isPlus = true, TuningName.HalfStepDown),
                ChordTuning(Instrument.Bass, "C G C F", isPlus = true, TuningName.DropC),
            ),
            Instrument.Ukulele to listOf(
                ChordTuning(Instrument.Ukulele, "G C E A", isPlus = false, TuningName.Standard),
                ChordTuning(Instrument.Ukulele, "D G B E", isPlus = true, TuningName.Baritone),
            ),
            Instrument.Banjo to listOf(
                ChordTuning(Instrument.Banjo, "G D G B D", isPlus = false, TuningName.OpenG),
            ),
            Instrument.TenorBanjo to listOf(
                ChordTuning(Instrument.TenorBanjo, "C G D A", isPlus = false, TuningName.Standard),
            ),
        )

        /**
         * The tunings chords can be shown in for [instrument], standard first; empty for an
         * instrument whose chords aren't fretted (piano)
         */
        fun forInstrument(instrument: Instrument): List<ChordTuning> = ALL[instrument].orEmpty()

        /**
         * [instrument]'s standard tuning, or null for an instrument without strings
         */
        fun standard(instrument: Instrument): ChordTuning? = forInstrument(instrument).firstOrNull()

        /**
         * The tuning of [instrument] with these [notes], or its standard tuning if there's none
         */
        fun find(instrument: Instrument, notes: String?): ChordTuning? =
            forInstrument(instrument).firstOrNull { it.notes == notes } ?: standard(instrument)

        /**
         * See [ChordTuning.stringLabels]. Takes the tuning's [notes] so stored shapes, which keep
         * only those, can be labelled too.
         */
        fun stringLabels(instrument: Instrument, notes: String): List<String> {
            val names = notes.split(' ').reversed().toMutableList()
            // the 5-string banjo's short 5th string is its highest; on the others it's string 1
            val highest = if (instrument == Instrument.Banjo) names.lastIndex else 0
            if (names.indices.any { it != highest && names[it] == names[highest] }) {
                names[highest] = names[highest].lowercase()
            }
            return names
        }
    }
}
