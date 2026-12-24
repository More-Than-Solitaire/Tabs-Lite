package com.gbros.tabslite.ui.common

import androidx.annotation.StringRes
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.TuningName

/** The string resource for this chord instrument's name */
@get:StringRes
val Instrument.nameRes: Int
    get() = when (this) {
        Instrument.Guitar -> R.string.instrument_title_guitar
        Instrument.SevenStringGuitar -> R.string.instrument_title_guitar_7
        Instrument.Bass -> R.string.instrument_title_bass
        Instrument.Ukulele -> R.string.instrument_title_ukulele
        Instrument.Banjo -> R.string.instrument_title_banjo
        Instrument.TenorBanjo -> R.string.instrument_title_tenor_banjo
        Instrument.Piano -> R.string.instrument_title_piano
    }

/** The string resource for the name of this instrument in the tuner */
@get:StringRes
val TunerInstrument.nameRes: Int
    get() = when (this) {
        TunerInstrument.Guitar -> R.string.tuner_instrument_guitar
        TunerInstrument.Guitar12 -> R.string.tuner_instrument_guitar_12
        TunerInstrument.Guitar7 -> R.string.tuner_instrument_guitar_7
        TunerInstrument.BaritoneGuitar -> R.string.tuner_instrument_baritone_guitar
        TunerInstrument.Bass -> R.string.tuner_instrument_bass
        TunerInstrument.Bass5 -> R.string.tuner_instrument_bass_5
        TunerInstrument.Ukulele -> R.string.tuner_instrument_ukulele
        TunerInstrument.Banjo -> R.string.tuner_instrument_banjo
        TunerInstrument.TenorBanjo -> R.string.tuner_instrument_tenor_banjo
        TunerInstrument.Mandolin -> R.string.tuner_instrument_mandolin
        TunerInstrument.Violin -> R.string.tuner_instrument_violin
        TunerInstrument.Viola -> R.string.tuner_instrument_viola
        TunerInstrument.Cello -> R.string.tuner_instrument_cello
    }

/** The string resource for this built-in tuning's name */
@get:StringRes
val TuningName.nameRes: Int
    get() = when (this) {
        TuningName.AStandard -> R.string.tuner_tuning_a_standard
        TuningName.BStandard -> R.string.tuner_tuning_b_standard
        TuningName.Baritone -> R.string.tuner_tuning_baritone
        TuningName.CSharpStandard -> R.string.tuner_tuning_c_sharp_standard
        TuningName.CStandard -> R.string.tuner_tuning_c_standard
        TuningName.Dadgad -> R.string.tuner_tuning_dadgad
        TuningName.DoubleC -> R.string.tuner_tuning_double_c
        TuningName.DoubleD -> R.string.tuner_tuning_double_d
        TuningName.DoubleDropD -> R.string.tuning_double_drop_d
        TuningName.DropA -> R.string.tuner_tuning_drop_a
        TuningName.DropB -> R.string.tuner_tuning_drop_b
        TuningName.DropBFlat -> R.string.tuner_tuning_drop_b_flat
        TuningName.DropC -> R.string.tuner_tuning_drop_c
        TuningName.DropD -> R.string.tuner_tuning_drop_d
        TuningName.FullStepDown -> R.string.tuner_tuning_full_step_down
        TuningName.HalfStepDown -> R.string.tuner_tuning_half_step_down
        TuningName.Irish -> R.string.tuner_tuning_irish
        TuningName.LowC -> R.string.tuner_tuning_low_c
        TuningName.LowG -> R.string.tuner_tuning_low_g
        TuningName.OpenD -> R.string.tuner_tuning_open_d
        TuningName.OpenC -> R.string.tuning_open_c
        TuningName.OpenE -> R.string.tuner_tuning_open_e
        TuningName.OpenG -> R.string.tuner_tuning_open_g
        TuningName.RussianOpenG -> R.string.tuner_tuning_russian_open_g
        TuningName.Sawmill -> R.string.tuner_tuning_sawmill
        TuningName.Standard -> R.string.tuner_tuning_standard
    }
