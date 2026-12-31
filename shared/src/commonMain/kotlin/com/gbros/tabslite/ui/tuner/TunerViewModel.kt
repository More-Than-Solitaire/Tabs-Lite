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
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.common.launchFeedback
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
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

/** What the tuner screen shows */
data class TunerUiState(
    /** The note being played, or null if none is */
    val reading: TunerReading? = null,

    /** In cents off (null where nothing was played), oldest first */
    val trail: List<Float?> = emptyList(),

    /** The tuning the tuner is using */
    val tuning: Tuning = TuningPresets.GUITAR_STANDARD,
    /** The starred tunings to switch between, of any instrument, without those that need Pro the user doesn't have */
    val favorites: List<Tuning> = emptyList(),
    /** What notes are measured against: the nearest string (Auto), the selected one (Manual) or the nearest note */
    val mode: TunerMode = Settings().tunerMode,
    /** The index of the string being tuned in manual mode */
    val selectedString: Int = 0,
    /** The indices of the strings that have been in tune since the tuning was chosen */
    val tunedStrings: Set<Int> = emptySet(),

    /** The reference pitch of A4, in Hz (the default without Pro) */
    val a4Hz: Double = Note.DEFAULT_A4_HZ,
    /** Whether there's haptic feedback when another string comes in tune */
    val hapticsEnabled: Boolean = Settings().tunerHaptics,
    /** Whether note names are written with flats rather than sharps */
    val useFlats: Boolean = Settings().useFlats,
    /** How note names are written */
    val notation: ChordNotation = Settings().chordNotation,
    /** Whether the user has Tabs Lite Pro */
    val isPlus: Boolean = false,
    /** Without Pro in this edition, the Pro tunings, custom tunings and A4 pitch are hidden rather than locked. */
    val proAvailable: Boolean = true,
    /** Whether the microphone stopped working */
    val microphoneError: Boolean = false,
    /** The signed in account's email address, to fill in the feedback form with, or null if signed out */
    val accountEmail: String? = null,
    /** Whether this edition has accounts */
    val accountsAvailable: Boolean = true,
    /** The screen calls [TunerViewModel.onUserMessageShown] once it has shown it */
    val userMessage: UserMessage? = null,
) {
    /** Whether the tuner settings show the reference pitch (A4, a Pro setting), locked or not */
    val showA4: Boolean get() = proAvailable
    /** Whether Send feedback is an email (without accounts) rather than the feedback form */
    val sendsFeedbackByEmail: Boolean get() = !accountsAvailable
}

/** The tuner screen's ViewModel: listens to the microphone and plays reference tones */
class TunerViewModel(
    /** Where the tuner settings are read and saved */
    private val settings: SettingsRepository,
    private val account: AccountRepository,
    /** The microphone */
    private val audioInput: AudioInput,
    audioOutput: AudioOutput,
    /** Sends the feedback the user writes in the menu */
    private val feedback: FeedbackSender,
    /** Where pitch detection and the reference tones run */
    private val audioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** Where feedback is sent, which blocks */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** Whether Pro features are shown at all in this edition, locked or not */
    private val proAvailable = account.proAvailable

    /** As the settings apply right now: Pro tunings and A4 fall back without Pro */
    private data class Config(
        /** The tuning in use: a Pro tuning falls back to a free one without Pro */
        val tuning: Tuning = TuningPresets.GUITAR_STANDARD,
        /** The starred tunings the user can use */
        val favorites: List<Tuning> = emptyList(),
        /** The saved tuner mode */
        val mode: TunerMode = Settings().tunerMode,
        /** The reference pitch of A4, in Hz: the saved one with Pro, else the default */
        val a4Hz: Double = Note.DEFAULT_A4_HZ,
        /** Whether there's haptic feedback when another string comes in tune */
        val hapticsEnabled: Boolean = Settings().tunerHaptics,
        /** Whether note names are written with flats rather than sharps */
        val useFlats: Boolean = Settings().useFlats,
        /** How note names are written */
        val notation: ChordNotation = Settings().chordNotation,
        /** Whether the user has Tabs Lite Pro */
        val isPlus: Boolean = false,
    )

    /** What changes while listening */
    private data class Live(
        /** The note being played, or null if none is */
        val reading: TunerReading? = null,
        /** The last [TRAIL_LENGTH] readings, in cents off (null where nothing was played), oldest first */
        val trail: List<Float?> = emptyList(),
        /** The index of the string being tuned in manual mode */
        val selectedString: Int = 0,
        /** The indices of the strings that have been in tune since the tuning was chosen */
        val tunedStrings: Set<Int> = emptySet(),
        /** Whether the microphone stopped working */
        val microphoneError: Boolean = false,
    )

    /** The settings as they apply right now; started eagerly: the tracker follows them even while the screen isn't collecting */
    private val config: StateFlow<Config> = combine(settings.settings, account.isPlus) { settings, isPlus ->
        Config(
            tuning = TuningPresets.current(settings.tunerTuningId, settings.customTunings, isPlus),
            favorites = TuningPresets.favorites(settings.favoriteTuningIds, settings.customTunings).filter { it.isAvailable(isPlus) },
            mode = settings.tunerMode,
            a4Hz = if (isPlus) settings.tunerA4Hz else Note.DEFAULT_A4_HZ,
            hapticsEnabled = settings.tunerHaptics,
            useFlats = settings.useFlats,
            notation = settings.chordNotation,
            isPlus = isPlus,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Config())

    /** What changes while listening */
    private val live = MutableStateFlow(Live())

    /** The message for [TunerUiState.userMessage], or null */
    private val userMessage = MutableStateFlow<UserMessage?>(null)

    /** What the tuner screen shows */
    val state: StateFlow<TunerUiState> = combine(config, live, account.currentUser, userMessage) { config, live, user, userMessage ->
        TunerUiState(
            reading = live.reading,
            trail = live.trail,
            tuning = config.tuning,
            favorites = config.favorites,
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
            accountEmail = user?.email,
            accountsAvailable = account.accountsAvailable,
            userMessage = userMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TunerUiState(proAvailable = proAvailable, accountsAvailable = account.accountsAvailable))

    /** Turns detected pitches into readings for the current tuning, mode and selected string */
    private val tracker = PitchTracker()
    /** Plays the reference tones */
    private val tonePlayer = ReferenceTonePlayer(audioOutput, audioDispatcher)
    /** Playing or stopping the reference tone, cancelled when another one starts */
    private var toneJob: Job? = null
    /** The cents off of the last [TRAIL_LENGTH] frames, for [Live.trail] */
    private val trailBuffer = ArrayDeque<Float?>()
    /** Listening to the microphone, or null when not listening */
    private var listenJob: Job? = null
    /** The window size, in samples, that [listenJob] listens with */
    private var listeningWindowSize = 0
    /** Whether the screen wants the tuner listening: between [startListening] and [stopListening] */
    private var shouldListen = false

    /** When this ViewModel started, the origin of [nowMs] */
    private val started = TimeSource.Monotonic.markNow()

    /** Milliseconds since this ViewModel started, on a monotonic clock */
    private fun nowMs(): Long = started.elapsedNow().inWholeMilliseconds

    /** Frames before this [nowMs] count as no pitch, so a reference tone isn't measured */
    private var ignoreAudioUntilMs = 0L
    /** A pending move to the next untuned string in manual mode */
    private var advanceJob: Job? = null

    /** When this ViewModel first started listening, in [nowMs], or null if it hasn't */
    private var sessionStartMs: Long? = null
    /** How many strings came in tune since then, for the session's usage metric */
    private var sessionStringsTuned = 0

    init {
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

    /** Call when the screen is resumed and the permission is granted. */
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
            currentTuning.proFeature?.let(account::onProFeatureInUse)
            if (config.value.a4Hz != Note.DEFAULT_A4_HZ) account.onProFeatureInUse(ProFeature.ReferencePitch)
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

    /** Call when the screen is paused. */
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

    /** Switches to [tuning], one of [TunerUiState.favorites] */
    fun selectFavorite(tuning: Tuning) {
        if (!tuning.isAvailable(config.value.isPlus)) return
        save { setTunerTuningId(tuning.id) }
        tuning.proFeature?.let(account::onProFeatureUsed)
    }

    /** Sends the user's feedback, with the screenshot if they kept it; does nothing if [message] is blank */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) =
        viewModelScope.launchFeedback(feedback, account, ioDispatcher, message, email, screenshot) { userMessage.value = it }

    /** Clears [TunerUiState.userMessage] */
    fun onUserMessageShown() {
        userMessage.value = null
    }

    /** Saves the tuner mode */
    fun setMode(newMode: TunerMode) {
        save { setTunerMode(newMode) }
    }

    /** The user tapped a string: switches to manual mode with that string selected */
    fun selectString(index: Int) {
        advanceJob?.cancel()
        live.update { it.copy(selectedString = index) }
        tracker.selectedString = index
        if (config.value.mode != TunerMode.Manual) setMode(TunerMode.Manual)
    }

    /** A null [stringIndex] plays the current string or note. */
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

    /** Saves the reference pitch of A4, in Hz; does nothing without Pro */
    fun setA4(hz: Double) {
        if (!config.value.isPlus) return
        save { setTunerA4Hz(hz) }
        account.onProFeatureUsed(ProFeature.ReferencePitch)
    }

    /** Saves whether there's haptic feedback when a string comes in tune */
    fun setHapticsEnabled(enabled: Boolean) {
        save { setTunerHaptics(enabled) }
    }

    /** Records whether the microphone permission was granted, in the usage metrics */
    fun onPermissionResult(granted: Boolean) {
        UsageMetrics.tunerPermissionResult(granted)
    }

    /** Updates the reading, trail and tuned strings from one window's pitch ([result] is null if none was found) */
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

    /** In manual mode, moves on to the next string that isn't tuned yet after a short pause */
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

    /** Restarts listening if the current tuning needs a different window size */
    private fun restartListeningIfWindowChanged() {
        val windowSize = windowSizeFor(config.value.tuning)
        if (windowSize != listeningWindowSize && listenJob != null) {
            listenJob?.cancel()
            listenJob = null
            startListening()
        }
    }

    /** Samples per window for [tuning]: [LARGE_WINDOW] if its lowest string is below [LOW_NOTE_HZ] */
    private fun windowSizeFor(tuning: Tuning): Int {
        val lowestHz = Note.frequency(tuning.strings.min())
        return if (lowestHz < LOW_NOTE_HZ) LARGE_WINDOW else SMALL_WINDOW
    }

    /** Applies [change] to the settings in the background */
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
        /** Samples per pitch detection window for most tunings */
        private const val SMALL_WINDOW = 4096
        /** Samples per pitch detection window for tunings with a string below [LOW_NOTE_HZ] */
        private const val LARGE_WINDOW = 8192
        /** Samples between the starts of one window and the next */
        private const val HOP_SIZE = 1024
        /** The lowest string frequency, in Hz, that [SMALL_WINDOW] is used for */
        private const val LOW_NOTE_HZ = 50.0

        /** About 3 seconds of readings at 48 kHz with a 1024-sample hop */
        private const val TRAIL_LENGTH = 140
        /** How long audio is ignored after a reference tone starts, in milliseconds */
        private const val TONE_IGNORE_MS = 2600L
        /** The pause before manual mode moves on to the next untuned string, in milliseconds */
        private const val AUTO_ADVANCE_DELAY_MS = 800L

        /** Readings kept for the screen if it falls behind; older ones are dropped */
        private const val READING_BUFFER = 4
    }
}
