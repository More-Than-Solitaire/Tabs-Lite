package com.gbros.tabslite.testing

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.DocumentFolders
import com.gbros.tabslite.utilities.FolderItem
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.io.IOException
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * The files on the device that the user can pick to import from or export to, by name, and the folders they're in, whose
 * files are named by their path (`Gig/Creep.cho`)
 */
class FakeDocuments : DocumentFiles, DocumentFolders {
    private val files = mutableMapOf<String, ByteArray>()

    /** The folders, by path */
    private val folders = mutableSetOf<String>()

    /** Folders that can't be listed, or have anything created in them */
    val lockedFolders = mutableSetOf<String>()

    /** Called with each file's name before it's read, for something to happen in the middle of an import */
    var onRead: (String) -> Unit = {}

    /** Makes the folder at [path], if there's none, and returns what the folder picker gives for it */
    fun addFolder(path: String): String {
        folders += path
        return path
    }

    /** The paths of the files in the folder at [path] and its subfolders, sorted */
    fun filesIn(path: String): List<String> = files.keys.filter { it.startsWith("$path/") }.sorted()

    override fun name(folder: String): String? = folder.substringAfterLast('/')

    override fun list(folder: String): List<FolderItem> {
        if (folder in lockedFolders || folder !in folders) throw IOException("Fake device: can't list $folder")
        fun Collection<String>.inFolder() = filter { it.startsWith("$folder/") && '/' !in it.removePrefix("$folder/") }
        return folders.inFolder().map { FolderItem(it, name(it)!!, isFolder = true) } +
            files.keys.inFolder().map { FolderItem(it, name(it)!!, isFolder = false, size = files.getValue(it).size.toLong()) }
    }

    override fun createFolder(parent: String, name: String): String {
        if (parent in lockedFolders) throw IOException("Fake device: can't write to $parent")
        val path = "$parent/$name"
        return addFolder(if (path in folders) "$path (1)" else path)
    }

    override fun createFile(folder: String, name: String, mimeType: String): String {
        check(name.none { it in "/:*?\"<>|" }) { "Fake device: $name isn't a file name" }
        return create("$folder/$name")
    }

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

    override fun readText(document: String): String? {
        onRead(document)
        return files[document]?.decodeToString()
    }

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

    /** How many are listening now, 0 while the microphone is off */
    var openCount = 0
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
        openCount++
        try {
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
        } finally {
            openCount--
        }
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
