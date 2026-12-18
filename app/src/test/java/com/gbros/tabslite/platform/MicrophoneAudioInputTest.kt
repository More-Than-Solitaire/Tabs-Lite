package com.gbros.tabslite.platform

import android.annotation.SuppressLint
import android.media.AudioRecord
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowAudioRecord
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
class MicrophoneAudioInputTest {
    /**
     * Every [AudioRecord] that has been read from, oldest first
     */
    private val records = CopyOnWriteArrayList<AudioRecord>()

    /**
     * Whether a recording started reading while an older one was still open
     */
    private val overlapped = AtomicBoolean(false)

    @After
    fun tearDown() = ShadowAudioRecord.clearSource()

    @SuppressLint("MissingPermission") // AudioRecord doesn't check it under Robolectric
    @Test
    fun aNewRecordingWaitsUntilTheLastOneIsReleased() = runBlocking {
        ShadowAudioRecord.setSourceProvider { record ->
            if (records.addIfAbsent(record) && records.any { it !== record && it.state != AudioRecord.STATE_UNINITIALIZED }) {
                overlapped.set(true)
            }
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInFloatArray(audioData: FloatArray, offsetInFloats: Int, sizeInFloats: Int, isBlocking: Boolean): Int {
                    // reading blocks until the samples have been recorded
                    Thread.sleep(READ_MS)
                    return sizeInFloats
                }
            }
        }
        // the tuner and the tab screen each have their own
        val first = MicrophoneAudioInput(ApplicationProvider.getApplicationContext())
        val second = MicrophoneAudioInput(ApplicationProvider.getApplicationContext())

        withTimeout(10_000) {
            val listening = launch(Dispatchers.Default) { first.windows(WINDOW, HOP).collect { } }
            while (records.isEmpty()) delay(5)
            // stopping and starting again at once, as the screens do when the chords or tuning change
            listening.cancel()
            second.windows(WINDOW, HOP).first()
            listening.join()
        }

        assertEquals(2, records.size)
        assertFalse("The second recording started before the first was released", overlapped.get())
    }

    private companion object {
        const val WINDOW = 4096
        const val HOP = 1024
        const val READ_MS = 50L
    }
}
