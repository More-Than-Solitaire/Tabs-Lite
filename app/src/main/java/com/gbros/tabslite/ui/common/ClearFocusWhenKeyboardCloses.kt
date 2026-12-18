package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Takes focus from a text field when the on-screen keyboard that was open for it closes, so no cursor is left in it.
 * If the keyboard wasn't open while [focused], the field keeps its focus.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClearFocusWhenKeyboardCloses(focused: Boolean) {
    val focusManager = LocalFocusManager.current
    val keyboardVisible = WindowInsets.isImeVisible
    var wasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(focused, keyboardVisible) {
        if (focused && wasVisible && !keyboardVisible) focusManager.clearFocus()
        wasVisible = focused && keyboardVisible
    }
}
