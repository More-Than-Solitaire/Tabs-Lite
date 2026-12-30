package com.gbros.tabslite.audio

import com.gbros.tabslite.data.chord.ChordEvent
import com.gbros.tabslite.data.chord.ChordSequence
import com.gbros.tabslite.data.chord.PianoChord
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** Replays a [ChordFollowRecording] through the current [ChordFollower] and scores how well it kept to the player */
object ChordFollowReplay {
    /**
     * [ChordFollowCalibration.DEFAULT] as it was in each [ChordFollowCalibration.DEFAULTS_VERSION] recordings were made with.
     * It tells players on the defaults, who are replayed with today's, from those with a calibration of their own.
     */
    val PAST_DEFAULTS: Map<Int, ChordFollowCalibration> = mapOf(
        2 to ChordFollowCalibration(
            minRms = 0.002,
            maxFlatness = 0.5,
            minMatch = 0.45,
            sharpness = 5.0,
            rootWeight = 1.0,
            toneWeight = 0.8,
            extensionWeight = 0.5,
            fifthAboveWeight = 0.25,
            majorThirdAboveWeight = 0.1,
        ),
    )

    /** Following this many chord changes from a tapped chord is still right, since players tap the chord they're about to play */
    private const val TAP_TOLERANCE = 1

    /** Moves at most this many ms apart are the player putting one move right (tapping beside a chord, then on it) */
    private const val SAME_MOVE_MS = 2_000L

    /** How one recording was followed; which of the two is set depends on its kind */
    @Serializable
    data class Result(
        /** The recording's file name, without its extension */
        val name: String,
        /** The tab played */
        val tabId: String,
        /** The tab's capo fret */
        val capo: Int,
        /** How a calibration was followed, or null for a session */
        val calibration: CalibrationScore? = null,
        /** How a session was followed, or null for a calibration */
        val session: SessionScore? = null,
    )

    /** How a calibration was followed, where the player said which chord they were on throughout; shares are 0..1 */
    @Serializable
    data class CalibrationScore(
        /** The share of the sound on which following was on the player's chord */
        val accuracy: Double,
        /** The share of chord changes never reached before the next */
        val missedChanges: Double,
        /** The median seconds from a chord change to following it, over those reached */
        val landingSeconds: Double,
    )

    /**
     * How a session was followed; percentages are of the sound heard. The player's place is only known when they tapped a chord, which they
     * do once it's far off and they have a moment (ANDROID-BJ): no tap doesn't mean it was right, nor that it was right until the tap.
     */
    @Serializable
    data class SessionScore(
        /** Percent of the sound heard while following */
        val followingPercent: Double,
        /** Percent of the sound heard while lost */
        val lostPercent: Double,
        /** The last key offset worked out, or null if none was */
        val keyOffset: Int?,
        /** Whether [keyOffset] is neither none nor the capo's, so probably wrong */
        val unexpectedKey: Boolean,
        /** Percent of the frames on which it was on the chord the phone was on, which only shows how much has changed */
        val samePlacePercent: Double,
        /** Every move the player made after the first seconds */
        val moves: List<Move>,
    )

    /** One time the player said where they were, in one or more taps, with how far following was from there just before */
    @Serializable
    data class Move(
        /** When, in seconds from the start */
        val atSeconds: Double,
        /** The [SeekPrecision] name */
        val kind: String,
        /** How many chord changes past the player the replay was; negative if behind */
        val ahead: Int,
        /** The same for the phone when it was recorded */
        val phoneAhead: Int,
    ) {
        /** Whether it's a tap; a scroll may only be the player reading ahead, so it's no proof of where they are */
        val isTap: Boolean get() = kind != SeekPrecision.Scrolled.name
    }

    /** Whether [ahead] chord changes from a tapped chord counts as following having lost the player */
    fun isWrong(ahead: Int): Boolean = abs(ahead) > TAP_TOLERANCE

    /** Replays [recording], from the file called [name] */
    fun replay(name: String, recording: ChordFollowRecording): Result {
        require(recording.formatVersion == ChordFollowRecording.FORMAT_VERSION) {
            "$name has frames in format ${recording.formatVersion}, which this version can't read"
        }
        val result = Result(name, recording.tab.tabId, recording.capo)
        return if (recording.kind == ChordFollowRecording.CALIBRATION) {
            result.copy(calibration = replayCalibration(recording))
        } else {
            result.copy(session = replaySession(recording))
        }
    }

    /** The calibration to follow [recording] with: the player's own, or today's defaults if they were on the defaults */
    fun calibrationFor(recording: ChordFollowRecording): ChordFollowCalibration =
        if (recording.calibration == PAST_DEFAULTS[recording.defaultsVersion]) ChordFollowCalibration.DEFAULT else recording.calibration

    /** The chords [recording] was made with */
    fun sequenceOf(recording: ChordFollowRecording): ChordSequence = ChordSequence(
        recording.chordNames.mapIndexed { i, name ->
            val notes = requireNotNull(PianoChord.notes(name)) { "Can't read the chord $name" }
            val line = recording.chordLines[i]
            ChordEvent(i, line, 0, name, notes.root, notes.bass, notes.pitchClasses, line)
        },
        recording.sectionStarts,
    )

    /** Scores a calibration the way the app does when it fits one, with today's defaults */
    private fun replayCalibration(recording: ChordFollowRecording): CalibrationScore {
        val calibration = ChordCalibrationRecording(sequenceOf(recording), recording.startIndex, recording.tab)
        val moves = ArrayDeque(recording.events)
        for (recorded in ChordFollowRecording.decodeFrames(recording.frames)) {
            calibration.add(recorded.frame, recorded.timeMs)
            // each is from the frame after the one it was made at
            while (moves.isNotEmpty() && moves.first().atMs <= recorded.timeMs) calibration.setPosition(moves.removeFirst().index)
        }
        val labels = ChordFollowCalibrator.labels(calibration)
        val replay = ChordFollowCalibrator.replay(calibration, labels, recording.capo, ChordFollowCalibration.DEFAULT)
        return CalibrationScore(replay.accuracy, replay.missedChanges, replay.landingSecondsPercentiles.first())
    }

    /** Follows a session with the player's moves made when they made them, so each stretch starts where they were */
    private fun replaySession(recording: ChordFollowRecording): SessionScore {
        val sequence = sequenceOf(recording)
        val calibration = calibrationFor(recording)
        val follower = ChordFollower(sequence, recording.capo, recording.startIndex, calibration, recording.knownKeyOffset)
        val recorder = ChordFollowSessionRecorder(sequence, recording.capo, calibration, recording.knownKeyOffset != null)
        val changeNumber = IntArray(sequence.events.size)
        for (i in 1 until changeNumber.size) {
            changeNumber[i] = changeNumber[i - 1] + if (sequence.events[i].name == sequence.events[i - 1].name) 0 else 1
        }

        val frames = ChordFollowRecording.decodeFrames(recording.frames)
        val firstMs = frames.firstOrNull()?.timeMs ?: 0L
        val events = ArrayDeque(recording.events)
        val seeks = mutableListOf<Seek>()
        var phoneIndex = recording.startIndex
        var samePlace = 0
        for (recorded in frames) {
            while (events.isNotEmpty() && events.first().atMs <= recorded.timeMs) {
                val event = events.removeFirst()
                if (event.kind == ChordFollowRecording.VISIBLE) {
                    follower.lastVisibleEventIndex = event.index.takeIf { it >= 0 }
                    continue
                }
                if (event.atMs - firstMs >= ChordFollowSessionRecorder.CORRECTIONS_IGNORED_MS) {
                    seeks += Seek(event, follower.state.eventIndex, phoneIndex)
                }
                follower.seek(event.index, SeekPrecision.valueOf(event.kind))
                phoneIndex = event.index
            }
            val state = follower.process(recorded.frame, recorded.timeMs)
            recorder.add(recorded.frame, recorded.timeMs, state, follower.lastFrameUse)
            recorded.followedIndex?.let { phoneIndex = it }
            if (state.eventIndex == phoneIndex) samePlace++
        }
        val metrics = recorder.metrics()
        val key = follower.state.keyOffset
        return SessionScore(
            followingPercent = metrics?.followingPercent ?: 0.0,
            lostPercent = metrics?.lostPercent ?: 0.0,
            keyOffset = key,
            unexpectedKey = key != null && key != 0 && key != Math.floorMod(recording.capo, 12),
            samePlacePercent = if (frames.isEmpty()) 0.0 else ChordFollowCalibrator.round1(samePlace * 100.0 / frames.size),
            moves = grouped(seeks).map { group ->
                // following was moved by the first of them, and a tap says more than the scroll that follows it
                val first = group.first()
                val said = (group.lastOrNull { it.event.kind != SeekPrecision.Scrolled.name } ?: group.last()).event
                Move(
                    atSeconds = ChordFollowCalibrator.round1((first.event.atMs - firstMs) / 1000.0),
                    kind = said.kind,
                    ahead = changeNumber[first.from] - changeNumber[said.index],
                    phoneAhead = changeNumber[first.phoneFrom] - changeNumber[said.index],
                )
            },
        )
    }

    /** A move by the player ([event]), with the chords the replay ([from]) and the phone ([phoneFrom]) were on before it */
    private class Seek(val event: ChordFollowRecording.Event, val from: Int, val phoneFrom: Int)

    /** [seeks] in order, with those at most [SAME_MOVE_MS] after the one before in the same group */
    private fun grouped(seeks: List<Seek>): List<List<Seek>> {
        val groups = mutableListOf<MutableList<Seek>>()
        for (seek in seeks) {
            val last = groups.lastOrNull()
            if (last != null && seek.event.atMs - last.last().event.atMs <= SAME_MOVE_MS) last += seek else groups += mutableListOf(seek)
        }
        return groups
    }
}
