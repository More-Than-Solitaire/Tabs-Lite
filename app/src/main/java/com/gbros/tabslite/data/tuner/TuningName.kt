package com.gbros.tabslite.data.tuner

/**
 * The name of a built-in tuning, for the tuner's [Tuning]s and chord diagrams'
 * [com.gbros.tabslite.data.chord.ChordTuning]s. The UI turns it into text.
 *
 * @param key The name of the tuning's Android string resource, for platforms that look the text up by name
 */
enum class TuningName(val key: String) {
    BStandard("tuner_tuning_b_standard"),
    Baritone("tuner_tuning_baritone"),
    BaritoneA("tuner_tuning_baritone_a"),
    BaritoneB("tuner_tuning_baritone_b"),
    BaritoneC("tuner_tuning_baritone_c"),
    CSharpStandard("tuner_tuning_c_sharp_standard"),
    CStandard("tuner_tuning_c_standard"),
    Dadgad("tuner_tuning_dadgad"),
    DoubleC("tuner_tuning_double_c"),
    DropA("tuner_tuning_drop_a"),
    DropB("tuner_tuning_drop_b"),
    DropBFlat("tuner_tuning_drop_b_flat"),
    DropC("tuner_tuning_drop_c"),
    DropD("tuner_tuning_drop_d"),
    FullStepDown("tuner_tuning_full_step_down"),
    HalfStepDown("tuner_tuning_half_step_down"),
    LowC("tuner_tuning_low_c"),
    LowG("tuner_tuning_low_g"),
    OpenD("tuner_tuning_open_d"),
    OpenE("tuner_tuning_open_e"),
    OpenG("tuner_tuning_open_g"),
    RussianOpenG("tuner_tuning_russian_open_g"),
    Standard("tuner_tuning_standard"),
}
