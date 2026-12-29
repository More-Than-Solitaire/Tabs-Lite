package com.gbros.tabslite.data

import com.gbros.tabslite.audio.ChordFollowCalibrationReport
import com.gbros.tabslite.audio.ChordFollowRecording
import com.gbros.tabslite.audio.ChordFollowSessionReport
import com.gbros.tabslite.data.sync.withWriteTimeout
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.NetworkConditions
import com.gbros.tabslite.utilities.RemoteSettings
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.secureRandomBytes
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Uploads how chord following and its calibration went, and recordings of some sessions, to improve following */
class ChordFollowUploads(
    /** Where the reports are sent */
    private val backend: TabsBackend,
    /** For uploads that must finish after the screen that started them closes */
    private val scope: CoroutineScope,
    /** How many chord following sessions to record frame by frame */
    private val remoteSettings: RemoteSettings = RemoteSettings.None,
    /** When recordings may be uploaded */
    private val network: NetworkConditions = NetworkConditions.Unknown,
    /** Where recordings are uploaded */
    private val recordingStore: ChordFollowRecordingStore = ChordFollowRecordingStore.None,
    /** Picks which sessions are recorded */
    private val random: Random = Random,
) {
    /** Uploads what a chord following calibration found as a new report, to improve the defaults; signed in only, and nothing in foss */
    suspend fun reportCalibration(report: ChordFollowCalibrationReport) =
        withWriteTimeout { backend.addChordFollowCalibration(report) }

    /**
     * Uploads how a stretch of chord following went, in the app's scope so closing the tab doesn't cancel it: [build]
     * returns the report, or null if there's nothing worth sending. Signed in only; a failure only means it's not sent.
     */
    fun reportSession(build: suspend () -> ChordFollowSessionReport?) {
        scope.launch {
            try {
                val report = build() ?: return@launch
                withWriteTimeout { backend.addChordFollowSession(report) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't upload a chord following session", ex, what = "tab.chord_follow.session_upload")
            }
        }
    }

    /** Recordings waiting for a connection that isn't metered, oldest first; at most [MAX_PENDING_RECORDINGS] */
    private val pendingRecordings = mutableListOf<ChordFollowRecording>()

    /** Guards [pendingRecordings], and makes uploads run one at a time */
    private val recordingsLock = Mutex()

    /** Whether the uploads waiting for a connection that isn't metered have been started */
    private val recordingUploadsStarted = AtomicBoolean(false)

    /** Whether to record the chord following session starting now frame by frame, as the remote setting's share picks */
    fun shouldRecord(): Boolean = random.nextDouble() * 100 < remoteSettings.chordFollowRecordingPercent

    /**
     * Uploads [recording] in the background once the device is on a connection that isn't metered, as long as the app
     * runs; signed in only. Only the latest [MAX_PENDING_RECORDINGS] wait, since each is up to about half a megabyte.
     */
    suspend fun queueRecording(recording: ChordFollowRecording) {
        recordingsLock.withLock {
            pendingRecordings += recording
            while (pendingRecordings.size > MAX_PENDING_RECORDINGS) pendingRecordings.removeAt(0)
        }
        if (recordingUploadsStarted.compareAndSet(expectedValue = false, newValue = true)) {
            scope.launch { network.unmetered.collect { if (it) uploadRecordings() } }
        } else if (network.unmetered.value) {
            scope.launch { uploadRecordings() }
        }
    }

    /** Uploads the recordings waiting, oldest first, stopping at the first failure so they're tried again later */
    private suspend fun uploadRecordings() = recordingsLock.withLock {
        while (pendingRecordings.isNotEmpty() && network.unmetered.value) {
            try {
                val name = secureRandomBytes(16).toHexString() + "." + ChordFollowRecording.FILE_EXTENSION
                withWriteTimeout { recordingStore.upload(name, pendingRecordings.first().toFile()) }
                pendingRecordings.removeAt(0)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: AccessDeniedException) {
                // signed out since it was recorded: it would be refused every time
                AppLog.w(TAG, "A chord following recording was refused, so it's dropped: ${ex.message}")
                pendingRecordings.removeAt(0)
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't upload a chord following recording", ex, what = "tab.chord_follow.recording_upload")
                break
            }
        }
    }

    private companion object {
        /** At most this many recordings wait to be uploaded */
        const val MAX_PENDING_RECORDINGS = 3
    }
}
