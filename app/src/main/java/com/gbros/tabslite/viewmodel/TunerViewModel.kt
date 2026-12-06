package com.gbros.tabslite.viewmodel

import android.Manifest
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.map
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.PitchDetector
import com.gbros.tabslite.audio.PitchTracker
import com.gbros.tabslite.audio.ReferenceTonePlayer
import com.gbros.tabslite.audio.TunerReading
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.Preference
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.StoredCustomTuning
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.utilities.AccountManager
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import com.gbros.tabslite.utilities.combine
import com.gbros.tabslite.view.tuner.ITunerViewState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@HiltViewModel(assistedFactory = TunerViewModel.TunerViewModelFactory::class)
class TunerViewModel
@AssistedInject constructor(
    @Assisted private val dataAccess: DataAccess,
    @Assisted private val audioInput: AudioInput,
) : ViewModel(), ITunerViewState {

    //#region dependency injection factory

    @AssistedFactory
    interface TunerViewModelFactory {
        fun create(dataAccess: DataAccess, audioInput: AudioInput): TunerViewModel
    }

    //#endregion

    //#region view state

    override val reading = MutableLiveData<TunerReading?>(null)

    override val trail = MutableLiveData<List<Float?>>(emptyList())

    override val isPlus: LiveData<Boolean> = AccountManager.isPlus.asLiveData()

    override val customTunings: LiveData<List<Tuning>> = dataAccess.getLivePreference(Preference.TUNER_CUSTOM_TUNINGS).map { pref ->
        parseCustomTunings(pref?.value)
    }

    private val savedTuningId: LiveData<String?> = dataAccess.getLivePreference(Preference.TUNER_TUNING_ID).map { it?.value }

    override val tuning: LiveData<Tuning> = savedTuningId.combine(customTunings, isPlus) { id, custom, plus ->
        val saved = TuningPresets.byId(id) ?: custom?.firstOrNull { it.id == id } ?: TuningPresets.GUITAR_STANDARD
        if (saved.isAvailable(plus == true)) saved else TuningPresets.freeFallback(saved)
    }

    override val mode: LiveData<TunerMode> = dataAccess.getLivePreference(Preference.TUNER_MODE).map { TunerMode.fromName(it?.value) }

    override val selectedString = MutableLiveData(0)

    override val tunedStrings = MutableLiveData<Set<Int>>(emptySet())

    private val savedA4: LiveData<Double> = dataAccess.getLivePreference(Preference.TUNER_A4).map { pref ->
        pref?.value?.toDoubleOrNull()?.coerceIn(Note.MIN_A4_HZ, Note.MAX_A4_HZ) ?: Note.DEFAULT_A4_HZ
    }

    override val a4Hz: LiveData<Double> = savedA4.combine(isPlus) { a4, plus ->
        if (plus == true) a4 ?: Note.DEFAULT_A4_HZ else Note.DEFAULT_A4_HZ
    }

    override val hapticsEnabled: LiveData<Boolean> = dataAccess.getLivePreference(Preference.TUNER_HAPTICS).map { it?.value?.toBooleanStrictOrNull() ?: true }

    override val useFlats: LiveData<Boolean> = dataAccess.getLivePreference(Preference.USE_FLATS).map { it?.value?.toBooleanStrictOrNull() ?: false }

    override val microphoneError = MutableLiveData(false)

    //#endregion

    //#region private state

    private val tracker = PitchTracker()
    private val tonePlayer = ReferenceTonePlayer()
    private val trailBuffer = ArrayDeque<Float?>()
    private var listenJob: Job? = null
    private var listeningWindowSize = 0
    private var shouldListen = false
    private var ignoreAudioUntilMs = 0L
    private var advanceJob: Job? = null

    private var sessionStartMs: Long? = null
    private var sessionStringsTuned = 0

    // keep the tracker in sync with the settings. These LiveData are also observed by the UI.
    private val tuningObserver = Observer<Tuning> { tuning ->
        if (tracker.strings != tuning.strings) {
            tracker.strings = tuning.strings
            tunedStrings.value = emptySet()
            if ((selectedString.value ?: 0) !in tuning.strings.indices) selectedString.value = 0
            if (shouldListen) restartListeningIfWindowChanged()
        }
    }
    private val modeObserver = Observer<TunerMode> { tracker.mode = it }
    private val a4Observer = Observer<Double> { tracker.a4Hz = it }

    init {
        tuning.observeForever(tuningObserver)
        mode.observeForever(modeObserver)
        a4Hz.observeForever(a4Observer)
    }

    //#endregion

    //#region public methods

    /**
     * Start listening to the microphone. Call when the screen is resumed and the permission is granted.
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun startListening() {
        shouldListen = true
        if (listenJob?.isActive == true) return
        microphoneError.value = false
        val windowSize = windowSizeFor(tuning.value ?: TuningPresets.GUITAR_STANDARD)
        listeningWindowSize = windowSize
        val detector = PitchDetector(audioInput.sampleRate, windowSize)

        if (sessionStartMs == null) {
            sessionStartMs = SystemClock.elapsedRealtime()
            val currentTuning = tuning.value ?: TuningPresets.GUITAR_STANDARD
            UsageMetrics.tunerSessionStarted(currentTuning.instrument.name, (mode.value ?: TunerMode.Auto).name, currentTuning.isCustom)
        }

        listenJob = viewModelScope.launch {
            audioInput.windows(windowSize, HOP_SIZE)
                .map { window -> detector.detect(window) }
                .flowOn(Dispatchers.Default)
                .catch { ex ->
                    if (ex is CancellationException) throw ex
                    Log.w(TAG, "Tuner audio failed: ${ex.message}", ex)
                    microphoneError.value = true
                }
                .collect { result -> onFrame(result) }
        }
    }

    /**
     * Stop listening. Call when the screen is paused.
     */
    fun stopListening() {
        shouldListen = false
        listenJob?.cancel()
        listenJob = null
        tracker.reset()
        reading.value = null
    }

    fun setMode(newMode: TunerMode) {
        savePreference(Preference.TUNER_MODE, newMode.name)
    }

    /**
     * The user tapped a string. Switches to manual mode with that string selected.
     */
    fun selectString(index: Int) {
        advanceJob?.cancel()
        selectedString.value = index
        tracker.selectedString = index
        if (mode.value != TunerMode.Manual) setMode(TunerMode.Manual)
    }

    fun selectTuning(tuning: Tuning) {
        savePreference(Preference.TUNER_TUNING_ID, tuning.id)
    }

    /**
     * Play the reference tone for a string, or for the current string/note if [stringIndex] is null
     */
    fun playReferenceTone(stringIndex: Int? = null) {
        val currentTuning = tuning.value ?: TuningPresets.GUITAR_STANDARD
        val index = stringIndex
            ?: if (mode.value == TunerMode.Manual) selectedString.value else reading.value?.stringIndex
        val midi = when {
            index != null && index in currentTuning.strings.indices -> currentTuning.strings[index]
            mode.value == TunerMode.Chromatic -> reading.value?.targetMidi ?: Note.A4_MIDI
            else -> currentTuning.strings[selectedString.value?.coerceIn(currentTuning.strings.indices) ?: 0]
        }
        tonePlayer.play(Note.frequency(midi, a4Hz.value ?: Note.DEFAULT_A4_HZ))
        // don't let the microphone pick up the reference tone
        ignoreAudioUntilMs = SystemClock.elapsedRealtime() + TONE_IGNORE_MS
        tracker.reset()
        reading.value = null
        UsageMetrics.tunerReferenceTonePlayed(currentTuning.instrument.name)
    }

    fun setA4(hz: Double) {
        if (isPlus.value != true) return
        savePreference(Preference.TUNER_A4, hz.coerceIn(Note.MIN_A4_HZ, Note.MAX_A4_HZ).toString())
    }

    fun setHapticsEnabled(enabled: Boolean) {
        savePreference(Preference.TUNER_HAPTICS, enabled.toString())
    }

    /**
     * Save a new custom tuning (if its id is blank) or update an existing one, then select it
     */
    fun saveCustomTuning(tuning: Tuning) {
        if (isPlus.value != true) return
        val isNew = tuning.id.isBlank()
        val toSave = if (isNew) tuning.copy(id = CUSTOM_ID_PREFIX + UUID.randomUUID().toString()) else tuning
        val updated = (customTunings.value ?: emptyList()).filter { it.id != toSave.id } + toSave
        writeCustomTunings(updated)
        selectTuning(toSave)
        UsageMetrics.tunerCustomTuningSaved(toSave.instrument.name, isNew)
    }

    fun deleteCustomTuning(tuning: Tuning) {
        val updated = (customTunings.value ?: emptyList()).filter { it.id != tuning.id }
        writeCustomTunings(updated)
        if (this.tuning.value?.id == tuning.id) selectTuning(TuningPresets.forInstrument(tuning.instrument).first())
    }

    fun onPermissionResult(granted: Boolean) {
        UsageMetrics.tunerPermissionResult(granted)
    }

    //#endregion

    //#region private methods

    private fun onFrame(result: PitchDetector.Result?) {
        val now = SystemClock.elapsedRealtime()
        val frameResult = if (now < ignoreAudioUntilMs) null else result
        val newReading = tracker.process(frameResult, now)
        reading.value = newReading

        trailBuffer.addLast(newReading?.cents?.toFloat())
        while (trailBuffer.size > TRAIL_LENGTH) trailBuffer.removeFirst()
        trail.value = trailBuffer.toList()

        val stringIndex = newReading?.stringIndex
        if (newReading != null && newReading.inTune && stringIndex != null) {
            val tuned = tunedStrings.value ?: emptySet()
            if (stringIndex !in tuned) {
                tunedStrings.value = tuned + stringIndex
                sessionStringsTuned++
                if (mode.value == TunerMode.Manual) advanceToNextUntunedString(stringIndex)
            }
        }
    }

    /**
     * In manual mode, move on to the next string that isn't tuned yet after a short pause
     */
    private fun advanceToNextUntunedString(fromIndex: Int) {
        val strings = tuning.value?.strings ?: return
        val tuned = tunedStrings.value ?: emptySet()
        val next = (1 until strings.size).map { (fromIndex + it) % strings.size }.firstOrNull { it !in tuned } ?: return
        advanceJob?.cancel()
        advanceJob = viewModelScope.launch {
            delay(AUTO_ADVANCE_DELAY_MS)
            selectedString.value = next
            tracker.selectedString = next
        }
    }

    @Suppress("MissingPermission") // only restarts when already listening, which needed the permission
    private fun restartListeningIfWindowChanged() {
        val windowSize = windowSizeFor(tuning.value ?: return)
        if (windowSize != listeningWindowSize && listenJob != null) {
            listenJob?.cancel()
            listenJob = null
            startListening()
        }
    }

    /**
     * Bass notes need a longer window to fit two periods of the fundamental
     */
    private fun windowSizeFor(tuning: Tuning): Int {
        val lowestHz = Note.frequency(tuning.strings.min())
        return if (lowestHz < LOW_NOTE_HZ) LARGE_WINDOW else SMALL_WINDOW
    }

    private fun parseCustomTunings(json: String?): List<Tuning> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            Json.decodeFromString<List<StoredCustomTuning>>(json).mapNotNull { it.toTuning() }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't read custom tunings: ${ex.message}", ex)
            emptyList()
        }
    }

    private fun writeCustomTunings(tunings: List<Tuning>) {
        savePreference(Preference.TUNER_CUSTOM_TUNINGS, Json.encodeToString(tunings.map { it.toStored() }))
    }

    private fun savePreference(name: String, value: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dataAccess.upsert(Preference(name, value))
        }
    }

    override fun onCleared() {
        tuning.removeObserver(tuningObserver)
        mode.removeObserver(modeObserver)
        a4Hz.removeObserver(a4Observer)
        listenJob?.cancel()
        tonePlayer.stop()
        sessionStartMs?.let { start ->
            UsageMetrics.tunerSessionEnded(
                durationMs = SystemClock.elapsedRealtime() - start,
                stringsTuned = sessionStringsTuned,
                instrument = (tuning.value ?: TuningPresets.GUITAR_STANDARD).instrument.name,
                mode = (mode.value ?: TunerMode.Auto).name
            )
        }
    }

    //#endregion

    companion object {
        const val CUSTOM_ID_PREFIX = "custom_"

        private const val SMALL_WINDOW = 4096
        private const val LARGE_WINDOW = 8192
        private const val HOP_SIZE = 1024
        private const val LOW_NOTE_HZ = 50.0

        /**
         * About 3 seconds of readings at 48 kHz with a 1024-sample hop
         */
        private const val TRAIL_LENGTH = 140
        private const val TONE_IGNORE_MS = 2600L
        private const val AUTO_ADVANCE_DELAY_MS = 800L
    }
}
