package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.ChordCalibrationRecording
import com.gbros.tabslite.audio.ChordFollowCalibration
import com.gbros.tabslite.audio.ChordFollowCalibrationResult
import com.gbros.tabslite.audio.ChordFollowCalibrator
import com.gbros.tabslite.audio.ChordFollowFrameRecorder
import com.gbros.tabslite.audio.ChordFollowListener
import com.gbros.tabslite.audio.ChordFollowRecording
import com.gbros.tabslite.audio.ChordFollowSessionRecorder
import com.gbros.tabslite.audio.ChordFollowState
import com.gbros.tabslite.audio.ChordFollowTab
import com.gbros.tabslite.audio.SeekPrecision
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlin.concurrent.Volatile
import kotlin.time.DurationUnit
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Putting the position right in the first ms of following isn't a correction: the screen sets it as following starts */
private const val CORRECTIONS_IGNORED_MS = 5_000L
/** Corrections are counted over this many ms */
private const val CORRECTIONS_WINDOW_MS = 60_000L
/** This many corrections in [CORRECTIONS_WINDOW_MS] mean following isn't working well */
private const val CORRECTIONS_TO_OFFER_CALIBRATION = 3

/**
 * Following a tab's chords through the microphone (Smart Scroll) and calibrating that, for the tab screen's ViewModel.
 * Its functions are called on the main thread.
 */
internal class ChordFollowSession(
    /** The ViewModel's scope, which listening runs in, so closing the screen stops it */
    private val scope: CoroutineScope,
    /** Where listening and working out a calibration run */
    private val ioDispatcher: CoroutineDispatcher,
    /** The microphone, or null if the screen can't listen, when nothing here does anything */
    private val audioInput: AudioInput?,
    /** Uploads the reports and recordings, which finishes after the screen closes */
    private val tabs: TabRepository,
    /** Where the calibration is kept */
    private val settings: SettingsRepository,
    /** Whose reports they are: only signed-in users' are uploaded */
    private val account: AccountRepository,
    /** Shows a message to the user */
    private val showMessage: (UserMessage) -> Unit,
    /** The tab's chords as shown, in playing order */
    private val chordSequence: StateFlow<ChordSequence>,
    /** The tab whose chords [chordSequence] has, as transposed and simplified, for the reports; null until its content is known */
    private val followedTab: () -> ChordFollowTab?,
    /** The tab's capo fret, 0 for none */
    private val tabCapo: () -> Int,
    /** Whether the chords should be followed while the screen listens: that's the autoscroll mode in effect and it isn't paused */
    private val isFollowing: () -> Boolean,
) {
    /** What the screen shows about following and calibrating */
    data class State(
        /** Whether the microphone was refused or failed; falls back to timed autoscroll until the user picks chord following again */
        val microphoneUnavailable: Boolean = false,

        /**
         * Positions posted by a listener that has just been stopped can arrive late, so they're only
         * shown while this is true.
         */
        val listening: Boolean = false,
        /** Where chord following is in the tab, or null; see [shownFollowState] */
        val followState: ChordFollowState? = null,
        /** Calibrating chord following, or null when not */
        val calibration: ChordCalibrationUiState? = null,
        /** Whether calibrating was offered on this screen, which it is only once */
        val calibrationOffered: Boolean = false,
    ) {
        /** Where chord following is in the tab, or null while not listening */
        val shownFollowState: ChordFollowState? get() = followState.takeIf { listening }

        /** The index in the chord sequence of the chord the player is at, or null while neither following nor calibrating */
        val currentIndex: Int? get() = calibration?.eventIndex ?: shownFollowState?.eventIndex
    }

    /** The current [State] */
    private val _state = MutableStateFlow(State())

    /** What the screen shows about following and calibrating */
    val state: StateFlow<State> = _state.asStateFlow()

    /** Follows the chords while listening, or null */
    @Volatile private var listener: ChordFollowListener? = null

    /** The last chord on the screen while following, from [setLastVisible], or null if unknown */
    private var lastVisibleFollowIndex: Int? = null
    /** Listening to the microphone, or null when not listening */
    private var listenJob: Job? = null
    /** Summarizes how following goes while listening, for a session report, or null when not following */
    @Volatile private var sessionRecorder: ChordFollowSessionRecorder? = null

    /** Records the frames heard while following, for a [ChordFollowRecording]; null if this session isn't recorded */
    @Volatile private var frameRecorder: ChordFollowFrameRecorder? = null
    /** The index in the chord sequence of the chord the player was last at */
    @Volatile private var followIndex = 0
    /** When listening started, for usage metrics, or null when not listening */
    private var followStarted: TimeMark? = null
    /** How many times the followed chord changed while listening, for usage metrics */
    @Volatile private var chordsFollowed = 0
    /** Whether chord following found a key offset while listening, for usage metrics */
    @Volatile private var keyOffsetFound = false
    /** When listening, the times (since [followStarted]) the user put the position right by hand, for offering to calibrate */
    private val corrections = ArrayDeque<Long>()

    /** What's heard while calibrating, or null when not calibrating */
    private var calibrationRecording: ChordCalibrationRecording? = null
    /** The key offset the last calibration on this screen found, and the chords it was found for (it's only right for those) */
    private var calibratedKey: Pair<ChordSequence, Int>? = null

    /** Whether the screen last asked to listen rather than to stop, which it does as it's paused */
    private var screenListens = false

    /** Listens to follow the tab's chords, also as they change (it's transposed, say), until [stopListening] */
    fun startListening() {
        screenListens = true
        // the recording mustn't change while a calibration is worked out from it, which listens again once it's done
        if (_state.value.calibration?.fitting != true) startMicrophone()
    }

    /** Stops listening to the microphone, until the screen calls [startListening] again */
    fun stopListening() {
        screenListens = false
        stopMicrophone()
    }

    /** The tab's chords changed: what's heard is matched to the ones listening started with, so listens again for the new ones */
    fun onChordsChanged() {
        if (!screenListens) return
        stopMicrophone()
        startListening()
    }

    /** Stops the microphone for good, as the screen is closed; how following went is still reported */
    fun close() = stopMicrophone()

    /** The microphone was refused, so chords can't be followed until [retryMicrophone] */
    fun onMicrophoneRefused() {
        _state.update { it.copy(microphoneUnavailable = true) }
        showMessage(UserMessage(Message.ChordFollowNeedsMicrophone, isError = true))
    }

    /** Lets chords be followed again after the microphone was refused or failed */
    fun retryMicrophone() = _state.update { it.copy(microphoneUnavailable = false) }

    /** After calibrating, follows the chords again if the screen still listens and following is on */
    private fun followAgain() {
        // not from the screen's state, which may not have the calibration's end yet
        if (screenListens && isFollowing()) startMicrophone()
    }

    /** Listens to the microphone, to calibrate if that's under way and to follow the chords if not */
    private fun startMicrophone() {
        val input = audioInput ?: return
        val sequence = chordSequence.value
        if (sequence.events.isEmpty()) return
        stopMicrophone()
        calibrationRecording?.let { recording ->
            if (recording.sequence === sequence) return startRecordingCalibration(input, recording)
            // the chords changed (the tab was transposed): what was recorded doesn't match them any more
            cancelCalibration(restartListening = false)
        }

        val capo = tabCapo()
        // drop the position from the last time it listened: it's where the player was then, and
        // showing it first would scroll the tab there before the new one is known
        _state.update { it.copy(listening = true, followState = null) }
        followStarted = TimeSource.Monotonic.markNow()
        corrections.clear()
        listenJob = scope.launch(ioDispatcher) {
            try {
                val calibration = settings.current().chordFollowCalibration
                val knownKey = calibratedKey?.takeIf { it.first === sequence }?.second
                val tab = followedTab()
                val recorder = ChordFollowSessionRecorder(sequence, capo, calibration, keyFromCalibration = knownKey != null, tab = tab)
                sessionRecorder = recorder
                // read only now, after waiting for the settings: the screen sets the position as following starts
                val startIndex = followIndex.coerceIn(0, sequence.events.size - 1)
                // signed in only, as the server requires
                val frames = if (tab != null && account.signedInUid.value != null &&
                    sequence.events.size <= ChordFollowRecording.MAX_CHORDS && tabs.shouldRecordChordFollowing()
                ) {
                    ChordFollowFrameRecorder(ChordFollowRecording.FOLLOWING, sequence, capo, calibration, knownKey, startIndex, tab)
                } else {
                    null
                }
                frameRecorder = frames
                val newListener = ChordFollowListener(input, sequence, capo, startIndex, calibration, knownKey, recorder, frames)
                newListener.setLastVisible(lastVisibleFollowIndex)
                listener = newListener
                // a position set just before the listener was there to be told
                val setMeanwhile = followIndex.coerceIn(0, sequence.events.size - 1)
                if (setMeanwhile != startIndex) newListener.seek(setMeanwhile, SeekPrecision.Scrolled)
                newListener.states().collect { followState ->
                    if (followState.eventIndex != followIndex) chordsFollowed++
                    if (followState.keyOffset != null) keyOffsetFound = true
                    followIndex = followState.eventIndex
                    _state.update { it.copy(followState = followState) }
                    if (followState.struggling) offerCalibration()
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't listen to follow chords", ex)
                _state.update { it.copy(microphoneUnavailable = true) }
                showMessage(UserMessage(Message.ChordFollowMicrophoneError, isError = true))
            }
        }
    }

    /** Stops listening to the microphone, and reports how following went */
    private fun stopMicrophone() {
        val job = listenJob
        job?.cancel()
        listenJob = null
        listener = null
        sessionRecorder?.let { reportSession(it, frameRecorder, job) }
        sessionRecorder = null
        frameRecorder = null
        _state.update { it.copy(listening = false, followState = null) }
        followStarted?.let { started ->
            UsageMetrics.tabChordFollowEnded(started.elapsedNow().toDouble(DurationUnit.SECONDS), chordsFollowed, keyOffsetFound)
        }
        followStarted = null
        chordsFollowed = 0
        keyOffsetFound = false
    }

    /**
     * Once [job] (the listening) has stopped adding to [recorder], records how following went in the usage metrics and,
     * signed in (which the server requires), uploads the full report. Sessions too short to say anything aren't sent.
     */
    private fun reportSession(recorder: ChordFollowSessionRecorder, frames: ChordFollowFrameRecorder?, job: Job?) {
        val signedIn = account.signedInUid.value != null
        val sampleRate = audioInput?.sampleRate ?: 0
        tabs.reportChordFollowSession {
            job?.join()
            recorder.metrics()?.let(UsageMetrics::tabChordFollowSession)
            val instrument = settings.current().instrument.name
            val report = if (signedIn) recorder.report(sampleRate, instrument) else null
            // only sessions long enough for a report are worth replaying
            if (report != null && frames != null) tabs.queueChordFollowRecording(frames.recording(sampleRate, instrument))
            report
        }
    }

    /** Tells chord following the last chord on screen ([lastVisibleEventIndex], null if unknown), which it won't move past */
    fun setLastVisible(lastVisibleEventIndex: Int?) {
        lastVisibleFollowIndex = lastVisibleEventIndex
        listener?.setLastVisible(lastVisibleEventIndex)
    }

    /**
     * Tells chord following the player is at the chord at [eventIndex], which they tapped ([SeekPrecision.Exact]) or
     * tapped the line near ([SeekPrecision.Near]); the first chord tapped shows that a long press opens its chart.
     */
    fun onPositionTapped(eventIndex: Int, precision: SeekPrecision) {
        setPosition(eventIndex, precision)
        if (precision == SeekPrecision.Exact) showChordFollowTapTip()
    }

    /** Shows, once ever, that a long press opens a chord's chart while following, since a tap now moves the position */
    private fun showChordFollowTapTip() {
        scope.launch {
            if (settings.current().chordFollowTapTipShown) return@launch
            settings.setChordFollowTapTipShown(true)
            showMessage(UserMessage(Message.ChordFollowTapTip, long = true))
        }
    }

    /** Moves chord following (or the calibration) to the chord at [eventIndex], as sure of it as [precision] */
    fun setPosition(eventIndex: Int, precision: SeekPrecision) {
        calibrationRecording?.let { recording ->
            recording.setPosition(eventIndex)
            followIndex = recording.eventIndex
            showCalibrationProgress(recording)
            return
        }
        followIndex = eventIndex
        listener?.seek(eventIndex, precision)
        noteCorrection()
        sessionRecorder?.correction(eventIndex, precision)
        // show it at once rather than when the next audio arrives, so the tab doesn't scroll back
        // to the position it had before
        _state.update { s -> s.copy(followState = s.followState?.copy(eventIndex = eventIndex)) }
    }

    /**
     * Counts the user putting the position right by hand while following, offering to calibrate after several in a
     * short time. Not in the first seconds, when the screen sets the position itself as following starts.
     */
    private fun noteCorrection() {
        val sinceStart = followStarted?.elapsedNow()?.inWholeMilliseconds ?: return
        if (sinceStart < CORRECTIONS_IGNORED_MS) return
        corrections.addLast(sinceStart)
        while (sinceStart - corrections.first() > CORRECTIONS_WINDOW_MS) corrections.removeFirst()
        if (corrections.size >= CORRECTIONS_TO_OFFER_CALIBRATION) offerCalibration()
    }

    /** Asks the user, once per screen, whether to calibrate chord following, which isn't working well */
    private fun offerCalibration() {
        var offered = false
        _state.update {
            if (it.calibrationOffered || it.calibration != null) return@update it
            offered = true
            it.copy(calibrationOffered = true)
        }
        if (offered) {
            showMessage(UserMessage(Message.ChordFollowStruggling, action = UserMessage.Action.CalibrateChordFollowing))
            sessionRecorder?.calibrationOffered = true
            UsageMetrics.tabChordFollowCalibrationOffered()
        }
    }

    /** Starts calibrating chord following from the chord the player is on */
    fun startCalibration() {
        val sequence = chordSequence.value
        if (audioInput == null || sequence.events.isEmpty() || calibrationRecording != null) return
        sessionRecorder?.calibrationStarted = true
        stopMicrophone()
        val recording = ChordCalibrationRecording(sequence, followIndex.coerceIn(0, sequence.events.size - 1), followedTab())
        calibrationRecording = recording
        _state.update { it.copy(calibration = ChordCalibrationUiState().showing(recording), calibrationOffered = true) }
        // the microphone is already allowed: calibrating is offered while following
        startMicrophone()
    }

    /** The player moved on to the next chord while calibrating */
    fun onCalibrationNext() {
        val recording = calibrationRecording ?: return
        recording.next()
        followIndex = recording.eventIndex
        showCalibrationProgress(recording)
    }

    /** Shows where [recording] is */
    private fun showCalibrationProgress(recording: ChordCalibrationRecording) {
        _state.update { it.copy(calibration = it.calibration?.showing(recording)) }
    }

    /** This state with where [recording] is */
    private fun ChordCalibrationUiState.showing(recording: ChordCalibrationRecording): ChordCalibrationUiState {
        val events = recording.sequence.events
        return copy(
            eventIndex = recording.eventIndex,
            chord = events[recording.eventIndex].name,
            nextChord = recording.nextDifferentChord(recording.eventIndex)?.let { events[it].name },
            chordChanges = recording.chordChanges,
            canFinish = recording.canFinish,
        )
    }

    /** Stops calibrating without changing anything, going back to following if it was */
    fun onCalibrationCancel() {
        if (calibrationRecording == null || _state.value.calibration?.fitting == true) return
        UsageMetrics.tabChordFollowCalibrated("cancelled")
        cancelCalibration(restartListening = true)
    }

    /** Forgets the calibration recording; listens to follow the chords again if [restartListening] and following is on */
    private fun cancelCalibration(restartListening: Boolean) {
        stopMicrophone()
        calibrationRecording = null
        _state.update { it.copy(calibration = null) }
        if (restartListening) followAgain()
    }

    /**
     * The player has played enough: works out a calibration from what was heard, uses it if it follows what they
     * played better than the one in use, uploads what it found, and goes back to following.
     */
    fun onCalibrationDone() {
        val recording = calibrationRecording ?: return
        if (!recording.canFinish || _state.value.calibration?.fitting == true) return
        val recordingJob = listenJob
        stopMicrophone()
        _state.update { it.copy(calibration = it.calibration?.copy(fitting = true)) }
        val capo = tabCapo()
        scope.launch(ioDispatcher) {
            // the recording mustn't change while it's fitted to
            recordingJob?.join()
            val currentSettings = settings.current()
            val current = currentSettings.chordFollowCalibration
            val result = try {
                ChordFollowCalibrator.fit(recording, capo, current, audioInput?.sampleRate ?: 0, currentSettings.instrument.name)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't calibrate chord following", ex, what = "tab.chord_follow.calibrate")
                null
            }
            val message = when {
                result == null -> Message.ChordFollowCalibrationTooShort
                result.improved -> Message.ChordFollowCalibrated
                else -> Message.ChordFollowCalibrationNotBetter
            }
            if (result != null && result.improved) {
                settings.setChordFollowCalibration(result.calibration)
                calibratedKey = recording.sequence to result.keyOffset
            }
            UsageMetrics.tabChordFollowCalibrated(
                when (message) {
                    Message.ChordFollowCalibrated -> "improved"
                    Message.ChordFollowCalibrationNotBetter -> "not_better"
                    else -> "too_short"
                },
                result,
            )
            calibrationRecording = null
            _state.update { it.copy(calibration = null) }
            showMessage(UserMessage(message))
            // on the main thread, where the screen says it's paused
            scope.launch { followAgain() }
            if (result != null) uploadCalibration(result)
            recordCalibration(recording, capo, current, currentSettings.instrument.name)
        }
    }

    /**
     * Queues what was heard while calibrating with [current] as a recording, if the remote setting's share picks it; only when signed in,
     * which the server requires. Its moves say which chord the player was on, so it's the recordings' best ground truth.
     */
    private suspend fun recordCalibration(recording: ChordCalibrationRecording, capo: Int, current: ChordFollowCalibration, instrument: String) {
        if (account.signedInUid.value == null || recording.sequence.events.size > ChordFollowRecording.MAX_CHORDS) return
        if (!tabs.shouldRecordChordFollowing()) return
        val frames = ChordFollowFrameRecorder.ofCalibration(recording, capo, current, audioInput?.sampleRate ?: 0, instrument) ?: return
        tabs.queueChordFollowRecording(frames)
    }

    /**
     * Uploads what [result] found, as a new report, so the defaults can be improved; only when signed in, which the
     * server requires. A failure only means it's not sent.
     */
    private suspend fun uploadCalibration(result: ChordFollowCalibrationResult) {
        if (account.signedInUid.value == null) return
        try {
            tabs.reportChordFollowCalibration(result.report)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't upload a chord following calibration", ex, what = "tab.chord_follow.calibration_upload")
        }
    }

    /** Records what the microphone hears into [recording], continuing its clock after any earlier recording */
    private fun startRecordingCalibration(input: AudioInput, recording: ChordCalibrationRecording) {
        _state.update { it.copy(listening = true) }
        listenJob = scope.launch(ioDispatcher) {
            try {
                // listening stops while the screen is away; carry on the clock so the chord changes stay in order
                val startMs = (recording.lastTimeMs ?: 0L) + 1
                ChordFollowListener.chromaFrames(input, ChordFollowCalibrator.QUIETEST_RMS).collect { (frame, timeMs) ->
                    recording.add(frame, startMs + timeMs)
                    if (recording.canFinish != _state.value.calibration?.canFinish) showCalibrationProgress(recording)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't listen to calibrate chord following", ex)
                calibrationRecording = null
                _state.update { it.copy(calibration = null, microphoneUnavailable = true) }
                showMessage(UserMessage(Message.ChordFollowMicrophoneError, isError = true))
            }
        }
    }
}
