package com.gbros.tabslite.data.tuner

import com.gbros.tabslite.data.ProFeature
import kotlinx.serialization.Serializable

/** Saved custom tunings hold its name, so entries can't be renamed. */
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
        /** The instrument named [name], or null if there's none */
        fun fromName(name: String?): TunerInstrument? = entries.firstOrNull { it.name == name }
    }
}

/**
 * [id] is stable, stored in preferences to remember the selected tuning. [strings] are MIDI notes in the order they're
 * shown. Custom tunings always need Pro; [customName] is null for built-in tunings.
 */
data class Tuning(
    /** The tuning's ID, which doesn't change */
    val id: String,
    /** The instrument it's for */
    val instrument: TunerInstrument,
    /** The MIDI note of each string, in the order they're shown */
    val strings: List<Int>,
    /** Whether this tuning needs Tabs Lite Pro, apart from whether its [instrument] does */
    val isPlus: Boolean,
    /** The name of a built-in tuning */
    val name: TuningName? = null,
    /** The name the user gave a custom tuning; null for built-in tunings */
    val customName: String? = null,
) {
    /** Whether the user made this tuning */
    val isCustom: Boolean get() = customName != null

    /** Whether this tuning can be used, [isPlus] being whether the user has Pro */
    fun isAvailable(isPlus: Boolean): Boolean = isPlus || (!this.isPlus && !instrument.isPlus)

    /** The Pro feature that using this tuning is, or null if it needs none */
    val proFeature: ProFeature? get() = if (isAvailable(isPlus = false)) null else if (isCustom) ProFeature.CustomTuning else ProFeature.TunerTuning

    /** This tuning as a custom tuning is saved */
    fun toStored(): StoredCustomTuning = StoredCustomTuning(id = id, instrument = instrument.name, name = customName ?: "", strings = strings)

    companion object {
        /** The MIDI notes a string of a custom tuning can have, from A0 to E6 */
        val CUSTOM_STRING_NOTES: IntRange = 21..88
        /** The most strings a custom tuning can have, as a 12-string guitar's */
        const val MAX_CUSTOM_STRINGS: Int = 12
        /** The longest name a custom tuning can have */
        const val MAX_CUSTOM_NAME_LENGTH: Int = 40
    }
}

/** How a user-made tuning is saved, in a JSON list in the [com.gbros.tabslite.data.Preference] table */
@Serializable
data class StoredCustomTuning(
    /** The tuning's ID */
    val id: String,
    /** The name of its [TunerInstrument] */
    val instrument: String,
    /** The name the user gave it */
    val name: String,
    /** The MIDI note of each string, in the order they're shown */
    val strings: List<Int>,
) {
    /** The saved tuning, or null if its instrument is unknown or it has no strings */
    fun toTuning(): Tuning? {
        val instrument = TunerInstrument.fromName(instrument) ?: return null
        if (strings.isEmpty()) return null
        return Tuning(id = id, instrument = instrument, strings = strings, isPlus = true, customName = name)
    }
}

/** The setting holds its name, so entries can't be renamed. */
enum class TunerMode {
    Auto,
    Manual,
    Chromatic;

    companion object {
        /** The mode named [name], or [Auto] if there's none */
        fun fromName(name: String?): TunerMode = entries.firstOrNull { it.name == name } ?: Auto
    }
}
