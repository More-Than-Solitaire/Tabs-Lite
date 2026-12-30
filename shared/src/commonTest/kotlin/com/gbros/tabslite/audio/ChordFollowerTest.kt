package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.tab.TabContent
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.math.sqrt
import kotlin.random.Random

/** Tests of [ChordFollower] */
class ChordFollowerTest {
    /** Milliseconds between the frames [hear] feeds */
    private val frameMs = 43L
    /** Seeded, so the noise in [heard] and [noise] is the same every run */
    private val random = Random(7)
    /** The time of the next frame [hear] feeds, in ms */
    private var nowMs = 0L

    /** The chord sequence of the tab [content] */
    private fun sequence(content: String): ChordSequence =
        ChordSequence.from(TabContent(content).contentBlocks)

    /** Roughly what the microphone hears for [chord] moved up [offset] half steps: its notes, a bit of the fifth above each, and noise */
    private fun heard(chord: String, offset: Int = 0, bassHz: Double = 0.0): ChromaFrame {
        val voicing = PianoChord.voicings(chord)!!.first { it.inversion == 0 }
        val chroma = DoubleArray(12) { random.nextDouble(0.0, 0.25) }
        for (key in voicing.allKeys) {
            val pitchClass = (key + offset) % 12
            chroma[pitchClass] += 1.0
            chroma[(pitchClass + 7) % 12] += 0.15
        }
        val length = sqrt(chroma.sumOf { it * it })
        return ChromaFrame(DoubleArray(12) { chroma[it] / length }, rms = 0.1, flux = 0.0, flatness = 0.05, lowestHz = bassHz)
    }

    /** A frame with no sound */
    private val silence = ChromaFrame(DoubleArray(12), rms = 0.0, flux = 0.0, flatness = 1.0)

    /** A frame of random chroma, like noise */
    private fun noise(): ChromaFrame {
        val chroma = DoubleArray(12) { random.nextDouble() }
        val length = sqrt(chroma.sumOf { it * it })
        return ChromaFrame(DoubleArray(12) { chroma[it] / length }, rms = 0.1, flux = 0.0, flatness = 0.6)
    }

    /** Feeds frames from [frame] for [seconds], returning the event index halfway through */
    private fun ChordFollower.hear(seconds: Double, frame: () -> ChromaFrame): Int {
        val end = nowMs + (seconds * 1000).toLong()
        val middle = nowMs + (seconds * 500).toLong()
        var atMiddle = state.eventIndex
        while (nowMs < end) {
            process(frame(), nowMs)
            if (nowMs <= middle) atMiddle = state.eventIndex
            nowMs += frameMs
        }
        return atMiddle
    }

    /** [hear]s [chord] moved up [offset] half steps for [seconds], returning the event index halfway through */
    private fun ChordFollower.play(chord: String, seconds: Double, offset: Int = 0): Int = hear(seconds) { heard(chord, offset) }

    /** A verse of the eight chords in [songChords] */
    private val song = "[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:G} {ch:F} {ch:C}"
    /** The chords of [song], in order */
    private val songChords = listOf("C", "G", "Am", "F", "C", "G", "F", "C")

    @Test
    fun followsChordsPlayedInOrder() {
        val follower = ChordFollower(sequence(song))
        val positions = songChords.map { follower.play(it, 2.0) }
        // the first chords are spent working out the key; after that it's on the chord being played
        assertEquals((2 until songChords.size).toList(), positions.drop(2))
        assertEquals(songChords.size - 1, follower.state.eventIndex)
        assertEquals(ChordFollowStatus.Following, follower.state.status)
        assertEquals(0, follower.state.keyOffset)
    }

    @Test
    fun followsWhenTheTempoChanges() {
        val follower = ChordFollower(sequence(song))
        val positions = songChords.mapIndexed { i, chord -> follower.play(chord, if (i < 4) 2.5 else 1.0) }
        assertEquals((2 until songChords.size).toList(), positions.drop(2))
    }

    @Test
    fun movesThroughRepeatedChordsAtTheLearnedTempo() {
        val content = "{ch:C} {ch:G} {ch:Am} {ch:F} {ch:Dm} {ch:Dm} {ch:G} {ch:G} {ch:C} {ch:C}"
        val chords = listOf("C", "G", "Am", "F", "Dm", "Dm", "G", "G", "C", "C")
        val follower = ChordFollower(sequence(content))
        val positions = chords.map { follower.play(it, 1.5) }
        assertTrue(follower.secondsPerChord in 1.3..1.9, "learned ${follower.secondsPerChord}s per chord")
        assertEquals((3 until chords.size).toList(), positions.drop(3))
    }

    @Test
    fun followsASkippedChord() {
        val follower = ChordFollower(sequence(song))
        listOf("C", "G", "Am", "F").forEach { follower.play(it, 2.0) }
        // skip the C at index 4
        follower.play("G", 2.0)
        assertEquals(5, follower.state.eventIndex)
        assertEquals(6, follower.play("F", 2.0))
    }

    @Test
    fun jumpsBackToRepeatASection() {
        val content = "[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}\n[Chorus]\n{ch:Dm} {ch:G} {ch:E7} {ch:Am}\n[Outro]\n{ch:C}"
        val follower = ChordFollower(sequence(content))
        listOf("C", "G", "Am", "F", "Dm", "G", "E7", "Am").forEach { follower.play(it, 2.0) }
        assertEquals(7, follower.state.eventIndex)
        // chorus again
        follower.play("Dm", 2.0)
        assertEquals(4, follower.state.eventIndex)
        assertEquals(5, follower.play("G", 2.0))
        assertEquals(6, follower.play("E7", 2.0))
    }

    @Test
    fun holdsThroughSilenceAndNoise() {
        val follower = ChordFollower(sequence(song))
        listOf("C", "G", "Am").forEach { follower.play(it, 2.0) }
        assertEquals(2, follower.state.eventIndex)
        follower.hear(5.0) { silence }
        assertEquals(2, follower.state.eventIndex)
        follower.hear(5.0) { noise() }
        assertEquals(2, follower.state.eventIndex)
        assertEquals(3, follower.play("F", 2.0))
    }

    @Test
    fun carriesOnFromTheSameChordAfterAPause() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        listOf("C", "G", "Am", "F").forEach { follower.play(it, 2.0) }
        // the F's last moments sound like the G further on, and so does the first touch of the strings after the player
        // stops to work out the next chord; the silence between mustn't count as hearing a G throughout (ANDROID-BD)
        follower.play("G", 0.1)
        follower.hear(6.0) { silence }
        follower.play("G", 0.1)
        assertEquals(3, follower.state.eventIndex)
        follower.hear(3.0) { silence }
        assertEquals(4, follower.play("C", 2.0))
        assertEquals(5, follower.play("G", 2.0))
    }

    @Test
    fun aPauseRightAfterATapNearAChordStillFindsTheOneBesideIt() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        follower.play("C", 2.0)
        follower.seek(3, SeekPrecision.Near)
        follower.hear(3.0) { silence }
        follower.play("Am", 2.0)
        assertEquals(2, follower.state.eventIndex)
    }

    /** A line with an A6 between a D and the G and A after it, twice (the shape of the song in ANDROID-BE) */
    private val songWithA6 = "[Verse]\n{ch:D} {ch:A} {ch:Bm} {ch:G}\n{ch:D} {ch:A6} {ch:G} {ch:A}\n{ch:D} {ch:A} {ch:Bm} {ch:G}\n{ch:D} {ch:A6} {ch:G} {ch:A}"

    @Test
    fun aSimplerFormOfAChordCountsAsTheChord() {
        val follower = ChordFollower(sequence(songWithA6), knownKeyOffset = 0)
        // an A where the tab has an A6: the A two chords on matches it better, but isn't next (ANDROID-BE)
        val positions = listOf("D", "A", "Bm", "G", "D", "A", "G", "A", "D").map { follower.play(it, 2.0) }
        assertEquals((1..8).toList(), positions.drop(1))
        assertEquals(ChordFollowStatus.Following, follower.state.status)
    }

    @Test
    fun goesBackToAChordItSkippedWhenThatIsPlayedNext() {
        val follower = ChordFollower(sequence("[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:Dm} {ch:F} {ch:C}"), knownKeyOffset = 0)
        follower.play("C", 2.0)
        // something like the Am makes it skip the G, which is what the player goes on to (ANDROID-BE)
        follower.play("Am", 0.8)
        assertEquals(2, follower.state.eventIndex)
        follower.play("G", 0.9)
        assertEquals(1, follower.state.eventIndex)
        assertEquals(2, follower.play("Am", 2.0))
    }

    @Test
    fun findsTheCapo() {
        val follower = ChordFollower(sequence(song), capo = 2)
        val positions = songChords.map { follower.play(it, 2.0, offset = 2) }
        assertEquals(2, follower.state.keyOffset)
        assertEquals((2 until songChords.size).toList(), positions.drop(2))
    }

    @Test
    fun followsChordsPlayedWithoutTheTabsCapo() {
        // most players play the chords as written, without the capo the tab asks for
        val follower = ChordFollower(sequence(song), capo = 2)
        val positions = songChords.map { follower.play(it, 2.0) }
        assertEquals(0, follower.state.keyOffset)
        assertEquals((1 until songChords.size).toList(), positions.drop(1))
    }

    @Test
    fun takesNoCapoOverTheTabsWhenTheChordsFitBoth() {
        // with the capo on 7 the tab's F C G D sound as C G D A, which is also the tab's C G D A played without it
        val follower = ChordFollower(sequence("{ch:F} {ch:C} {ch:G} {ch:D} {ch:A} {ch:E}"), capo = 7)
        // following starts from the chord on the reading line
        follower.seek(1, SeekPrecision.Scrolled)
        // the chords fit both keys equally, so after 10 s of sound the likelier is chosen
        listOf("C", "G", "D", "A").forEach { follower.play(it, 3.0) }
        assertEquals(0, follower.state.keyOffset)
        assertEquals(4, follower.state.eventIndex)
    }

    @Test
    fun findsAKeyOffsetTheTabDoesNotMention() {
        val follower = ChordFollower(sequence(song), capo = 0)
        val positions = songChords.map { follower.play(it, 2.0, offset = 3) }
        assertEquals(3, follower.state.keyOffset)
        assertEquals(songChords.size - 1, positions.last())
    }

    @Test
    fun followsFromTheFirstChordChangeWhileStillWorkingOutTheKey() {
        val follower = ChordFollower(sequence(song))
        follower.play("C", 1.0)
        assertEquals(ChordFollowStatus.Listening, follower.state.status, "the key isn't chosen yet")
        // the position comes from every key until one is chosen
        assertEquals(1, follower.play("G", 2.0))
    }

    @Test
    fun followsAKeyItHasNotChosenYetFromTheSecondChord() {
        val follower = ChordFollower(sequence(song), capo = 0)
        val positions = songChords.map { follower.play(it, 2.0, offset = 3) }
        assertEquals((1 until songChords.size).toList(), positions.drop(1))
    }

    /** [song]'s verse twice */
    private val twoVerses = "[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}\n[Verse]\n{ch:C} {ch:G} {ch:Am} {ch:F}"

    @Test
    fun findsTheKeyAgainWhenTheCapoMoves() {
        val follower = ChordFollower(sequence(twoVerses))
        listOf("C", "G", "Am", "F").forEach { follower.play(it, 3.0) }
        assertEquals(0, follower.state.keyOffset)
        // the capo goes on the second fret for the second verse
        val positions = listOf("C", "G", "Am", "F").map { follower.play(it, 3.0, offset = 2) }
        assertEquals(2, follower.state.keyOffset)
        assertEquals(7, positions.last())
        assertEquals(0, follower.diagnostics.switchesCountedAcrossSeek, "no tap or scroll was counted as a chord change")
    }

    @Test
    fun anExactTapWorksOutTheKeyAgain() {
        // calibrating found no capo, but the player has put one on the fifth fret
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        follower.seek(2, SeekPrecision.Exact)
        follower.play("Am", 4.0, offset = 5)
        assertEquals(5, follower.state.keyOffset)
        assertEquals(3, follower.play("F", 2.0, offset = 5))
    }

    @Test
    fun aRoughScrollKeepsTheKey() {
        val follower = ChordFollower(sequence(longSong))
        listOf("C", "G").forEach { follower.play(it, 3.0) }
        assertEquals(0, follower.state.keyOffset)
        // scrolled so the line's first chord is on the reading line, though they're two chords on
        follower.seek(0, SeekPrecision.Scrolled)
        listOf("Am", "F", "D", "A").forEach { follower.play(it, 3.0) }
        assertEquals(0, follower.state.keyOffset)
        assertEquals(5, follower.state.eventIndex)
    }

    @Test
    fun aTapNearAChordFindsTheOneBesideIt() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        // tapped the C, but the player is on the G after it
        follower.seek(4, SeekPrecision.Near)
        assertEquals(5, follower.play("G", 2.0))
        assertEquals(6, follower.play("F", 2.0))
    }

    @Test
    fun scrollingDoesNotRestartTheKeySearch() {
        val follower = ChordFollower(sequence(song), capo = 3)
        follower.play("C", 2.0)
        follower.seek(0, SeekPrecision.Scrolled)
        follower.play("C", 1.0)
        assertEquals(0, follower.state.keyOffset, "chosen after 3 seconds of sound, the scroll notwithstanding")
    }

    @Test
    fun aRiffTheTabDoesNotHaveKeepsTheKeyAndThePlace() {
        val follower = ChordFollower(sequence(song))
        listOf("C", "G").forEach { follower.play(it, 3.0) }
        assertEquals(0, follower.state.keyOffset)
        // a riff on D, which isn't in the song but is in it with a capo on 2 (C) or 7 (G)
        follower.play("D", 5.0)
        assertEquals(0, follower.state.keyOffset, "switched key on a riff")
        assertTrue(follower.state.eventIndex <= 2, "moved to ${follower.state.eventIndex} during the riff")
        assertEquals(2, follower.play("Am", 3.0))
        assertEquals(3, follower.play("F", 3.0))
        assertEquals(0, follower.state.keyOffset)
    }

    @Test
    fun aScrollTakesThePosition() {
        val follower = ChordFollower(sequence(longSong), knownKeyOffset = 0)
        listOf("C", "G").forEach { follower.play(it, 2.0) }
        // the player scrolls down to the D and A lines with the G still in view, and plays from there (ANDROID-7G)
        follower.seek(8, SeekPrecision.Scrolled)
        assertEquals(8, follower.state.eventIndex)
        follower.play("D", 2.0)
        assertTrue(follower.state.eventIndex >= 6, "went back to ${follower.state.eventIndex}")
        val onA = follower.play("A", 2.0)
        assertTrue(onA >= 7 && follower.state.eventIndex in 7..9, "on ${follower.state.eventIndex}")
    }

    /** Picked notes: each of [pitchClasses] in turn for [noteSeconds], with the previous one still ringing */
    private fun ChordFollower.pick(pitchClasses: List<Int>, seconds: Double, noteSeconds: Double = 0.25): List<Int> {
        val positions = mutableListOf<Int>()
        val end = nowMs + (seconds * 1000).toLong()
        val start = nowMs
        while (nowMs < end) {
            val note = ((nowMs - start) / (noteSeconds * 1000)).toInt()
            val chroma = DoubleArray(12) { random.nextDouble(0.0, 0.15) }
            val current = pitchClasses[note % pitchClasses.size]
            val previous = pitchClasses[(note + pitchClasses.size - 1) % pitchClasses.size]
            chroma[current] += 1.0
            chroma[previous] += 0.5
            chroma[(current + 7) % 12] += 0.15
            val length = sqrt(chroma.sumOf { it * it })
            process(ChromaFrame(DoubleArray(12) { chroma[it] / length }, rms = 0.1, flux = 0.0, flatness = 0.1), nowMs)
            positions.add(state.eventIndex)
            nowMs += frameMs
        }
        return positions
    }

    @Test
    fun followsPickedChords() {
        // picking C's E and G alone sounds like Em, the next chord
        val follower = ChordFollower(sequence("{ch:Am} {ch:C} {ch:Em} {ch:G}"), knownKeyOffset = 0)
        follower.pick(listOf(9, 0, 4), 3.0)
        assertEquals(0, follower.state.eventIndex)
        val onC = follower.pick(listOf(0, 4, 7), 4.0)
        assertEquals(1, onC.last())
        assertTrue(2 !in onC, "moved on to the Em while picking the C")
        val onEm = follower.pick(listOf(4, 7, 11), 4.0)
        assertEquals(2, onEm.last())
    }

    @Test
    fun seekMovesThePosition() {
        val follower = ChordFollower(sequence(song))
        listOf("C", "G", "Am").forEach { follower.play(it, 2.0) }
        follower.seek(5)
        assertEquals(5, follower.state.eventIndex)
        assertEquals(6, follower.play("F", 2.0))
        assertEquals(7, follower.play("C", 2.0))
    }

    /** Nine lines: a verse, six lines of D and A, and a last line of chords that sound nothing like the rest */
    private val longSong = "{ch:C} {ch:G} {ch:Am} {ch:F}\n\n" +
        List(6) { "{ch:D} {ch:A}" }.joinToString("\n\n") + "\n\n{ch:Bb} {ch:Eb}"

    @Test
    fun doesNotJumpManyLinesAheadToAChordThatMatches() {
        val sequence = sequence(longSong)
        val farLine = sequence.events.first { it.name == "Bb" }.index
        val follower = ChordFollower(sequence, knownKeyOffset = 0)
        listOf("C", "G", "Am", "F").forEach { follower.play(it, 2.0) }
        assertEquals(3, follower.state.eventIndex)
        follower.play("Bb", 10.0)
        assertTrue(follower.state.eventIndex < farLine, "moved to ${follower.state.eventIndex}, past the lines it may reach")
    }

    @Test
    fun neverGoesBeforeTheChordThePlayerSet() {
        val follower = ChordFollower(sequence(longSong), knownKeyOffset = 0)
        follower.seek(6)
        listOf("C", "G", "Am", "F").forEach { follower.play(it, 3.0) }
        assertTrue(follower.state.eventIndex >= 6, "went back to ${follower.state.eventIndex}")
    }

    @Test
    fun staysWithinTheScreenButAlwaysReachesTheNextChords() {
        val sequence = sequence(longSong)
        val follower = ChordFollower(sequence, knownKeyOffset = 0)
        follower.lastVisibleEventIndex = 0
        // only the first chord is on screen, but the next ones can still be reached
        assertEquals(1, follower.play("G", 2.0))
        assertEquals(2, follower.play("Am", 2.0))
        follower.lastVisibleEventIndex = 3
        // the first A (5) is off the screen and more than two chords ahead
        follower.play("A", 6.0)
        assertTrue(follower.state.eventIndex <= 4, "moved to ${follower.state.eventIndex}, off the screen")
    }

    @Test
    fun startsWhereItIsTold() {
        val follower = ChordFollower(sequence(song), startIndex = 4)
        val positions = listOf("C", "G", "F", "C").map { follower.play(it, 2.0) }
        assertEquals(7, positions.last())
    }

    @Test
    fun followsStrummedAudio() {
        val sampleRate = 48000
        val chords = listOf("G", "D", "Em", "C", "G", "D", "C", "C", "G")
        val content = chords.joinToString(" ") { "{ch:$it}" }
        val strumSamples = sampleRate / 2
        val audio = FloatArray(chords.size * 4 * strumSamples + sampleRate)
        val guitar = SyntheticGuitar(sampleRate)
        chords.forEachIndexed { i, chord ->
            for (strum in 0 until 4) guitar.strum(audio, (i * 4 + strum) * strumSamples, SyntheticGuitar.SHAPES.getValue(chord), length = strumSamples)
        }

        val extractor = ChromaExtractor(sampleRate)
        val follower = ChordFollower(sequence(content))
        val hop = 2048
        val positionsAtMiddle = mutableListOf<Int>()
        var start = 0
        while (start + extractor.windowSize <= audio.size) {
            val endMs = (start + extractor.windowSize) * 1000L / sampleRate
            follower.process(extractor.process(audio, start), endMs)
            // the position at the middle of each chord's two seconds
            if (positionsAtMiddle.size < chords.size && endMs >= positionsAtMiddle.size * 2000L + 1000) {
                positionsAtMiddle.add(follower.state.eventIndex)
            }
            start += hop
        }
        assertEquals((2 until chords.size).toList(), positionsAtMiddle.drop(2))
        assertEquals(chords.size - 1, follower.state.eventIndex)
        assertEquals(0, follower.state.keyOffset)
        assertEquals(ChordFollowStatus.Following, follower.state.status)
    }

    @Test
    fun goesBackOnScriptAfterWandering() {
        val follower = ChordFollower(sequence(song))
        listOf("C", "G", "Am", "F").forEach { follower.play(it, 2.0) }
        // noodle on a chord that isn't next for a while
        follower.play("Am", 0.5)
        assertEquals(3, follower.state.eventIndex)
        follower.play("C", 2.0)
        assertEquals(4, follower.state.eventIndex)
        assertEquals(5, follower.play("G", 2.0))
    }

    @Test
    fun staysOnTheFirstChordWhenTheSongEndsOnItToo() {
        // a long intro on C, in a song that ends on C: the last chord sounds just as right as the first
        val follower = ChordFollower(sequence(song))
        follower.play("C", 90.0)
        assertEquals(0, follower.state.eventIndex)
        assertEquals(1, follower.play("G", 2.0))
    }

    @Test
    fun staysOnTheFirstChordWhileStrummingIt() {
        val follower = ChordFollower(sequence(song))
        var frames = 0
        follower.hear(90.0) {
            heard("C").let { ChromaFrame(it.chroma, it.rms, flux = if (frames++ % 12 == 0) 1.0 else 0.0, flatness = it.flatness) }
        }
        assertEquals(0, follower.state.eventIndex)
    }

    @Test
    fun staysOnTheLastChord() {
        val follower = ChordFollower(sequence(song))
        songChords.forEach { follower.play(it, 2.0) }
        follower.play("C", 90.0)
        assertEquals(songChords.size - 1, follower.state.eventIndex)
    }

    @Test
    fun followsAtOnceWithAKnownKey() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 2)
        assertEquals(ChordFollowStatus.Following, follower.state.status)
        assertEquals(2, follower.state.keyOffset)
        follower.play("C", 2.0, offset = 2)
        assertEquals(1, follower.play("G", 2.0, offset = 2))
    }

    @Test
    fun strugglesWhenNothingSoundsLikeTheSong() {
        val follower = ChordFollower(sequence(song))
        follower.hear(15.0) { noise() }
        assertEquals(false, follower.state.struggling, "not after only 15 seconds")
        follower.hear(15.0) { noise() }
        assertEquals(true, follower.state.struggling)
    }

    @Test
    fun doesNotStruggleWhileFollowing() {
        val follower = ChordFollower(sequence(song))
        songChords.forEach { follower.play(it, 4.0) }
        assertEquals(false, follower.state.struggling)
    }

    @Test
    fun silenceIsNotStruggling() {
        val follower = ChordFollower(sequence(song))
        follower.hear(60.0) { silence }
        assertEquals(false, follower.state.struggling)
    }

    @Test
    fun aCalibrationCanLetNoisierFramesThrough() {
        val noisy = { ChromaFrame(heard("C").chroma, rms = 0.1, flux = 0.0, flatness = 0.55) }
        val strict = ChordFollower(sequence(song))
        strict.hear(10.0, noisy)
        assertEquals(ChordFollowStatus.Listening, strict.state.status)

        val loose = ChordFollower(sequence(song), calibration = ChordFollowCalibration(maxFlatness = 0.6))
        loose.hear(10.0, noisy)
        assertEquals(ChordFollowStatus.Following, loose.state.status)
    }

    @Test
    fun hearsStrumsWhoseAttackIsDroppedAsNoise() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        // a strum every half second: its attack a broadband frame too flat to match, then the chord ringing
        repeat(8) {
            follower.process(ChromaFrame(noise().chroma, rms = 0.1, flux = 1.0, flatness = 0.6), nowMs)
            nowMs += frameMs
            follower.hear(0.45) { ChromaFrame(heard("C").chroma, rms = 0.1, flux = 0.01, flatness = 0.05) }
        }
        assertTrue(follower.recentOnsetCount >= 7, "heard ${follower.recentOnsetCount} strums")
    }

    @Test
    fun countsChordChangesAndTheirRestartsOfTheChromaAverage() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        songChords.forEach { follower.play(it, 2.0) }
        val diagnostics = follower.diagnostics
        assertEquals(songChords.size - 1, diagnostics.chordChanges)
        assertEquals(0, diagnostics.changesWithoutReset)
        assertTrue(diagnostics.smoothResets >= diagnostics.chordChanges, "${diagnostics.smoothResets} restarts")
    }

    @Test
    fun countsChordLengthsLearnedAcrossAPause() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        listOf("C", "G", "Am").forEach { follower.play(it, 2.0) }
        val before = follower.diagnostics.tempoSamples
        assertEquals(0, follower.diagnostics.pausedTempoSamples)
        follower.hear(2.0) { silence }
        follower.play("F", 2.0)
        assertTrue(before > 0, "learned no tempo before the pause")
        assertEquals(1, follower.diagnostics.pausedTempoSamples)
        assertEquals(before + 1, follower.diagnostics.tempoSamples)
    }

    @Test
    fun staysOnAChordWhileItsBassSaysItIsNotTheSlashChordAfterIt() {
        // the player holds a D; the tab's next chord, D/F#, has the same notes, and only its F# bass tells it apart (ANDROID-7D)
        val content = "{ch:C} {ch:G} {ch:Am} {ch:D} {ch:D/F#} {ch:G} {ch:C}"
        val follower = ChordFollower(sequence(content), knownKeyOffset = 0)
        listOf("C", "G", "Am").forEach { follower.play(it, 1.0) }
        val onD = (1..16).map { follower.hear(0.25) { heard("D", bassHz = 146.8) }; follower.state.eventIndex }
        assertTrue(onD.all { it == 3 }, "moved on while the D was held: $onD")
        follower.hear(1.0) { heard("D", bassHz = 92.5) }
        assertEquals(4, follower.state.eventIndex, "didn't hear the F# bass of the D/F#")
        assertEquals(5, follower.play("G", 1.0))
    }

    @Test
    fun movesFromAChordToItsSlashChordWithTheTempoWithNoBassHeard() {
        // D/F# has D's notes, so with no lowest note standing out, moving on to it is timing, as through a repeated chord
        val content = "{ch:C} {ch:G} {ch:Am} {ch:F} {ch:D} {ch:D/F#} {ch:G}"
        val follower = ChordFollower(sequence(content), knownKeyOffset = 0)
        listOf("C", "G", "Am", "F").forEach { follower.play(it, 1.5) }
        assertEquals(4, follower.play("D", 1.5))
        assertEquals(5, follower.play("D", 1.5))
        assertEquals(6, follower.play("G", 1.5))
    }

    @Test
    fun waitsForTheTappedChordWhileTheLastOneRings() {
        val follower = ChordFollower(sequence("{ch:C} {ch:G} {ch:C} {ch:G} {ch:F} {ch:C}"), knownKeyOffset = 0)
        listOf("C", "G").forEach { follower.play(it, 2.0) }
        // the player taps the C they're about to play while the G rings on, and a G comes right after the C (ANDROID-7F)
        follower.seek(2)
        follower.play("G", 1.5)
        assertEquals(2, follower.state.eventIndex)
        follower.play("C", 2.0)
        assertEquals(2, follower.state.eventIndex)
        assertEquals(3, follower.play("G", 2.0))
        assertEquals(1, follower.diagnostics.tapGraces)
        assertEquals(0, follower.diagnostics.tapGracesTimedOut)
    }

    @Test
    fun aTapStopsWaitingWhenSomethingElseIsPlayed() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        listOf("C", "G", "Am").forEach { follower.play(it, 2.0) }
        // tapped a chord ahead, then played the one after it
        follower.seek(4)
        assertEquals(5, follower.play("G", 2.0))
    }

    @Test
    fun learnsTheShortestChordLengthFromChordsHeldForTwice() {
        val follower = ChordFollower(sequence(song), knownKeyOffset = 0)
        songChords.zip(listOf(1.0, 2.0, 1.0, 2.0, 1.0, 2.0, 1.0, 1.0)).forEach { (chord, seconds) -> follower.play(chord, seconds) }
        val unit = assertNotNull(follower.unitSeconds)
        assertTrue(unit in 0.8..1.25, "learned a unit of ${unit}s")
        assertTrue(follower.diagnostics.tempoMultipleSamples >= 1, "found no chord held for two units")
    }

    @Test
    fun movesThroughRepeatedChordsAtTheShortestLengthNotTheAverage() {
        // the G and F are held for two bars, so the average chord is longer than the bar each repeated C lasts (ANDROID-7E)
        val content = "{ch:C} {ch:G} {ch:Am} {ch:F} {ch:Dm} {ch:Dm} {ch:Dm} {ch:Em}"
        val follower = ChordFollower(sequence(content), knownKeyOffset = 0)
        listOf("C" to 1.5, "G" to 3.0, "Am" to 1.5, "F" to 3.0).forEach { (chord, seconds) -> follower.play(chord, seconds) }
        follower.play("Dm", 4.5)
        assertEquals(6, follower.state.eventIndex, "didn't get through the repeated Dm in time")
        assertEquals(7, follower.play("Em", 1.5))
        assertTrue(follower.unitSeconds!! in 1.2..1.9, "learned a unit of ${follower.unitSeconds}s")
        assertTrue(follower.secondsPerChord > follower.unitSeconds!!, "the two-bar chords didn't lengthen the average")
    }

    @Test
    fun saysWhatItDidWithEachFrame() {
        val follower = ChordFollower(sequence(song))
        follower.process(silence, 0)
        assertEquals(FrameUse.Silent, follower.lastFrameUse)
        follower.process(noise(), 43)
        assertEquals(FrameUse.Noise, follower.lastFrameUse)
        follower.process(heard("C"), 86)
        assertEquals(FrameUse.Used, follower.lastFrameUse)
    }
}
