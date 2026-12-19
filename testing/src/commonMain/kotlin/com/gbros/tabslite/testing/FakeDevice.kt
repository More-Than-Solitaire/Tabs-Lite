package com.gbros.tabslite.testing

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.DocumentFiles
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.io.IOException
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * The files on the device that the user can pick to import from or export to, by name
 */
class FakeDocuments : DocumentFiles {
    private val files = mutableMapOf<String, ByteArray>()

    /**
     * Documents that can't be written (a full or removed drive)
     */
    val unwritable = mutableSetOf<String>()

    /**
     * Put a file holding [text] on the device, as if the user had saved it there, and return the name the file picker gives for it
     */
    fun add(name: String, text: String): String {
        files[name] = text.encodeToByteArray()
        return name
    }

    /**
     * Create an empty file, as the system file picker does when the user picks where to save one, and return its name
     */
    fun create(name: String): String {
        files[name] = ByteArray(0)
        return name
    }

    fun exists(name: String): Boolean = name in files

    fun text(name: String): String? = files[name]?.decodeToString()

    override fun readText(document: String): String? = files[document]?.decodeToString()

    override fun write(document: String, bytes: ByteArray) {
        if (document in unwritable) throw IOException("Fake device: can't write $document")
        files[document] = bytes
    }

    override fun delete(document: String) {
        files.remove(document)
    }
}

/**
 * Writes a stand-in for a tab's PDF: its title, notation and content as text, so tests can see what would be in it
 */
class FakeTabPdfWriter : TabPdfWriter {
    /**
     * Whether laying the PDF out fails
     */
    var failing = false

    override fun write(title: String, transposedContent: String, notation: ChordNotation): ByteArray {
        if (failing) throw IllegalStateException("Fake PDF writer failed")
        return "PDF $title ($notation)\n$transposedContent".encodeToByteArray()
    }
}

/**
 * The microphone. It hears silence (or [toneHz], or what [hearNoise] queues) until the test stops it with [failing].
 */
class FakeMicrophone : AudioInput {
    /**
     * Whether the microphone can't be opened
     */
    var failing = false

    /**
     * How many times something has started listening
     */
    var timesOpened = 0
        private set

    /**
     * A pure tone each listener hears briefly ([TONE_WINDOWS] windows) when it starts listening,
     * before silence, or null to hear only silence
     */
    var toneHz: Double? = null

    override val sampleRate: Int = 48_000

    /** Seconds of noise queued by [hearNoise] that no listener has heard yet */
    private val noise = Channel<Double>(Channel.UNLIMITED)

    /** Makes whoever is listening (or listens next) hear [seconds] of loud white noise, then silence again */
    fun hearNoise(seconds: Double) {
        noise.trySend(seconds)
    }

    /** Makes the noise the same in every test run */
    private val random = Random(7)

    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
        timesOpened++
        if (failing) throw IllegalStateException("Fake microphone couldn't be opened")
        toneHz?.let { hz ->
            repeat(TONE_WINDOWS) { window ->
                emit(FloatArray(windowSize) { i -> (0.5 * sin(2 * PI * hz * (window * hopSize + i) / sampleRate)).toFloat() })
            }
        }
        for (seconds in noise) {
            repeat((seconds * sampleRate / hopSize).toInt()) {
                emit(FloatArray(windowSize) { random.nextFloat() - 0.5f })
            }
        }
        awaitCancellation()
    }

    companion object {
        const val TONE_WINDOWS = 8
    }
}

/**
 * The speaker, for the tuner's reference tones: what it's playing, and how many tones it has played
 */
class FakeSpeaker : AudioOutput {
    /**
     * The samples of the tone playing, if any
     */
    var playing: FloatArray? = null
        private set
    var tonesPlayed = 0
        private set

    override fun play(samples: FloatArray, sampleRate: Int) {
        playing = samples
        tonesPlayed++
    }

    override fun stop() {
        playing = null
    }
}
