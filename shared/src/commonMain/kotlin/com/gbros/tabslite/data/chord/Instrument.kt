package com.gbros.tabslite.data.chord

/**
 * [firestoreId] is the document under `chordVariations` in Firestore, or null if its chords aren't
 * fetched from there.
 */
enum class Instrument(val firestoreId: String?, val isPlus: Boolean) {
    Guitar("guitar", isPlus = false),

    SevenStringGuitar("7-string guitar", isPlus = true),

    /** 4-string bass guitar */
    Bass("bass", isPlus = false),

    Ukulele("ukulele", isPlus = false),

    /** 5-string banjo */
    Banjo("banjo", isPlus = false),

    TenorBanjo("tenor banjo", isPlus = true),

    /** Piano chords are generated locally from the chord name (see [PianoChord]) rather than fetched from the backend */
    Piano(null, isPlus = false),
}
