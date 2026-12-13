package com.gbros.tabslite.ui.tuner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/**
 * What the tuning picker shows
 */
data class TuningPickerUiState(
    /**
     * The tuning the tuner is using
     */
    val selected: Tuning = TuningPresets.GUITAR_STANDARD,
    val customTunings: List<Tuning> = emptyList(),

    /**
     * The instrument whose tunings are shown, or null to show the list of instruments
     */
    val instrument: TunerInstrument? = null,

    val useFlats: Boolean = Settings().useFlats,
    val notation: ChordNotation = Settings().chordNotation,
    val isPlus: Boolean = false,
    /**
     * Whether Pro features are shown at all. Without Pro in this edition, the Pro tunings, custom
     * tunings and A4 pitch are hidden rather than locked.
     */
    val proAvailable: Boolean = true,
) {
    /**
     * Whether [instrument] is listed: Pro instruments are left out without Pro in this edition
     */
    fun shows(instrument: TunerInstrument): Boolean = proAvailable || !instrument.isPlus

    /**
     * Whether [tuning] is listed: Pro and custom tunings are left out without Pro in this edition
     */
    fun shows(tuning: Tuning): Boolean = proAvailable || tuning.isAvailable(isPlus)

    /**
     * Whether custom tunings (a Pro feature) are listed, with the button to create one
     */
    val showCustomTunings: Boolean get() = proAvailable

    /**
     * The built-in tunings listed for [instrument]
     */
    fun presetsFor(instrument: TunerInstrument): List<Tuning> = TuningPresets.forInstrument(instrument).filter(::shows)

    /**
     * The custom tunings listed for [instrument]
     */
    fun customTuningsFor(instrument: TunerInstrument): List<Tuning> =
        if (showCustomTunings) customTunings.filter { it.instrument == instrument } else emptyList()

    /**
     * How many tunings are listed for [instrument]
     */
    fun tuningCount(instrument: TunerInstrument): Int = presetsFor(instrument).size + customTuningsFor(instrument).size
}

/**
 * Picks the tuner's instrument and tuning, and creates, edits and deletes custom tunings
 *
 * @param initialInstrument The instrument whose tunings are shown first, or null to start on the
 * list of instruments
 */
class TuningPickerViewModel(
    private val settings: SettingsRepository,
    account: AccountRepository,
    initialInstrument: TunerInstrument?,
) : ViewModel() {

    private val instrument = MutableStateFlow(initialInstrument)

    // started eagerly so the actions below can check the current settings and Pro status
    val state: StateFlow<TuningPickerUiState> = combine(settings.settings, account.isPlus, instrument) { settings, isPlus, instrument ->
        TuningPickerUiState(
            selected = TuningPresets.current(settings.tunerTuningId, settings.customTunings, isPlus),
            customTunings = settings.customTunings,
            instrument = instrument,
            useFlats = settings.useFlats,
            notation = settings.chordNotation,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TuningPickerUiState(instrument = initialInstrument, proAvailable = account.proAvailable))

    /**
     * Show the tunings for [instrument]
     */
    fun showInstrument(instrument: TunerInstrument) {
        this.instrument.value = instrument
    }

    /**
     * Go back from an instrument's tunings to the list of instruments
     */
    fun showInstrumentList() {
        instrument.value = null
    }

    fun selectTuning(tuning: Tuning) {
        if (!tuning.isAvailable(state.value.isPlus)) return
        save { setTunerTuningId(tuning.id) }
    }

    /**
     * Save a new custom tuning (if its id is blank) or update an existing one, then select it
     */
    fun saveCustomTuning(tuning: Tuning) {
        if (!state.value.isPlus) return
        val isNew = tuning.id.isBlank()
        val toSave = if (isNew) tuning.copy(id = CUSTOM_ID_PREFIX + Uuid.random().toString()) else tuning
        val updated = state.value.customTunings.filter { it.id != toSave.id } + toSave
        save {
            setCustomTunings(updated)
            setTunerTuningId(toSave.id)
        }
        UsageMetrics.tunerCustomTuningSaved(toSave.instrument.name, isNew)
    }

    fun deleteCustomTuning(tuning: Tuning) {
        val updated = state.value.customTunings.filter { it.id != tuning.id }
        val wasSelected = state.value.selected.id == tuning.id
        save {
            setCustomTunings(updated)
            if (wasSelected) setTunerTuningId(TuningPresets.forInstrument(tuning.instrument).first().id)
        }
    }

    private fun save(change: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { settings.change() }
    }

    private companion object {
        const val CUSTOM_ID_PREFIX = "custom_"
    }
}
