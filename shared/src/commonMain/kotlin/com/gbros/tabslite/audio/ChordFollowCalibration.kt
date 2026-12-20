package com.gbros.tabslite.audio

import kotlinx.serialization.Serializable

/**
 * How chord following reads the microphone: the defaults, or what [ChordFollowCalibrator] fitted to one
 * player's instrument, room and phone. Stored as JSON in the settings, so only add fields with defaults.
 */
@Serializable
data class ChordFollowCalibration(
    /** Blocks quieter than this RMS level (samples on a -1..1 scale) are silence */
    val minRms: Double = PitchDetector.DEFAULT_MIN_RMS,
    /**
     * Frames with a higher spectral flatness than this (0..1) are noise, not notes. 0.3 dropped about a third of a
     * guitar's frames in real rooms (flatness p90 was about 0.5), and white noise is about 0.85.
     */
    val maxFlatness: Double = 0.5,
    /** Frames that match no chord in the song better than this (a correlation, -1..1) are ignored */
    val minMatch: Double = 0.45,
    /** How sharply the chord match separates positions; higher trusts each frame more */
    val sharpness: Double = 5.0,
    /** A chord template's weight for the chord's root and slash bass */
    val rootWeight: Double = 1.0,
    /** A chord template's weight for the chord's third and fifth (or a sus chord's 2nd or 4th) */
    val toneWeight: Double = 0.8,
    /** A chord template's weight for notes added to the triad (6ths, 7ths, 9ths, 11ths, 13ths), which players often leave out */
    val extensionWeight: Double = 0.5,
    /** How much each note adds to the note a fifth above it (its 3rd harmonic) */
    val fifthAboveWeight: Double = 0.25,
    /** How much each note adds to the note a major third above it (its 5th harmonic) */
    val majorThirdAboveWeight: Double = 0.1,
) {
    companion object {
        /** What chord following uses until the player calibrates it */
        val DEFAULT = ChordFollowCalibration()

        /** Goes up whenever [DEFAULT] changes, so uploaded calibrations say which defaults they were compared with */
        const val DEFAULTS_VERSION = 2
    }
}
