package com.gbros.tabslite.data.chord

enum class Instrument {
    Guitar,
    Ukulele,

    /**
     * Piano chords are generated locally from the chord name (see [PianoChord]) rather than
     * fetched from the backend
     */
    Piano,
}
