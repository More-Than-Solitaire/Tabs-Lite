package com.gbros.tabslite.data.tuner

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
        fun fromName(name: String?): TunerInstrument? = entries.firstOrNull { it.name == name }
    }
}

/**
 * [id] is stable, stored in preferences to remember the selected tuning. [strings] are MIDI notes in the order they're
 * shown. Custom tunings always need Pro; [customName] is null for built-in tunings.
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

    fun isAvailable(isPlus: Boolean): Boolean = isPlus || (!this.isPlus && !instrument.isPlus)

    fun toStored(): StoredCustomTuning = StoredCustomTuning(id = id, instrument = instrument.name, name = customName ?: "", strings = strings)
}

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

/** The setting holds its name, so entries can't be renamed. */
enum class TunerMode {
    Auto,
    Manual,
    Chromatic;

    companion object {
        fun fromName(name: String?): TunerMode = entries.firstOrNull { it.name == name } ?: Auto
    }
}
