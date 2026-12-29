package com.gbros.tabslite.data

import com.gbros.tabslite.audio.ChordFollowCalibration
import com.gbros.tabslite.audio.ChordFollowRecording
import com.gbros.tabslite.audio.ChordFollowTab
import com.gbros.tabslite.testing.FakeChordFollowRecordingStore
import com.gbros.tabslite.testing.FakeNetworkConditions
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.withRecordedReports
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Tests of which recordings [ChordFollowUploads] keeps and when it uploads them */
@OptIn(ExperimentalCoroutinesApi::class)
class ChordFollowUploadsTest {
    /** A connection that starts metered */
    private val network = FakeNetworkConditions()
    /** Where the recordings end up */
    private val stored = FakeChordFollowRecordingStore()
    /** Whether uploads fail as when the server has a problem */
    private var serverFails = false

    /** The uploads under test, running in [scope] */
    private fun uploads(scope: CoroutineScope) = ChordFollowUploads(
        FakeTabsBackend(),
        scope,
        network = network,
        recordingStore = object : ChordFollowRecordingStore {
            override suspend fun upload(name: String, file: ByteArray) = if (serverFails) error("server problem") else stored.upload(name, file)
        },
    )

    /** An empty recording of the tab [tabId] */
    private fun recording(tabId: String) = ChordFollowRecording(
        formatVersion = ChordFollowRecording.FORMAT_VERSION,
        kind = ChordFollowRecording.FOLLOWING,
        floorRms = 0.0,
        defaultsVersion = ChordFollowCalibration.DEFAULTS_VERSION,
        calibration = ChordFollowCalibration.DEFAULT,
        capo = 0,
        knownKeyOffset = null,
        startIndex = 0,
        sampleRate = 48_000,
        instrument = "Guitar",
        tab = ChordFollowTab(tabId = tabId, transpose = 0, simplified = false),
        chordNames = listOf("C"),
        chordLines = listOf(0),
        sectionStarts = emptyList(),
        frameCount = 0,
        frames = ByteArray(0),
        events = emptyList(),
        eventsDropped = 0,
    )

    /** The tabs whose recordings were uploaded, in order */
    private fun uploadedTabs() = stored.recordings.map { it.tab.tabId }

    @Test
    fun onlyTheLatestThreeRecordingsWaitForAnUnmeteredConnection() = runTest {
        withRecordedReports { reports ->
            val uploads = uploads(backgroundScope)
            for (tab in listOf("t1", "t2", "t3", "t4")) uploads.queueRecording(recording(tab))
            runCurrent()
            assertEquals(emptyList(), uploadedTabs())

            network.unmetered.value = true
            runCurrent()

            assertEquals(listOf("t2", "t3", "t4"), uploadedTabs())
            assertEquals(0, reports.exceptions.size)
        }
    }

    @Test
    fun aRecordingThatCouldntBeUploadedIsTriedAgainWithTheNext() = runTest {
        withRecordedReports { reports ->
            network.unmetered.value = true
            serverFails = true
            val uploads = uploads(backgroundScope)
            uploads.queueRecording(recording("t1"))
            runCurrent()
            assertEquals(1, reports.exceptions.size)

            serverFails = false
            uploads.queueRecording(recording("t2"))
            runCurrent()

            assertEquals(listOf("t1", "t2"), uploadedTabs())
        }
    }
}
