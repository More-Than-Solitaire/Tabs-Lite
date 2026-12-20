package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.tuner.Note
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Tests of [ChromaExtractor] */
class ChromaExtractorTest {
    /** Sample rate of the synthesized audio, in Hz */
    private val sampleRate = 48000
    /** Samples in each analyzed window */
    private val size = ChromaExtractor.DEFAULT_WINDOW_SIZE

    /** One window of [midiNotes] sounding together, each with a few harmonics, like a sustained instrument */
    private fun tones(midiNotes: List<Int>): FloatArray {
        val harmonics = doubleArrayOf(0.5, 0.3, 0.2, 0.1)
        return FloatArray(size) { i ->
            var v = 0.0
            for (midi in midiNotes) {
                val hz = Note.frequency(midi)
                for (h in harmonics.indices) v += harmonics[h] * sin(2 * PI * hz * (h + 1) * i / sampleRate + midi + h)
            }
            (v * 0.1).toFloat()
        }
    }

    /** One window of [midiNotes] strummed on a [SyntheticGuitar], starting 100 ms after the strum */
    private fun strum(midiNotes: List<Int>): FloatArray {
        val out = FloatArray(size + sampleRate / 10)
        SyntheticGuitar(sampleRate).strum(out, 0, midiNotes)
        return out.copyOfRange(sampleRate / 10, out.size)
    }

    /** The [count] loudest pitch classes in [chroma] (0 is C) */
    private fun topPitchClasses(chroma: DoubleArray, count: Int): Set<Int> =
        chroma.indices.sortedByDescending { chroma[it] }.take(count).toSet()

    /** Which of [chords] matches [chroma] best by [ChordTemplate.match], using each chord's root position voicing */
    private fun bestChord(chroma: DoubleArray, chords: List<String>): String = chords.maxBy { name ->
        val voicing = PianoChord.voicings(name)!!.first { it.inversion == 0 }
        ChordTemplate.match(chroma, ChordTemplate.of(voicing.allKeys.map { it % 12 }.toSet(), voicing.keys.first() % 12, voicing.bassKey?.let { it % 12 }))
    }

    /** Chords for [bestChord] to choose between */
    private val commonChords = listOf("C", "G", "Am", "F", "D", "Em", "E", "A", "Dm", "Bm", "E7", "G7")

    @Test
    fun sustainedTriadHasItsNotesOnTop() {
        val frame = ChromaExtractor(sampleRate).process(tones(listOf(60, 64, 67)))  // C4 E4 G4
        assertEquals(setOf(0, 4, 7), topPitchClasses(frame.chroma, 3))
        assertEquals(1.0, frame.chroma.sumOf { it * it }, 1e-9)
    }

    @Test
    fun strummedOpenChordsAreRecognized() {
        val chords = mapOf(
            "G" to listOf(43, 47, 50, 55, 59, 67),  // 320003
            "C" to listOf(48, 52, 55, 60, 64),      // x32010
            "Am" to listOf(45, 52, 57, 60, 64),     // x02210
            "D" to listOf(50, 57, 62, 66),          // xx0232
            "Em" to listOf(40, 47, 52, 55, 59, 64), // 022000
            "E" to listOf(40, 47, 52, 56, 59, 64),  // 022100
        )
        for ((name, notes) in chords) {
            val frame = ChromaExtractor(sampleRate).process(strum(notes))
            assertEquals(name, bestChord(frame.chroma, commonChords), "strummed $name")
        }
    }

    @Test
    fun strummedChordMatchesItsTemplateWell() {
        val frame = ChromaExtractor(sampleRate).process(strum(listOf(43, 47, 50, 55, 59, 67)))
        val g = ChordTemplate.of(setOf(7, 11, 2), 7, null)
        val match = ChordTemplate.match(frame.chroma, g)
        assertTrue(match > 0.6, "G strum matched its template at $match")
    }

    @Test
    fun silenceIsSilent() {
        val frame = ChromaExtractor(sampleRate).process(FloatArray(size))
        assertTrue(frame.isSilent)
        assertEquals(0.0, frame.rms, 0.0)
    }

    @Test
    fun noiseIsFlatAndChordsAreNot() {
        val random = Random(3)
        val noise = FloatArray(size) { random.nextDouble(-0.2, 0.2).toFloat() }
        val noiseFlatness = ChromaExtractor(sampleRate).process(noise).flatness
        val chordFlatness = ChromaExtractor(sampleRate).process(strum(listOf(43, 47, 50, 55, 59, 67))).flatness
        assertTrue(noiseFlatness > ChordFollowCalibration.DEFAULT.maxFlatness, "noise flatness $noiseFlatness")
        assertTrue(chordFlatness < ChordFollowCalibration.DEFAULT.maxFlatness / 2, "chord flatness $chordFlatness")
    }

    @Test
    fun aChordStandsOutBetterOnceTheRoomNoiseIsKnown() {
        val random = Random(5)
        // a hum with its harmonics on C# and G#, steady like a fan or a fridge, plus some hiss
        fun room(): FloatArray = FloatArray(size) { i ->
            var v = random.nextDouble(-0.02, 0.02)
            for (h in 1..4) v += 0.04 / h * sin(2 * PI * Note.frequency(49) * h * i / sampleRate + h)
            v.toFloat()
        }
        val chord = tones(listOf(55, 59, 62, 67))  // G3 B3 D4 G4
        fun withRoom(): FloatArray = room().let { noise -> FloatArray(size) { chord[it] + noise[it] } }
        val g = ChordTemplate.of(setOf(7, 11, 2), 7, null)

        val fresh = ChordTemplate.match(ChromaExtractor(sampleRate).process(withRoom()).chroma, g)
        val extractor = ChromaExtractor(sampleRate)
        repeat(300) { extractor.process(room()) }
        val learned = ChordTemplate.match(extractor.process(withRoom()).chroma, g)
        assertTrue(learned > fresh + 0.05, "match $learned after hearing the room, $fresh before")
    }

    @Test
    fun fluxRisesOnAStrum() {
        val extractor = ChromaExtractor(sampleRate)
        val quiet = FloatArray(size) { (0.01 * sin(2 * PI * 220 * it / sampleRate) * exp(0.0)).toFloat() }
        extractor.process(quiet)
        val steady = extractor.process(quiet).flux
        val strummed = extractor.process(strum(listOf(48, 52, 55, 60, 64))).flux
        assertTrue(strummed > steady * 10 + 1e-3, "flux $strummed should be well above $steady")
    }

    @Test
    fun templateOffsetShiftsUp() {
        val c = ChordTemplate.of(setOf(0, 4, 7), 0, null)
        val d = ChordTemplate.of(setOf(0, 4, 7), 0, null, offset = 2)
        for (i in 0 until 12) assertEquals(c[i], d[(i + 2) % 12], 0.0)
    }

    @Test
    fun measuresTheRangeAnInstrumentPlaysIn() {
        val extractor = ChromaExtractor(sampleRate)
        // a ukulele's C chord (G4 C4 E4 C5): nothing below middle C
        val uke = extractor.process(tones(listOf(67, 60, 64, 72)))
        assertTrue(uke.octaveEnergy.take(3).sum() < 0.05, "uke below 240 Hz: ${uke.octaveEnergy.toList()}")
        assertEquals(261.6, uke.lowestHz, 3.0)
        // a guitar's low E (82 Hz) with the E an octave up
        val guitar = extractor.process(tones(listOf(40, 52)))
        assertEquals(82.4, guitar.lowestHz, 3.0)
        assertTrue(guitar.octaveEnergy[1] > 0.2, "guitar 60-120 Hz: ${guitar.octaveEnergy.toList()}")
        // a bass's low E (41 Hz) is below the notes the chroma counts, but shows in the lowest octave
        val bass = extractor.process(tones(listOf(28)))
        assertTrue(bass.octaveEnergy[0] > 0.2, "bass 30-60 Hz: ${bass.octaveEnergy.toList()}")
        assertEquals(1.0, bass.octaveEnergy.sum(), 1e-9)
    }
}
