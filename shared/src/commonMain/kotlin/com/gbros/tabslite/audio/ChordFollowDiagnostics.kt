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

    /** How many times a move on to a chord that sounds different was held back because it matched what was heard worse than the chord being played */
    var heldMoves: Int = 0
        internal set

    /** How many times another key would have been switched to but explained what was heard no better than the followed one */
    var keySwitchesRefused: Int = 0
        internal set

    /** How many times the player tapped a chord, starting a wait for it while the last one may still ring */
    var tapGraces: Int = 0
        internal set

    /** Of [tapGraces], those that ran out without the tapped chord (or one beside it) being heard */
    var tapGracesTimedOut: Int = 0
        internal set

    /** Of [tempoSamples], those 2 to 4 times the learned shortest chord length (a chord held for two bars, say) */
    var tempoMultipleSamples: Int = 0
        internal set

    /** Of [tempoSamples], those no whole multiple of the learned shortest chord length */
    var tempoOffGridSamples: Int = 0
        internal set

    companion object {
        /** Seconds of silence within a learned chord length from which it counts as including a pause */
        const val PAUSE_SECONDS = 1.0
    }
}
