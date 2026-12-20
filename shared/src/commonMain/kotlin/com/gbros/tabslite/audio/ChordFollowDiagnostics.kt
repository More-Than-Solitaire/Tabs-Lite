package com.gbros.tabslite.audio

/**
 * Counts, kept by [ChordFollower] as it runs, of things that may be costing it accuracy, so usage metrics can show whether
 * they happen in practice. Written by the thread following; read only once following has stopped.
 */
class ChordFollowDiagnostics {
    /** How many times the chroma average started again because a frame didn't sound like it (a new chord, or a lone picked note) */
    var smoothResets: Int = 0
        internal set

    /** How many times following moved on to a chord with a different name */
    var chordChanges: Int = 0
        internal set

    /** Of [chordChanges], those with no restart of the chroma average since the previous one, so the old chord blurred into the new */
    var changesWithoutReset: Int = 0
        internal set

    /** How many chord lengths the tempo was learned from */
    var tempoSamples: Int = 0
        internal set

    /** Of [tempoSamples], those spanning at least [PAUSE_SECONDS] of silence, so the pause was learned as part of the chord */
    var pausedTempoSamples: Int = 0
        internal set

    /** How many key switches counted, as proof, a chord change across a tap or scroll, which moved the position rather than the player */
    var switchesCountedAcrossSeek: Int = 0
        internal set

    companion object {
        /** Seconds of silence within a learned chord length from which it counts as including a pause */
        const val PAUSE_SECONDS = 1.0
    }
}
