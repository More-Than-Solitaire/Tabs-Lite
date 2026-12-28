package com.gbros.tabslite.ui.create

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.gbros.tabslite.utilities.OnKeyboardTyping
import com.gbros.tabslite.utilities.hasHardwareKeyboard

/** Whether the fret pad shows while a staff is being written in, or gives way to a keyboard (the website has the same) */
enum class FretPadDisplay {
    /** It shows until a keyboard is used */
    Shown,

    /** A keyboard was used, so a message that it's hidden is in its place */
    Replaced,

    /** The message was closed too */
    Hidden,

    /** The user asked for it back, so it stays whatever is typed */
    Kept;

    /** Whether the pad itself shows */
    val showsPad: Boolean get() = this == Shown || this == Kept

    /** What it is once a key is typed on a keyboard */
    fun afterTyping(): FretPadDisplay = if (this == Shown) Replaced else this
}

/** How the fret pad shows on this visit to the editor, which typing on a keyboard changes */
@Composable
fun rememberFretPadDisplay(): MutableState<FretPadDisplay> {
    val state = rememberSaveable { mutableStateOf(FretPadDisplay.Shown) }
    var display by state
    OnKeyboardTyping { display = display.afterTyping() }

    // without the keyboard, the pad is the only way left to write frets
    val hasKeyboard = hasHardwareKeyboard()
    var hadKeyboard by rememberSaveable { mutableStateOf(hasKeyboard) }
    LaunchedEffect(hasKeyboard) {
        if (hadKeyboard && !hasKeyboard) display = FretPadDisplay.Shown
        hadKeyboard = hasKeyboard
    }
    return state
}
