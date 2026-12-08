package com.gbros.tabslite.data.chord

import androidx.annotation.StringRes
import com.gbros.tabslite.R

/**
 * An instrument chord diagrams can be shown for
 *
 * @param firestoreId The instrument's document under `chordVariations` in Firestore, or null if
 * its chords aren't fetched from there
 * @param isPlus Whether showing chords for it needs Tabs Lite Pro
 */
enum class Instrument(@param:StringRes val nameRes: Int, val firestoreId: String?, val isPlus: Boolean) {
    Guitar(R.string.instrument_title_guitar, "guitar", isPlus = false),

    /** 7-string guitar, with a low B below the guitar's six strings */
    SevenStringGuitar(R.string.instrument_title_guitar_7, "7-string guitar", isPlus = true),

    Ukulele(R.string.instrument_title_ukulele, "ukulele", isPlus = false),

    /** 5-string banjo */
    Banjo(R.string.instrument_title_banjo, "banjo", isPlus = false),

    /** 4-string tenor banjo */
    TenorBanjo(R.string.instrument_title_tenor_banjo, "tenor banjo", isPlus = true),

    /**
     * Piano chords are generated locally from the chord name (see [PianoChord]) rather than
     * fetched from the backend
     */
    Piano(R.string.instrument_title_piano, null, isPlus = false),
}
