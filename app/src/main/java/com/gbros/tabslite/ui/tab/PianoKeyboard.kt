package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.math.max
import kotlin.math.min

/** Which white key (0-6) each semitone of an octave falls on or just after */
private val WHITE_KEY_INDEX = intArrayOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)
/** Whether each semitone of an octave, from C, is a black key */
private val IS_BLACK_KEY = booleanArrayOf(false, true, false, true, false, false, true, false, true, false, true, false)

/** White key height as a multiple of its width */
private const val WHITE_KEY_ASPECT = 4f
/** Black key width as a fraction of a white key's */
private const val BLACK_KEY_WIDTH_RATIO = 0.6f
/** Black key height as a fraction of a white key's */
private const val BLACK_KEY_HEIGHT_RATIO = 0.62f

/** Color of an unpressed white key, the same in light and dark themes, like a real one */
private val WHITE_KEY_COLOR = Color(0xFFFAFAFA)
/** Color of an unpressed black key, the same in light and dark themes */
private val BLACK_KEY_COLOR = Color(0xFF212121)
/** Color of every key's outline */
private val KEY_OUTLINE_COLOR = Color(0xFF424242)

/**
 * A piano keyboard from C, of at least two octaves, with [voicing]'s keys (and a slash chord's bass key in another color)
 * highlighted and, if [showNoteNames], labelled; scaled to fit and centred. Screen readers get the notes to play.
 */
@Composable
fun PianoKeyboard(
    voicing: PianoChordVoicing,
    modifier: Modifier = Modifier,
    showNoteNames: Boolean = false,
    useFlats: Boolean = false,
    notation: ChordNotation = ChordNotation.English,
) {
    val pressedColor = MaterialTheme.colorScheme.primary
    val pressedLabelColor = MaterialTheme.colorScheme.onPrimary
    val bassColor = MaterialTheme.colorScheme.tertiary
    val bassLabelColor = MaterialTheme.colorScheme.onTertiary
    val textMeasurer = rememberTextMeasurer()
    val description = stringResource(
        R.string.piano_chord_description,
        voicing.allKeys.joinToString { notation.display(PianoChord.noteName(it, useFlats)) },
    )

    Canvas(modifier = modifier.semantics { contentDescription = description }) {
        val allKeys = voicing.allKeys
        val octaves = max(2, (allKeys.maxOrNull() ?: 0) / 12 + 1)
        val whiteKeyCount = octaves * 7

        val whiteKeyWidth = min(size.width / whiteKeyCount, size.height / WHITE_KEY_ASPECT)
        val whiteKeyHeight = whiteKeyWidth * WHITE_KEY_ASPECT
        val blackKeyWidth = whiteKeyWidth * BLACK_KEY_WIDTH_RATIO
        val blackKeyHeight = whiteKeyHeight * BLACK_KEY_HEIGHT_RATIO
        val left = (size.width - whiteKeyWidth * whiteKeyCount) / 2
        val top = (size.height - whiteKeyHeight) / 2
        val outlineWidth = max(1f, whiteKeyWidth / 24)
        val corner = CornerRadius(whiteKeyWidth / 8)

        fun fillFor(key: Int, default: Color) = when (key) {
            voicing.bassKey -> bassColor
            in voicing.keys -> pressedColor
            else -> default
        }

        fun labelColorFor(key: Int) = if (key == voicing.bassKey) bassLabelColor else pressedLabelColor

        fun DrawScope.drawLabel(key: Int, centerX: Float, bottomY: Float, keyWidth: Float) {
            if (!showNoteNames || key !in allKeys) return
            val label = notation.display(PianoChord.noteName(key, useFlats))
            val style = TextStyle(
                color = labelColorFor(key),
                // names longer than two characters (Sol#) are made smaller to fit on the key
                fontSize = (keyWidth * 0.42f * min(1f, 2f / label.length)).toSp(),
                fontWeight = FontWeight.Bold,
            )
            val layout = textMeasurer.measure(label, style)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    centerX - layout.size.width / 2f,
                    bottomY - layout.size.height - keyWidth * 0.2f,
                ),
            )
        }

        // white keys first, so the black keys draw on top of them
        val totalKeys = octaves * 12
        for (key in 0 until totalKeys) {
            if (IS_BLACK_KEY[key % 12]) continue
            val x = left + (key / 12 * 7 + WHITE_KEY_INDEX[key % 12]) * whiteKeyWidth
            drawRoundRect(
                color = fillFor(key, WHITE_KEY_COLOR),
                topLeft = Offset(x, top),
                size = Size(whiteKeyWidth, whiteKeyHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = KEY_OUTLINE_COLOR,
                topLeft = Offset(x, top),
                size = Size(whiteKeyWidth, whiteKeyHeight),
                cornerRadius = corner,
                style = Stroke(width = outlineWidth),
            )
            drawLabel(key, x + whiteKeyWidth / 2, top + whiteKeyHeight, whiteKeyWidth)
        }

        for (key in 0 until totalKeys) {
            if (!IS_BLACK_KEY[key % 12]) continue
            // black keys sit on the line between this white key and the next one
            val centerX = left + (key / 12 * 7 + WHITE_KEY_INDEX[key % 12] + 1) * whiteKeyWidth
            val x = centerX - blackKeyWidth / 2
            drawRoundRect(
                color = fillFor(key, BLACK_KEY_COLOR),
                topLeft = Offset(x, top),
                size = Size(blackKeyWidth, blackKeyHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = KEY_OUTLINE_COLOR,
                topLeft = Offset(x, top),
                size = Size(blackKeyWidth, blackKeyHeight),
                cornerRadius = corner,
                style = Stroke(width = outlineWidth),
            )
            drawLabel(key, centerX, top + blackKeyHeight, blackKeyWidth)
        }
    }
}

/** Preview of every voicing of Am7. */
@Preview
@Composable
private fun PianoKeyboardPreview() {
    AppTheme {
        Surface {
            Column {
                PianoChord.voicings("Am7")!!.forEach { voicing ->
                    PianoKeyboard(
                        voicing = voicing,
                        showNoteNames = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .padding(8.dp),
                    )
                }
            }
        }
    }
}

/** Preview of D/F#, with its bass key. */
@Preview
@Composable
private fun PianoKeyboardSlashChordPreview() {
    AppTheme {
        Surface {
            PianoKeyboard(
                voicing = PianoChord.voicings("D/F#")!!.first(),
                showNoteNames = true,
                modifier = Modifier
                    .width(360.dp)
                    .height(120.dp),
            )
        }
    }
}

/** Preview of a small keyboard without note names. */
@Preview
@Composable
private fun PianoKeyboardSmallPreview() {
    AppTheme {
        Surface {
            PianoKeyboard(
                voicing = PianoChord.voicings("Bbmaj7")!!.first(),
                modifier = Modifier
                    .width(110.dp)
                    .height(60.dp),
            )
        }
    }
}
