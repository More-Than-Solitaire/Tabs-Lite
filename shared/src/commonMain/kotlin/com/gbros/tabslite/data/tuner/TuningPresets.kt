package com.gbros.tabslite.data.tuner

/**
 * The built-in tunings for each [TunerInstrument]. Strings are MIDI note numbers, lowest string
 * first (E2 = 40, A4 = 69).
 */
object TuningPresets {
    val GUITAR_STANDARD = Tuning("guitar_standard", TunerInstrument.Guitar, listOf(40, 45, 50, 55, 59, 64), isPlus = false, name = TuningName.Standard)

    val all: List<Tuning> = listOf(
        // 6-string guitar
        GUITAR_STANDARD,
        Tuning("guitar_drop_d", TunerInstrument.Guitar, listOf(38, 45, 50, 55, 59, 64), isPlus = false, name = TuningName.DropD),
        Tuning("guitar_half_step_down", TunerInstrument.Guitar, listOf(39, 44, 49, 54, 58, 63), isPlus = true, name = TuningName.HalfStepDown),
        Tuning("guitar_full_step_down", TunerInstrument.Guitar, listOf(38, 43, 48, 53, 57, 62), isPlus = true, name = TuningName.FullStepDown),
        Tuning("guitar_drop_c", TunerInstrument.Guitar, listOf(36, 43, 48, 53, 57, 62), isPlus = true, name = TuningName.DropC),
        Tuning("guitar_dadgad", TunerInstrument.Guitar, listOf(38, 45, 50, 55, 57, 62), isPlus = true, name = TuningName.Dadgad),
        Tuning("guitar_open_g", TunerInstrument.Guitar, listOf(38, 43, 50, 55, 59, 62), isPlus = true, name = TuningName.OpenG),
        Tuning("guitar_open_d", TunerInstrument.Guitar, listOf(38, 45, 50, 54, 57, 62), isPlus = true, name = TuningName.OpenD),
        Tuning("guitar_open_e", TunerInstrument.Guitar, listOf(40, 47, 52, 56, 59, 64), isPlus = true, name = TuningName.OpenE),

        // 12-string guitar: the four lowest courses are octave pairs, the top two are unison pairs
        Tuning("guitar12_standard", TunerInstrument.Guitar12, listOf(40, 52, 45, 57, 50, 62, 55, 67, 59, 59, 64, 64), isPlus = false, name = TuningName.Standard),
        Tuning("guitar12_drop_d", TunerInstrument.Guitar12, listOf(38, 50, 45, 57, 50, 62, 55, 67, 59, 59, 64, 64), isPlus = false, name = TuningName.DropD),

        // 7-string guitar
        Tuning("guitar7_standard", TunerInstrument.Guitar7, listOf(35, 40, 45, 50, 55, 59, 64), isPlus = true, name = TuningName.Standard),
        Tuning("guitar7_drop_a", TunerInstrument.Guitar7, listOf(33, 40, 45, 50, 55, 59, 64), isPlus = true, name = TuningName.DropA),

        // Baritone guitar: a 6-string with a longer scale, tuned a fourth (B), fifth (A) or major third (C) below standard
        Tuning("baritone_b_standard", TunerInstrument.BaritoneGuitar, listOf(35, 40, 45, 50, 54, 59), isPlus = true, name = TuningName.BStandard),
        Tuning("baritone_a_standard", TunerInstrument.BaritoneGuitar, listOf(33, 38, 43, 48, 52, 57), isPlus = true, name = TuningName.AStandard),
        Tuning("baritone_c_standard", TunerInstrument.BaritoneGuitar, listOf(36, 41, 46, 51, 55, 60), isPlus = true, name = TuningName.CStandard),

        // 4-string bass
        Tuning("bass_standard", TunerInstrument.Bass, listOf(28, 33, 38, 43), isPlus = false, name = TuningName.Standard),
        Tuning("bass_drop_d", TunerInstrument.Bass, listOf(26, 33, 38, 43), isPlus = false, name = TuningName.DropD),
        Tuning("bass_half_step_down", TunerInstrument.Bass, listOf(27, 32, 37, 42), isPlus = true, name = TuningName.HalfStepDown),
        Tuning("bass_drop_c", TunerInstrument.Bass, listOf(24, 31, 36, 41), isPlus = true, name = TuningName.DropC),

        // 5-string bass
        Tuning("bass5_standard", TunerInstrument.Bass5, listOf(23, 28, 33, 38, 43), isPlus = false, name = TuningName.Standard),

        // Ukulele (standard is re-entrant: the G string is above middle C)
        Tuning("ukulele_standard", TunerInstrument.Ukulele, listOf(67, 60, 64, 69), isPlus = false, name = TuningName.Standard),
        Tuning("ukulele_low_g", TunerInstrument.Ukulele, listOf(55, 60, 64, 69), isPlus = true, name = TuningName.LowG),
        Tuning("ukulele_baritone", TunerInstrument.Ukulele, listOf(50, 55, 59, 64), isPlus = true, name = TuningName.Baritone),

        // 5-string banjo (the short fifth string is first)
        Tuning("banjo_open_g", TunerInstrument.Banjo, listOf(67, 50, 55, 59, 62), isPlus = false, name = TuningName.OpenG),
        Tuning("banjo_double_c", TunerInstrument.Banjo, listOf(67, 48, 55, 60, 62), isPlus = true, name = TuningName.DoubleC),

        // Tenor banjo
        Tuning("tenor_banjo_standard", TunerInstrument.TenorBanjo, listOf(48, 55, 62, 69), isPlus = false, name = TuningName.Standard),

        // Pro instruments
        Tuning("mandolin_standard", TunerInstrument.Mandolin, listOf(55, 62, 69, 76), isPlus = true, name = TuningName.Standard),
        Tuning("violin_standard", TunerInstrument.Violin, listOf(55, 62, 69, 76), isPlus = true, name = TuningName.Standard),
        Tuning("viola_standard", TunerInstrument.Viola, listOf(48, 55, 62, 69), isPlus = true, name = TuningName.Standard),
        Tuning("cello_standard", TunerInstrument.Cello, listOf(36, 43, 50, 57), isPlus = true, name = TuningName.Standard),
    )

    /**
     * The built-in tunings for an instrument. The first one is that instrument's standard tuning.
     */
    fun forInstrument(instrument: TunerInstrument): List<Tuning> = all.filter { it.instrument == instrument }

    fun byId(id: String?): Tuning? = all.firstOrNull { it.id == id }

    /**
     * The tuning the tuner uses: the saved one (built-in or custom) if the user can use it, or
     * its [freeFallback]
     */
    fun current(savedId: String?, customTunings: List<Tuning>, isPlus: Boolean): Tuning {
        val saved = byId(savedId) ?: customTunings.firstOrNull { it.id == savedId } ?: GUITAR_STANDARD
        return if (saved.isAvailable(isPlus)) saved else freeFallback(saved)
    }

    /**
     * The tuning to use when [selected] needs Pro but the user doesn't have it: the standard
     * tuning for the same instrument, or 6-string guitar standard if the instrument needs Pro
     */
    fun freeFallback(selected: Tuning): Tuning {
        if (selected.instrument.isPlus) return GUITAR_STANDARD
        return forInstrument(selected.instrument).firstOrNull { !it.isPlus } ?: GUITAR_STANDARD
    }
}
