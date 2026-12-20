package com.gbros.tabslite.utilities

/**
 * Settings the maintainer can change for every install without a release (Firebase Remote Config in the full edition),
 * so data collection can be turned down or off if it causes trouble
 */
interface RemoteSettings {
    /** The percent 0..100 of chord following sessions recorded frame by frame for [com.gbros.tabslite.audio.ChordFollowRecording] */
    val chordFollowRecordingPercent: Double

    /** Fetches the latest values, for the next time they're read; a failure only means the last ones are kept */
    suspend fun refresh()

    /** No remote settings: nothing is recorded */
    object None : RemoteSettings {
        override val chordFollowRecordingPercent: Double = 0.0

        override suspend fun refresh() = Unit
    }
}
