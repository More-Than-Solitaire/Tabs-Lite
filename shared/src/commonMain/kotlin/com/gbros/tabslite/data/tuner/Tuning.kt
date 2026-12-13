package com.gbros.tabslite.data.tuner

import kotlinx.serialization.Serializable

/**
 * An instrument the tuner has tunings for. Saved custom tunings hold its name, so entries can't be renamed.
 */
enum class TunerInstrument(val isPlus: Boolean) {
    Guitar(isPlus = false),
    Guitar12(isPlus = false),
    Guitar7(isPlus = true),
    BaritoneGuitar(isPlus = true),
    Bass(isPlus = false),
    Bass5(isPlus = false),
    Ukulele(isPlus = false),
    Banjo(isPlus = false),
    TenorBanjo(isPlus = false),
    Mandolin(isPlus = true),
    Violin(isPlus = true),
    Viola(isPlus = true),
    Cello(isPlus = true);

    companion object {
        fun fromName(name: String?): TunerInstrument? = entries.firstOrNull { it.name == name }
    }
}

/**
 * A set of target notes for an instrument's strings
 *
 * @param id Stable identifier, stored in preferences to remember the selected tuning
 * @param strings The MIDI note of each string, in the order they're shown (lowest string first)
 * @param isPlus Whether this tuning needs Tabs Lite Pro (custom tunings always do)
 * @param name The name of a built-in tuning
 * @param customName The name of a user-created tuning; null for built-in tunings
 */
data class Tuning(
    val id: String,
    val instrument: TunerInstrument,
    val strings: List<Int>,
    val isPlus: Boolean,
    val name: TuningName? = null,
    val customName: String? = null,
) {
    val isCustom: Boolean get() = customName != null

    /**
     * Whether this tuning can be used without Pro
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
 * What the tuner compares the detected pitch against. The setting holds its name, so entries can't be renamed.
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
