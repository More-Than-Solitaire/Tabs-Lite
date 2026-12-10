package com.gbros.tabslite.testing

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.DocumentFiles
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.io.IOException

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
 * The microphone. It hears silence until the test stops it with [failing].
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

    override val sampleRate: Int = 48_000

    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = flow {
        timesOpened++
        if (failing) throw IllegalStateException("Fake microphone couldn't be opened")
        awaitCancellation()
    }
}
