package com.gbros.tabslite.data.tuner

import androidx.annotation.StringRes
import com.gbros.tabslite.R
import kotlinx.serialization.Serializable

/**
 * An instrument the tuner has tunings for
 */
enum class TunerInstrument(@param:StringRes val nameRes: Int, val isPlus: Boolean) {
    Guitar(R.string.tuner_instrument_guitar, isPlus = false),
    Guitar12(R.string.tuner_instrument_guitar_12, isPlus = false),
    Guitar7(R.string.tuner_instrument_guitar_7, isPlus = true),
    Bass(R.string.tuner_instrument_bass, isPlus = false),
    Bass5(R.string.tuner_instrument_bass_5, isPlus = false),
    Ukulele(R.string.tuner_instrument_ukulele, isPlus = false),
    Banjo(R.string.tuner_instrument_banjo, isPlus = false),
    TenorBanjo(R.string.tuner_instrument_tenor_banjo, isPlus = false),
    Mandolin(R.string.tuner_instrument_mandolin, isPlus = true),
    Violin(R.string.tuner_instrument_violin, isPlus = true),
    Viola(R.string.tuner_instrument_viola, isPlus = true),
    Cello(R.string.tuner_instrument_cello, isPlus = true);

    companion object {
        fun fromName(name: String?): TunerInstrument? = entries.firstOrNull { it.name == name }
    }
}

/**
 * A set of target notes for an instrument's strings
 *
 * @param id Stable identifier, stored in preferences to remember the selected tuning
 * @param strings The MIDI note of each string, in the order they're shown (lowest string first)
 * @param isPlus Whether this tuning needs Tabs Lite Plus (custom tunings always do)
 * @param nameRes The name of a built-in tuning
 * @param customName The name of a user-created tuning; null for built-in tunings
 */
data class Tuning(
    val id: String,
    val instrument: TunerInstrument,
    val strings: List<Int>,
    val isPlus: Boolean,
    @param:StringRes val nameRes: Int = 0,
    val customName: String? = null,
) {
    val isCustom: Boolean get() = customName != null

    /**
     * Whether this tuning can be used without Plus
     */
    fun isAvailable(isPlus: Boolean): Boolean = isPlus || (!this.isPlus && !instrument.isPlus)

    fun toStored(): StoredCustomTuning = StoredCustomTuning(id = id, instrument = instrument.name, name = customName ?: "", strings = strings)
}

/**
 * How a user-created tuning is saved in the [com.gbros.tabslite.data.Preference] table (as a JSON list)
 */
@Serializable
data class StoredCustomTuning(
    val id: String,
    val instrument: String,
    val name: String,
    val strings: List<Int>,
) {
    fun toTuning(): Tuning? {
        val instrument = TunerInstrument.fromName(instrument) ?: return null
        if (strings.isEmpty()) return null
        return Tuning(id = id, instrument = instrument, strings = strings, isPlus = true, customName = name)
    }
}

/**
 * What the tuner compares the detected pitch against
 */
enum class TunerMode {
    /**
     * Find the closest string in the selected tuning
     */
    Auto,

    /**
     * Compare against the string the user picked
     */
    Manual,

    /**
     * Compare against the closest note, ignoring the tuning
     */
    Chromatic;

    companion object {
        fun fromName(name: String?): TunerMode = entries.firstOrNull { it.name == name } ?: Auto
    }
}
