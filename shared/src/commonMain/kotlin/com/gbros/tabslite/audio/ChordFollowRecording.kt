package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * What the microphone heard while following chords or calibrating, frame by frame, with where the player said they
 * were, so a new version of following can be replayed on it before it's released. It holds no audio: each frame is the
 * pitch content [ChromaExtractor] worked out, down to [floorRms] whatever the calibration's threshold.
 */
class ChordFollowRecording(
    /** [ChordFollowRecording.FORMAT_VERSION] when it was made: how [frames] are encoded */
    val formatVersion: Int,
    /** [FOLLOWING], or [CALIBRATION], whose [events] say which chord the player was on */
    val kind: String,
    /** Frames quieter than this RMS level have no chroma; the calibration's own threshold is usually higher */
    val floorRms: Double,
    /** [ChordFollowCalibration.DEFAULTS_VERSION] when it was made */
    val defaultsVersion: Int,
    /** The calibration in use */
    val calibration: ChordFollowCalibration,
    /** The tab's capo fret */
    val capo: Int,
    /** The key offset known from calibrating on this tab, so following didn't search for it; null if it searched or calibrating */
    val knownKeyOffset: Int?,
    /** The chord the player started on (index into [chordNames]) */
    val startIndex: Int,
    /** The microphone's sample rate, in Hz */
    val sampleRate: Int,
    /** The instrument the user picked in the settings ([com.gbros.tabslite.data.chord.Instrument] name) */
    val instrument: String,
    /** The tab followed */
    val tab: ChordFollowTab,
    /** The name of each chord followed, as shown, in the tab's order */
    val chordNames: List<String>,
    /** The line of the tab each of [chordNames] is on */
    val chordLines: List<Int>,
    /** Indexes into [chordNames] of the first chord after each section header */
    val sectionStarts: List<Int>,
    /** How many frames [frames] holds */
    val frameCount: Int,
    /** The frames, encoded as [decodeFrames] reads them */
    val frames: ByteArray,
    /** The player's taps and scrolls, changes to the last chord on screen, or calibration's moves; at most [MAX_EVENTS] */
    val events: List<Event>,
    /** How many events were left out past [MAX_EVENTS] */
    val eventsDropped: Int,
) {
    /** Something other than the sound, applied just before the frame heard at [atMs] (after it, for [POSITION]) */
    data class Event(
        /** When, in ms on the frames' clock */
        val atMs: Long,
        /** The chord moved to, or for [VISIBLE] the last chord on screen (-1 if unknown) */
        val index: Int,
        /** [VISIBLE], [POSITION], or the [SeekPrecision] name of a move by the player while following */
        val kind: String,
    )

    /** A frame as [decodeFrames] reads it back */
    data class RecordedFrame(
        /** What was heard */
        val frame: ChromaFrame,
        /** When, in ms */
        val timeMs: Long,
        /** The chord following was on after it, or null when calibrating */
        val followedIndex: Int?,
    )

    /**
     * This recording as the file uploaded: a one-line JSON header of everything but the frames, a newline, then
     * [frames] as they are; [fromFile] reads it back
     */
    fun toFile(): ByteArray {
        val header = buildJsonObject {
            put("formatVersion", formatVersion)
            put("kind", kind)
            put("floorRms", floorRms)
            put("defaultsVersion", defaultsVersion)
            put("calibration", calibration.toJson())
            put("capo", capo)
            put("knownKeyOffset", knownKeyOffset)
            put("startIndex", startIndex)
            put("sampleRate", sampleRate)
            put("instrument", instrument)
            put("tabId", tab.tabId)
            put("transpose", tab.transpose)
            put("simplified", tab.simplified)
            put("chordNames", JsonArray(chordNames.map(::JsonPrimitive)))
            put("chordLines", JsonArray(chordLines.map(::JsonPrimitive)))
            put("sectionStarts", JsonArray(sectionStarts.map(::JsonPrimitive)))
            put("frameCount", frameCount)
            put("events", JsonArray(events.map { buildJsonObject { put("atMs", it.atMs); put("index", it.index); put("kind", it.kind) } }))
            put("eventsDropped", eventsDropped)
        }
        return header.toString().encodeToByteArray() + '\n'.code.toByte() + frames
    }

    companion object {
        /** The extension of [toFile]'s files */
        const val FILE_EXTENSION = "tlcf"

        /** The recording in [file], as [toFile] wrote it */
        fun fromFile(file: ByteArray): ChordFollowRecording {
            val newline = file.indexOf('\n'.code.toByte())
            require(newline >= 0) { "No header in the recording" }
            val header = Json.parseToJsonElement(file.copyOfRange(0, newline).decodeToString()).jsonObject
            fun int(key: String) = header.getValue(key).jsonPrimitive.int
            fun ints(key: String) = header.getValue(key).jsonArray.map { it.jsonPrimitive.int }
            return ChordFollowRecording(
                formatVersion = int("formatVersion"),
                kind = header.getValue("kind").jsonPrimitive.content,
                floorRms = header.getValue("floorRms").jsonPrimitive.double,
                defaultsVersion = int("defaultsVersion"),
                calibration = ChordFollowCalibration.fromJson(header.getValue("calibration").jsonObject),
                capo = int("capo"),
                knownKeyOffset = header.getValue("knownKeyOffset").jsonPrimitive.intOrNull,
                startIndex = int("startIndex"),
                sampleRate = int("sampleRate"),
                instrument = header.getValue("instrument").jsonPrimitive.content,
                tab = ChordFollowTab(
                    header.getValue("tabId").jsonPrimitive.content,
                    int("transpose"),
                    header.getValue("simplified").jsonPrimitive.boolean,
                ),
                chordNames = header.getValue("chordNames").jsonArray.map { it.jsonPrimitive.content },
                chordLines = ints("chordLines"),
                sectionStarts = ints("sectionStarts"),
                frameCount = int("frameCount"),
                frames = file.copyOfRange(newline + 1, file.size),
                events = header.getValue("events").jsonArray.map {
                    val event = it.jsonObject
                    Event(event.getValue("atMs").jsonPrimitive.long, event.getValue("index").jsonPrimitive.int, event.getValue("kind").jsonPrimitive.content)
                },
                eventsDropped = int("eventsDropped"),
            )
        }

        /** The version of the frame encoding; change it with any change to [encodeFrame] */
        const val FORMAT_VERSION = 2

        /** [kind] of a recording made while following */
        const val FOLLOWING = "following"

        /** [kind] of a recording made while calibrating */
        const val CALIBRATION = "calibration"

        /** [Event.kind] of a calibration's moves: the player said they're on [Event.index] from the frame after [Event.atMs] */
        const val POSITION = "position"

        /** The quietest frames recorded with chroma, as calibrating listens, so replays can try lower thresholds */
        const val FLOOR_RMS = ChordFollowCalibrator.QUIETEST_RMS

        /** [Event.kind] for a change to the last chord on screen */
        const val VISIBLE = "visible"

        /** Frames past this many ms aren't recorded, so a recording stays well under Firestore's 1 MiB document limit */
        const val MAX_MS = 600_000L

        /** At most this many events are kept */
        const val MAX_EVENTS = 2000

        /** Tabs with more chords than this aren't recorded, so the chord lists stay small */
        const val MAX_CHORDS = 2000

        /** Bytes each frame takes in [frames] */
        const val FRAME_BYTES = 2 + 12 + 2 + 2 + 1 + 2 + 2 + ChromaExtractor.OCTAVE_BANDS + 2

        /** [encodeFrame]'s followed index for none */
        private const val NO_INDEX = 0xFFFF

        /** Decades below 1 that levels are encoded down to; quieter is encoded as the quietest */
        private const val LEVEL_DECADES_BELOW = 10.0

        /** Decades above 1 that levels are encoded up to */
        private const val LEVEL_DECADES_ABOVE = 4.0

        /** Appends [frame], heard [dtMs] after the one before with following then on [followedIndex] (null if not following), to [out] */
        internal fun encodeFrame(out: ByteBuffer, frame: ChromaFrame, dtMs: Long, followedIndex: Int?) {
            out.u16(dtMs.coerceIn(0, 0xFFFF).toInt())
            for (i in 0 until 12) out.u8(unit(frame.chroma[i]))
            out.u16(level(frame.rms))
            out.u16(level(frame.flux))
            out.u8(unit(frame.flatness))
            out.u16((frame.lowestHz * 10).roundToInt().coerceIn(0, 0xFFFF))
            out.u16((frame.highestHz * 10).roundToInt().coerceIn(0, 0xFFFF))
            for (i in 0 until ChromaExtractor.OCTAVE_BANDS) out.u8(unit(frame.octaveEnergy.getOrElse(i) { 0.0 }))
            out.u16(followedIndex?.takeIf { it in 0 until NO_INDEX } ?: NO_INDEX)
        }

        /** The frames in [bytes] as [ChordFollowFrameRecorder] encoded them in [FORMAT_VERSION] */
        fun decodeFrames(bytes: ByteArray): List<RecordedFrame> {
            val frames = ArrayList<RecordedFrame>(bytes.size / FRAME_BYTES)
            var at = 0
            var timeMs = 0L
            fun u8() = bytes[at++].toInt() and 0xFF
            fun u16() = u8() or (u8() shl 8)
            while (at + FRAME_BYTES <= bytes.size) {
                timeMs += u16()
                val chroma = DoubleArray(12) { u8() / 255.0 }
                val rms = fromLevel(u16())
                val flux = fromLevel(u16())
                val flatness = u8() / 255.0
                val lowestHz = u16() / 10.0
                val highestHz = u16() / 10.0
                val octaveEnergy = DoubleArray(ChromaExtractor.OCTAVE_BANDS) { u8() / 255.0 }
                val followed = u16().takeIf { it != NO_INDEX }
                frames += RecordedFrame(ChromaFrame(chroma, rms, flux, flatness, lowestHz, highestHz, octaveEnergy), timeMs, followed)
            }
            return frames
        }

        /** [value] 0..1 as a byte */
        private fun unit(value: Double): Int = (value.coerceIn(0.0, 1.0) * 255).roundToInt()

        /** [value] on a log scale as 16 bits: 0 for none, then 1e-10 up to 1e4 */
        private fun level(value: Double): Int {
            if (value <= 0.0) return 0
            val decades = (log10(value) + LEVEL_DECADES_BELOW).coerceIn(0.0, LEVEL_DECADES_BELOW + LEVEL_DECADES_ABOVE)
            return 1 + (decades / (LEVEL_DECADES_BELOW + LEVEL_DECADES_ABOVE) * 0xFFFE).roundToInt()
        }

        /** The value [level] encoded as [encoded] */
        private fun fromLevel(encoded: Int): Double =
            if (encoded == 0) 0.0 else 10.0.pow((encoded - 1) / 0xFFFE.toDouble() * (LEVEL_DECADES_BELOW + LEVEL_DECADES_ABOVE) - LEVEL_DECADES_BELOW)
    }
}

/** This calibration as JSON, with the field names Firestore's reports use */
private fun ChordFollowCalibration.toJson(): JsonObject = buildJsonObject {
    put("minRms", minRms)
    put("maxFlatness", maxFlatness)
    put("minMatch", minMatch)
    put("sharpness", sharpness)
    put("rootWeight", rootWeight)
    put("toneWeight", toneWeight)
    put("extensionWeight", extensionWeight)
    put("fifthAboveWeight", fifthAboveWeight)
    put("majorThirdAboveWeight", majorThirdAboveWeight)
}

/** The calibration [json] holds, as [toJson] wrote it */
private fun ChordFollowCalibration.Companion.fromJson(json: JsonObject): ChordFollowCalibration {
    fun value(key: String) = json.getValue(key).jsonPrimitive.double
    return ChordFollowCalibration(
        minRms = value("minRms"),
        maxFlatness = value("maxFlatness"),
        minMatch = value("minMatch"),
        sharpness = value("sharpness"),
        rootWeight = value("rootWeight"),
        toneWeight = value("toneWeight"),
        extensionWeight = value("extensionWeight"),
        fifthAboveWeight = value("fifthAboveWeight"),
        majorThirdAboveWeight = value("majorThirdAboveWeight"),
    )
}

/** A growable little-endian byte buffer */
internal class ByteBuffer(initialCapacity: Int) {
    /** The bytes, of which the first [size] are written */
    private var bytes = ByteArray(initialCapacity)

    /** How many bytes are written */
    var size = 0
        private set

    /** Appends the low 8 bits of [value] */
    fun u8(value: Int) {
        if (size == bytes.size) bytes = bytes.copyOf(maxOf(16, bytes.size * 2))
        bytes[size++] = value.toByte()
    }

    /** Appends the low 16 bits of [value], low byte first */
    fun u16(value: Int) {
        u8(value)
        u8(value shr 8)
    }

    /** The bytes written */
    fun toByteArray(): ByteArray = bytes.copyOf(size)
}

/**
 * Records what [ChordFollowListener] hears and is told, for a [ChordFollowRecording]. Everything but [recording] is
 * called from the thread listening; call [recording] only once listening has stopped.
 */
class ChordFollowFrameRecorder(
    /** [ChordFollowRecording.FOLLOWING] or [ChordFollowRecording.CALIBRATION] */
    private val kind: String,
    /** The chords being followed */
    private val sequence: ChordSequence,
    /** The tab's capo fret */
    private val capo: Int,
    /** The calibration following uses */
    private val calibration: ChordFollowCalibration,
    /** The key offset known from calibrating, or null */
    private val knownKeyOffset: Int?,
    /** The chord following starts on */
    private val startIndex: Int,
    /** The tab followed */
    private val tab: ChordFollowTab,
) {
    /** The encoded frames; about 7 minutes' worth to start with */
    private val frames = ByteBuffer(ChordFollowRecording.FRAME_BYTES * 10_000)

    /** How many frames are in [frames] */
    private var frameCount = 0

    /** When the last frame recorded was heard, in ms */
    private var lastTimeMs = 0L

    /** The events so far */
    private val events = mutableListOf<ChordFollowRecording.Event>()

    /** Events left out past [ChordFollowRecording.MAX_EVENTS] */
    private var eventsDropped = 0

    /** The last chord on screen last recorded, or null before any */
    private var lastVisible: Int? = null

    /** Whether [ChordFollowRecording.MAX_MS] has passed, so nothing more is recorded */
    private var full = false

    /** Records the frame heard at [timeMs], after which following was on [followedIndex] (null if not following) */
    fun add(frame: ChromaFrame, timeMs: Long, followedIndex: Int? = null) {
        if (full) return
        if (timeMs > ChordFollowRecording.MAX_MS) {
            full = true
            return
        }
        ChordFollowRecording.encodeFrame(frames, frame, timeMs - lastTimeMs, followedIndex)
        lastTimeMs = timeMs
        frameCount++
    }

    /** The player moved following to [eventIndex] with [precision], applied before the frame heard at [timeMs] */
    fun seek(timeMs: Long, eventIndex: Int, precision: SeekPrecision) = event(timeMs, eventIndex, precision.name)

    /** While calibrating, the player said they're on [eventIndex] from the frame after the one heard at [timeMs] */
    fun position(timeMs: Long, eventIndex: Int) = event(timeMs, eventIndex, ChordFollowRecording.POSITION)

    /** The last chord on screen is [eventIndex] (-1 if unknown) from the frame heard at [timeMs]; only changes are kept */
    fun lastVisible(timeMs: Long, eventIndex: Int) {
        if (eventIndex == lastVisible) return
        lastVisible = eventIndex
        event(timeMs, eventIndex, ChordFollowRecording.VISIBLE)
    }

    /** Keeps an event, unless there are already [ChordFollowRecording.MAX_EVENTS] or recording has stopped */
    private fun event(timeMs: Long, index: Int, kind: String) {
        if (full) return
        if (events.size >= ChordFollowRecording.MAX_EVENTS) eventsDropped++ else events += ChordFollowRecording.Event(timeMs, index, kind)
    }

    /** What was recorded, with the microphone's [sampleRate] (Hz) and the [instrument] picked */
    fun recording(sampleRate: Int, instrument: String) = ChordFollowRecording(
        formatVersion = ChordFollowRecording.FORMAT_VERSION,
        kind = kind,
        floorRms = ChordFollowRecording.FLOOR_RMS,
        defaultsVersion = ChordFollowCalibration.DEFAULTS_VERSION,
        calibration = calibration,
        capo = capo,
        knownKeyOffset = knownKeyOffset,
        startIndex = startIndex,
        sampleRate = sampleRate,
        instrument = instrument,
        tab = tab,
        chordNames = sequence.events.map { it.name },
        chordLines = sequence.events.map { it.line },
        sectionStarts = sequence.sectionStarts,
        frameCount = frameCount,
        frames = frames.toByteArray(),
        events = events.toList(),
        eventsDropped = eventsDropped,
    )

    companion object {
        /**
         * A recording of [calibration]'s frames and the player's moves while calibrating with [calibrationInUse], or null
         * without the tab; [sampleRate] in Hz, [instrument] as picked in the settings
         */
        fun ofCalibration(
            calibration: ChordCalibrationRecording,
            capo: Int,
            calibrationInUse: ChordFollowCalibration,
            sampleRate: Int,
            instrument: String,
        ): ChordFollowRecording? {
            val tab = calibration.tab ?: return null
            val changes = calibration.changes
            // moves before the first frame just set where the player starts
            val startIndex = changes.last { it.first == Long.MIN_VALUE }.second
            val recorder = ChordFollowFrameRecorder(
                ChordFollowRecording.CALIBRATION, calibration.sequence, capo, calibrationInUse, null, startIndex, tab,
            )
            var next = changes.indexOfFirst { it.first != Long.MIN_VALUE }.let { if (it < 0) changes.size else it }
            for ((frame, timeMs) in calibration.frames) {
                while (next < changes.size && changes[next].first < timeMs) {
                    recorder.position(changes[next].first, changes[next].second)
                    next++
                }
                recorder.add(frame, timeMs)
            }
            for ((timeMs, index) in changes.drop(next)) recorder.position(timeMs, index)
            return recorder.recording(sampleRate, instrument)
        }
    }
}
