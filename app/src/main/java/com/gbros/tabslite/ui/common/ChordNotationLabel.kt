package com.gbros.tabslite.ui.common

import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordNotation

/**
 * The string resource that names this notation in settings
 */
fun ChordNotation.labelResId(): Int = when (this) {
    ChordNotation.English -> R.string.chord_notation_selection_english
    ChordNotation.German -> R.string.chord_notation_selection_german
    ChordNotation.Solfege -> R.string.chord_notation_selection_solfege
}
