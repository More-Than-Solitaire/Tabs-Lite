package com.gbros.tabslite.ui.tuner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** What the tuning picker shows */
data class TuningPickerUiState(
    /** The tuning the tuner is using */
    val selected: Tuning = TuningPresets.GUITAR_STANDARD,
    /** The user's custom tunings, for every instrument */
    val customTunings: List<Tuning> = emptyList(),
    /** The IDs of the starred tunings */
    val favoriteIds: Set<String> = emptySet(),

    /** Null to show the list of instruments */
    val instrument: TunerInstrument? = null,

    /** Whether note names are written with flats rather than sharps */
    val useFlats: Boolean = Settings().useFlats,
    /** How note names are written */
    val notation: ChordNotation = Settings().chordNotation,
    /** Whether the user has Tabs Lite Pro */
    val isPlus: Boolean = false,
    /** Without Pro in this edition, the Pro tunings, custom tunings and A4 pitch are hidden rather than locked. */
    val proAvailable: Boolean = true,
    /** The screen calls [TuningPickerViewModel.onUserMessageShown] once it has shown it */
    val userMessage: UserMessage? = null,
) {
    /** Whether [instrument] is listed: Pro instruments are left out without Pro in this edition */
    fun shows(instrument: TunerInstrument): Boolean = proAvailable || !instrument.isPlus

    /** Whether [tuning] is listed: Pro and custom tunings are left out without Pro in this edition */
    fun shows(tuning: Tuning): Boolean = proAvailable || tuning.isAvailable(isPlus)

    /** Whether [tuning] has a star to tap: one that needs Pro the user doesn't have can't be switched to, so it has none */
    fun canFavorite(tuning: Tuning): Boolean = tuning.isAvailable(isPlus)

    /** Whether custom tunings (a Pro feature) are listed */
    val showCustomTunings: Boolean get() = proAvailable

    /** The built-in tunings listed for [instrument] */
    fun presetsFor(instrument: TunerInstrument): List<Tuning> = TuningPresets.forInstrument(instrument).filter(::shows)

    /** The custom tunings listed for [instrument] */
    fun customTuningsFor(instrument: TunerInstrument): List<Tuning> =
        if (showCustomTunings) customTunings.filter { it.instrument == instrument } else emptyList()

    /** How many tunings are listed for [instrument] */
    fun tuningCount(instrument: TunerInstrument): Int = presetsFor(instrument).size + customTuningsFor(instrument).size
}

/** Picks the tuner's instrument and tuning, and saves and deletes custom tunings */
class TuningPickerViewModel(
    /** Where the selected tuning and the custom tunings are saved */
    private val settings: SettingsRepository,
    private val account: AccountRepository,
    initialInstrument: TunerInstrument?,
) : ViewModel() {

    /** The instrument whose tunings are shown, or null for the list of instruments */
    private val instrument = MutableStateFlow(initialInstrument)

    /** The message for [TuningPickerUiState.userMessage], or null */
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** [tuning], which was at [index] of the custom tunings and [favoriteIndex] of the starred ones (-1 if it wasn't), and whether the tuner was using it */
    private data class DeletedTuning(val tuning: Tuning, val index: Int, val favoriteIndex: Int, val wasSelected: Boolean)

    /** The custom tuning deleted last, or null once it's back */
    private var deletedTuning: DeletedTuning? = null

    /** What the tuning picker shows; started eagerly so the actions below can check the current settings and Pro status */
    val state: StateFlow<TuningPickerUiState> = combine(settings.settings, account.isPlus, instrument, userMessage) { settings, isPlus, instrument, userMessage ->
        TuningPickerUiState(
            selected = TuningPresets.current(settings.tunerTuningId, settings.customTunings, isPlus),
            customTunings = settings.customTunings,
            favoriteIds = settings.favoriteTuningIds.toSet(),
            instrument = instrument,
            useFlats = settings.useFlats,
            notation = settings.chordNotation,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
            userMessage = userMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TuningPickerUiState(instrument = initialInstrument, proAvailable = account.proAvailable))

    /** Shows the tunings for [instrument] */
    fun showInstrument(instrument: TunerInstrument) {
        this.instrument.value = instrument
    }

    /** Goes back from an instrument's tunings to the list of instruments */
    fun showInstrumentList() {
        instrument.value = null
    }

    /** Makes [tuning] the tuner's tuning, unless it needs Pro the user doesn't have */
    fun selectTuning(tuning: Tuning) {
        if (!tuning.isAvailable(state.value.isPlus)) return
        save { setTunerTuningId(tuning.id) }
        tuning.proFeature?.let(account::onProFeatureUsed)
    }

    /** Stars [tuning], so the tuner offers it, or takes its star away; does nothing if it needs Pro the user doesn't have */
    fun toggleFavorite(tuning: Tuning) {
        if (!state.value.canFavorite(tuning)) return
        save {
            val ids = current().favoriteTuningIds
            setFavoriteTuningIds(if (tuning.id in ids) ids - tuning.id else ids + tuning.id)
        }
    }

    /** A blank id makes a new custom tuning. */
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
        account.onProFeatureUsed(ProFeature.CustomTuning)
    }

    /** Deletes a custom tuning; if it was selected, the instrument's first built-in tuning is selected instead */
    fun deleteCustomTuning(tuning: Tuning) {
        val index = state.value.customTunings.indexOfFirst { it.id == tuning.id }
        if (index == -1) return
        val updated = state.value.customTunings.filter { it.id != tuning.id }
        viewModelScope.launch {
            // the saved one: without Pro the tuner uses another in its place, until Pro is back
            val saved = settings.current()
            val wasSelected = saved.tunerTuningId == tuning.id
            val favoriteIndex = saved.favoriteTuningIds.indexOf(tuning.id)
            settings.setCustomTunings(updated)
            if (favoriteIndex != -1) settings.setFavoriteTuningIds(saved.favoriteTuningIds - tuning.id)
            if (wasSelected) settings.setTunerTuningId(TuningPresets.forInstrument(tuning.instrument).first().id)
            deletedTuning = DeletedTuning(tuning, index, favoriteIndex, wasSelected)
            userMessage.value = UserMessage(Message.TuningDeleted, action = UserMessage.Action.UndoDelete)
        }
    }

    /** Clears [TuningPickerUiState.userMessage] */
    fun onUserMessageShown() {
        userMessage.value = null
    }

    /** Does what the button on [TuningPickerUiState.userMessage] says */
    fun onUserMessageAction(action: UserMessage.Action) {
        if (action != UserMessage.Action.UndoDelete) return
        val deleted = deletedTuning ?: return
        deletedTuning = null
        val tunings = state.value.customTunings
        val index = deleted.index.coerceAtMost(tunings.size)
        save {
            setCustomTunings(tunings.take(index) + deleted.tuning + tunings.drop(index))
            if (deleted.favoriteIndex != -1) {
                val ids = current().favoriteTuningIds
                setFavoriteTuningIds(ids.take(deleted.favoriteIndex) + deleted.tuning.id + ids.drop(deleted.favoriteIndex))
            }
            if (deleted.wasSelected) setTunerTuningId(deleted.tuning.id)
        }
    }

    /** Applies [change] to the settings in the background */
    private fun save(change: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { settings.change() }
    }

    private companion object {
        /** The start of a new custom tuning's ID, before a random UUID */
        const val CUSTOM_ID_PREFIX = "custom_"
    }
}
