package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.tuner.Note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class ChromaExtractorTest {
    private val sampleRate = 48000
    private val size = ChromaExtractor.DEFAULT_WINDOW_SIZE

    /**
     * Notes with a few harmonics, like a sustained instrument
     */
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

    /**
     * A strummed guitar chord, with each string a Karplus-Strong plucked string started a few ms
     * after the last, analyzed shortly after the strum
     */
    private fun strum(midiNotes: List<Int>): FloatArray {
        val out = FloatArray(size + sampleRate / 10)
        SyntheticGuitar(sampleRate).strum(out, 0, midiNotes)
        return out.copyOfRange(sampleRate / 10, out.size)
    }

    private fun topPitchClasses(chroma: DoubleArray, count: Int): Set<Int> =
        chroma.indices.sortedByDescending { chroma[it] }.take(count).toSet()

    private fun bestChord(chroma: DoubleArray, chords: List<String>): String = chords.maxBy { name ->
        val voicing = PianoChord.voicings(name)!!.first { it.inversion == 0 }
        ChordTemplate.match(chroma, ChordTemplate.of(voicing.allKeys.map { it % 12 }.toSet(), voicing.keys.first() % 12, voicing.bassKey?.let { it % 12 }))
    }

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
            assertEquals("strummed $name", name, bestChord(frame.chroma, commonChords))
        }
    }

    @Test
    fun strummedChordMatchesItsTemplateWell() {
        val frame = ChromaExtractor(sampleRate).process(strum(listOf(43, 47, 50, 55, 59, 67)))
        val g = ChordTemplate.of(setOf(7, 11, 2), 7, null)
        val match = ChordTemplate.match(frame.chroma, g)
        assertTrue("G strum matched its template at $match", match > 0.6)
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
        assertTrue("noise flatness $noiseFlatness", noiseFlatness > ChordFollower.MAX_FLATNESS)
        assertTrue("chord flatness $chordFlatness", chordFlatness < ChordFollower.MAX_FLATNESS / 2)
    }

    @Test
    fun fluxRisesOnAStrum() {
        val extractor = ChromaExtractor(sampleRate)
        val quiet = FloatArray(size) { (0.01 * sin(2 * PI * 220 * it / sampleRate) * exp(0.0)).toFloat() }
        extractor.process(quiet)
        val steady = extractor.process(quiet).flux
        val strummed = extractor.process(strum(listOf(48, 52, 55, 60, 64))).flux
        assertTrue("flux $strummed should be well above $steady", strummed > steady * 10 + 1e-3)
    }

    @Test
    fun templateOffsetShiftsUp() {
        val c = ChordTemplate.of(setOf(0, 4, 7), 0, null)
        val d = ChordTemplate.of(setOf(0, 4, 7), 0, null, offset = 2)
        for (i in 0 until 12) assertEquals(c[i], d[(i + 2) % 12], 0.0)
    }
}
