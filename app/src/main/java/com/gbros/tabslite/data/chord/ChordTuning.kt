package com.gbros.tabslite.data.chord

import androidx.annotation.StringRes
import com.gbros.tabslite.R

/**
 * A tuning chord shapes are available in, for one [Instrument]
 *
 * @param notes The open strings from the lowest-numbered course on the left (`E A D G B E`), which
 * is also the tuning's collection under `chordVariations/{instrument}` in Firestore
 * @param isPlus Whether showing chords in this tuning needs Tabs Lite Pro
 * @param nameRes The tuning's name, if it has one people know it by
 */
data class ChordTuning(
    val instrument: Instrument,
    val notes: String,
    val isPlus: Boolean,
    @param:StringRes val nameRes: Int? = null,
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
         * collections under `chordVariations`.
         */
        private val ALL: Map<Instrument, List<ChordTuning>> = mapOf(
            Instrument.Guitar to listOf(
                ChordTuning(Instrument.Guitar, "E A D G B E", isPlus = false, R.string.tuner_tuning_standard),
                ChordTuning(Instrument.Guitar, "D A D G B E", isPlus = true, R.string.tuner_tuning_drop_d),
                ChordTuning(Instrument.Guitar, "Eb Ab Db Gb Bb Eb", isPlus = true, R.string.tuner_tuning_half_step_down),
                ChordTuning(Instrument.Guitar, "D A D G A D", isPlus = true, R.string.tuner_tuning_dadgad),
                ChordTuning(Instrument.Guitar, "D A D F# A D", isPlus = true, R.string.tuner_tuning_open_d),
                ChordTuning(Instrument.Guitar, "D G D G B D", isPlus = true, R.string.tuner_tuning_open_g),
                ChordTuning(Instrument.Guitar, "E B E G# B E", isPlus = true, R.string.tuner_tuning_open_e),
                ChordTuning(Instrument.Guitar, "C G C F A D", isPlus = true, R.string.tuner_tuning_drop_c),
                ChordTuning(Instrument.Guitar, "C# F# B E G# C#", isPlus = true, R.string.tuner_tuning_c_sharp_standard),
                ChordTuning(Instrument.Guitar, "C F Bb Eb G C", isPlus = true, R.string.tuner_tuning_c_standard),
                ChordTuning(Instrument.Guitar, "B E A D F# B", isPlus = true, R.string.tuner_tuning_b_standard),
                ChordTuning(Instrument.Guitar, "B F# B E G# C#", isPlus = true, R.string.tuner_tuning_drop_b),
                ChordTuning(Instrument.Guitar, "Bb F Bb Eb G C", isPlus = true, R.string.tuner_tuning_drop_b_flat),
            ),
            Instrument.SevenStringGuitar to listOf(
                ChordTuning(Instrument.SevenStringGuitar, "B E A D G B E", isPlus = false, R.string.tuner_tuning_standard),
                ChordTuning(Instrument.SevenStringGuitar, "A E A D G B E", isPlus = true, R.string.tuner_tuning_drop_a),
                ChordTuning(Instrument.SevenStringGuitar, "A D G C F A D", isPlus = true, R.string.tuner_tuning_full_step_down),
                ChordTuning(Instrument.SevenStringGuitar, "C E A D G B E", isPlus = true, R.string.tuner_tuning_low_c),
                ChordTuning(Instrument.SevenStringGuitar, "D G B D G B D", isPlus = true, R.string.tuner_tuning_russian_open_g),
            ),
            Instrument.Ukulele to listOf(
                ChordTuning(Instrument.Ukulele, "G C E A", isPlus = false, R.string.tuner_tuning_standard),
                ChordTuning(Instrument.Ukulele, "D G B E", isPlus = true, R.string.tuner_tuning_baritone),
            ),
            Instrument.Banjo to listOf(
                ChordTuning(Instrument.Banjo, "G D G B D", isPlus = false, R.string.tuner_tuning_open_g),
            ),
            Instrument.TenorBanjo to listOf(
                ChordTuning(Instrument.TenorBanjo, "C G D A", isPlus = false, R.string.tuner_tuning_standard),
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
