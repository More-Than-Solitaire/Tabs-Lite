package com.gbros.tabslite.ui.tuner

import com.gbros.tabslite.utilities.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.PitchDetector
import com.gbros.tabslite.audio.PitchTracker
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.audio.ReferenceTonePlayer
import com.gbros.tabslite.audio.TunerReading
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/**
 * What the tuner screen shows
 */
data class TunerUiState(
    /**
     * The note being played, or null if nothing is
     */
    val reading: TunerReading? = null,

    /**
     * The last few seconds of readings, in cents off (null where nothing was played), oldest first
     */
    val trail: List<Float?> = emptyList(),

    val tuning: Tuning = TuningPresets.GUITAR_STANDARD,
    val mode: TunerMode = Settings().tunerMode,

    /**
     * The string being tuned in manual mode
     */
    val selectedString: Int = 0,

    /**
     * The strings that have been in tune since the tuning was chosen
     */
    val tunedStrings: Set<Int> = emptySet(),

    val a4Hz: Double = Note.DEFAULT_A4_HZ,
    val hapticsEnabled: Boolean = Settings().tunerHaptics,
    val useFlats: Boolean = Settings().useFlats,
    val notation: ChordNotation = Settings().chordNotation,
    val isPlus: Boolean = false,
    /**
     * Whether Pro features are shown at all. Without Pro in this edition, the Pro tunings, custom
     * tunings and A4 pitch are hidden rather than locked.
     */
    val proAvailable: Boolean = true,

    /**
     * Whether the microphone stopped working
     */
    val microphoneError: Boolean = false,
) {
    /**
     * Whether the tuner settings show the reference pitch (A4, a Pro setting), locked or not
     */
    val showA4: Boolean get() = proAvailable
}

/**
 * The instrument tuner: listens to the microphone and shows how far the played note is from the
 * nearest string (or note, in chromatic mode)
 */
class TunerViewModel(
    private val settings: SettingsRepository,
    account: AccountRepository,
    private val audioInput: AudioInput,
    audioOutput: AudioOutput,
    /**
     * Where pitch detection and the reference tones run
     */
    private val audioDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val proAvailable = account.proAvailable

    /**
     * The tuner's settings, as they apply right now (Pro tunings and A4 fall back without Pro)
     */
    private data class Config(
        val tuning: Tuning = TuningPresets.GUITAR_STANDARD,
        val mode: TunerMode = Settings().tunerMode,
        val a4Hz: Double = Note.DEFAULT_A4_HZ,
        val hapticsEnabled: Boolean = Settings().tunerHaptics,
        val useFlats: Boolean = Settings().useFlats,
        val notation: ChordNotation = Settings().chordNotation,
        val isPlus: Boolean = false,
    )

    /**
     * What changes while listening
     */
    private data class Live(
        val reading: TunerReading? = null,
        val trail: List<Float?> = emptyList(),
        val selectedString: Int = 0,
        val tunedStrings: Set<Int> = emptySet(),
        val microphoneError: Boolean = false,
    )

    // started eagerly: the tracker follows the settings even while the screen isn't collecting
    private val config: StateFlow<Config> = combine(settings.settings, account.isPlus) { settings, isPlus ->
        Config(
            tuning = TuningPresets.current(settings.tunerTuningId, settings.customTunings, isPlus),
            mode = settings.tunerMode,
            a4Hz = if (isPlus) settings.tunerA4Hz else Note.DEFAULT_A4_HZ,
            hapticsEnabled = settings.tunerHaptics,
            useFlats = settings.useFlats,
            notation = settings.chordNotation,
            isPlus = isPlus,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Config())

    private val live = MutableStateFlow(Live())

    val state: StateFlow<TunerUiState> = combine(config, live) { config, live ->
        TunerUiState(
            reading = live.reading,
            trail = live.trail,
            tuning = config.tuning,
            mode = config.mode,
            selectedString = live.selectedString,
            tunedStrings = live.tunedStrings,
            a4Hz = config.a4Hz,
            hapticsEnabled = config.hapticsEnabled,
            useFlats = config.useFlats,
            notation = config.notation,
            isPlus = config.isPlus,
            proAvailable = proAvailable,
            microphoneError = live.microphoneError,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TunerUiState(proAvailable = proAvailable))

    private val tracker = PitchTracker()
    private val tonePlayer = ReferenceTonePlayer(audioOutput, audioDispatcher)
    private var toneJob: Job? = null
    private val trailBuffer = ArrayDeque<Float?>()
    private var listenJob: Job? = null
    private var listeningWindowSize = 0
    private var shouldListen = false

    /**
     * When this ViewModel started, the origin of [nowMs]
     */
    private val started = TimeSource.Monotonic.markNow()

    /**
     * Milliseconds on a monotonic clock, for timing audio frames and the session
     */
    private fun nowMs(): Long = started.elapsedNow().inWholeMilliseconds

    private var ignoreAudioUntilMs = 0L
    private var advanceJob: Job? = null

    private var sessionStartMs: Long? = null
    private var sessionStringsTuned = 0

    init {
        // keep the tracker in sync with the settings
        viewModelScope.launch {
            config.collect { config ->
                if (tracker.strings != config.tuning.strings) {
                    // moving on to the next string of the old tuning no longer makes sense
                    advanceJob?.cancel()
                    tracker.strings = config.tuning.strings
                    val selected = live.updateAndGet { it.copy(tunedStrings = emptySet(), selectedString = if (it.selectedString in config.tuning.strings.indices) it.selectedString else 0) }.selectedString
                    // so Manual mode measures the string it shows
                    tracker.selectedString = selected
                    if (shouldListen) restartListeningIfWindowChanged()
                }
                tracker.mode = config.mode
                tracker.a4Hz = config.a4Hz
            }
        }
    }

    /**
     * Start listening to the microphone. Call when the screen is resumed and the permission is granted.
     */
    fun startListening() {
        shouldListen = true
        if (listenJob?.isActive == true) return
        live.update { it.copy(microphoneError = false) }
        val currentTuning = config.value.tuning
        val windowSize = windowSizeFor(currentTuning)
        listeningWindowSize = windowSize
        // the sample rate is only known once recording has started, so the detector is made with the first window
        var detector: PitchDetector? = null

        if (sessionStartMs == null) {
            sessionStartMs = nowMs()
            UsageMetrics.tunerSessionStarted(currentTuning.instrument.name, config.value.mode.name, currentTuning.isCustom)
        }

        listenJob = viewModelScope.launch {
            audioInput.windows(windowSize, HOP_SIZE)
                .map { window ->
                    val pitch = detector ?: PitchDetector(audioInput.sampleRate, windowSize).also { detector = it }
                    pitch.detect(window)
                }
                .flowOn(audioDispatcher)
                // keep only the latest few readings if the screen falls behind, so the needle doesn't lag
                .buffer(capacity = READING_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
                .catch { ex ->
                    if (ex is CancellationException) throw ex
                    AppLog.w(TAG, "Tuner audio failed: ${ex.message}", ex)
                    live.update { it.copy(microphoneError = true) }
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
        live.update { it.copy(reading = null) }
        // the reference tone doesn't outlive the screen
        toneJob?.cancel()
        toneJob = viewModelScope.launch { tonePlayer.stop() }
    }

    fun setMode(newMode: TunerMode) {
        save { setTunerMode(newMode) }
    }

    /**
     * The user tapped a string. Switches to manual mode with that string selected.
     */
    fun selectString(index: Int) {
        advanceJob?.cancel()
        live.update { it.copy(selectedString = index) }
        tracker.selectedString = index
        if (config.value.mode != TunerMode.Manual) setMode(TunerMode.Manual)
    }

    /**
     * Play the reference tone for a string, or for the current string/note if [stringIndex] is null
     */
    fun playReferenceTone(stringIndex: Int? = null) {
        val current = config.value
        val now = live.value
        val index = stringIndex ?: if (current.mode == TunerMode.Manual) now.selectedString else now.reading?.stringIndex
        val midi = when {
            index != null && index in current.tuning.strings.indices -> current.tuning.strings[index]
            current.mode == TunerMode.Chromatic -> now.reading?.targetMidi ?: Note.A4_MIDI
            else -> current.tuning.strings[now.selectedString.coerceIn(current.tuning.strings.indices)]
        }
        toneJob?.cancel()
        toneJob = viewModelScope.launch { tonePlayer.play(Note.frequency(midi, current.a4Hz)) }
        // don't let the microphone pick up the reference tone
        ignoreAudioUntilMs = nowMs() + TONE_IGNORE_MS
        tracker.reset()
        live.update { it.copy(reading = null) }
        UsageMetrics.tunerReferenceTonePlayed(current.tuning.instrument.name)
    }

    fun setA4(hz: Double) {
        if (!config.value.isPlus) return
        save { setTunerA4Hz(hz) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        save { setTunerHaptics(enabled) }
    }

    fun onPermissionResult(granted: Boolean) {
        UsageMetrics.tunerPermissionResult(granted)
    }

    private fun onFrame(result: PitchDetector.Result?) {
        val now = nowMs()
        val frameResult = if (now < ignoreAudioUntilMs) null else result
        val newReading = tracker.process(frameResult, now)

        trailBuffer.addLast(newReading?.cents?.toFloat())
        while (trailBuffer.size > TRAIL_LENGTH) trailBuffer.removeFirst()

        val newlyTunedString = newReading?.takeIf { it.inTune }?.stringIndex?.takeIf { it !in live.value.tunedStrings }
        live.update {
            it.copy(
                reading = newReading,
                trail = trailBuffer.toList(),
                tunedStrings = if (newlyTunedString != null) it.tunedStrings + newlyTunedString else it.tunedStrings,
            )
        }
        if (newlyTunedString != null) {
            sessionStringsTuned++
            if (config.value.mode == TunerMode.Manual) advanceToNextUntunedString(newlyTunedString)
        }
    }

    /**
     * In manual mode, move on to the next string that isn't tuned yet after a short pause
     */
    private fun advanceToNextUntunedString(fromIndex: Int) {
        val strings = config.value.tuning.strings
        val tuned = live.value.tunedStrings
        val next = (1 until strings.size).map { (fromIndex + it) % strings.size }.firstOrNull { it !in tuned } ?: return
        advanceJob?.cancel()
        advanceJob = viewModelScope.launch {
            delay(AUTO_ADVANCE_DELAY_MS)
            live.update { it.copy(selectedString = next) }
            tracker.selectedString = next
        }
    }

    private fun restartListeningIfWindowChanged() {
        val windowSize = windowSizeFor(config.value.tuning)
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

    private fun save(change: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { settings.change() }
    }

    override fun onCleared() {
        listenJob?.cancel()
        toneJob?.cancel()
        tonePlayer.close()
        sessionStartMs?.let { start ->
            UsageMetrics.tunerSessionEnded(
                durationMs = nowMs() - start,
                stringsTuned = sessionStringsTuned,
                instrument = config.value.tuning.instrument.name,
                mode = config.value.mode.name
            )
        }
    }

    companion object {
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

        /**
         * Readings kept for the screen if it falls behind; older ones are dropped
         */
        private const val READING_BUFFER = 4
    }
}
