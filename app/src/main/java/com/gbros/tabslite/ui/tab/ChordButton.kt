package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme

/** Space on each side of a chord button's name */
internal val CHORD_BUTTON_PADDING = 3.dp

/** A tappable chord name, filled in while [highlighted] (the chord being played while following chords). */
@Composable
fun ChordButton(
    modifier: Modifier = Modifier,
    text: String,
    fontSizeSp: Float,
    fontFamily: FontFamily? = null,
    highlighted: Boolean = false,
    onClick: () -> Unit
){
    BasicText(
        text = text,
        modifier = modifier
            .then(
                if (highlighted) Modifier.background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.extraSmall)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = CHORD_BUTTON_PADDING, vertical = 0.dp),
        style = TextStyle(
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
            fontSize = TextUnit(fontSizeSp, TextUnitType.Sp),
            fontWeight = FontWeight.Bold,
            fontFamily = fontFamily
        )
    )
}

/** Preview of a chord button. */
@Preview
@Composable
private fun ChordButtonPreview() {
    AppTheme {
        ChordButton(text = "Am", fontSizeSp = 14f, fontFamily = null, onClick = {})
    }
}
