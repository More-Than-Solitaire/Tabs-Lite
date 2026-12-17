package com.gbros.tabslite.data.chord

/**
 * An instrument chord diagrams can be shown for
 *
 * @param firestoreId The instrument's document under `chordVariations` in Firestore, or null if
 * its chords aren't fetched from there
 * @param isPlus Whether showing chords for it needs Tabs Lite Pro
 */
enum class Instrument(val firestoreId: String?, val isPlus: Boolean) {
    Guitar("guitar", isPlus = false),

    /** 7-string guitar, with a low B below the guitar's six strings */
    SevenStringGuitar("7-string guitar", isPlus = true),

    /** 4-string bass guitar */
    Bass("bass", isPlus = false),

    Ukulele("ukulele", isPlus = false),

    /** 5-string banjo */
    Banjo("banjo", isPlus = false),

    /** 4-string tenor banjo */
    TenorBanjo("tenor banjo", isPlus = true),

    /**
     * Piano chords are generated locally from the chord name (see [PianoChord]) rather than
     * fetched from the backend
     */
    Piano(null, isPlus = false),
}
