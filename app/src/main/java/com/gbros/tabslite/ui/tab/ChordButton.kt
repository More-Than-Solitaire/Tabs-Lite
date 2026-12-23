package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Space on each side of a chord button's name */
internal val CHORD_BUTTON_PADDING = 3.dp

/** A chord name that looks like a [ChordButton], filled in while [highlighted], for a parent that handles touches itself */
@Composable
fun ChordName(
    text: String,
    fontSizeSp: Float,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    BasicText(
        text = text,
        modifier = modifier
            .then(
                if (highlighted) Modifier.background(colors.primaryContainer, MaterialTheme.shapes.extraSmall)
                else Modifier
            )
            .padding(horizontal = CHORD_BUTTON_PADDING, vertical = 0.dp),
        style = chordNameStyle(fontSizeSp, fontFamily = null).copy(color = chordNameColor(colors, highlighted))
    )
}

/**
 * A tappable chord name, filled in while [highlighted] (the chord being played while following chords). The [name] is
 * already laid out with [chordNameStyle]: a tab has many, and a [BasicText] each made the TV miss frames.
 * With [onLongClick] (while following chords), a tap follows from the chord and a long press opens its chart.
 */
@Composable
internal fun ChordButton(
    name: TextLayoutResult,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Spacer(
        modifier = modifier
            .then(
                if (highlighted) Modifier.background(colors.primaryContainer, MaterialTheme.shapes.extraSmall)
                else Modifier
            )
            .then(
                if (onLongClick == null) Modifier.clickable(onClick = onClick)
                else Modifier.combinedClickable(
                    onClickLabel = stringResource(R.string.chord_follow_action_follow_from_here),
                    onLongClickLabel = stringResource(R.string.chord_follow_action_show_chart),
                    onLongClick = onLongClick,
                    onClick = onClick,
                )
            )
            .padding(horizontal = CHORD_BUTTON_PADDING, vertical = 0.dp)
            .then(ChordNameElement(name, chordNameColor(colors, highlighted)))
    )
}

/** The color of a chord button's name in [colors] */
private fun chordNameColor(colors: ColorScheme, highlighted: Boolean): Color = if (highlighted) colors.onPrimaryContainer else colors.primary

/** The style of a chord button's name, without its color, which depends on whether it's highlighted */
internal fun chordNameStyle(fontSizeSp: Float, fontFamily: FontFamily?) =
    TextStyle(fontSize = TextUnit(fontSizeSp, TextUnitType.Sp), fontWeight = FontWeight.Bold, fontFamily = fontFamily)

/** Sizes the element to the laid out chord [name], draws it in [color] and gives it the name as its text, like [BasicText] */
private data class ChordNameElement(
    /** The chord's name, laid out */
    val name: TextLayoutResult,
    /** The color to draw the name in */
    val color: Color,
) : ModifierNodeElement<ChordNameNode>() {
    override fun create() = ChordNameNode(name, color)

    override fun update(node: ChordNameNode) {
        if (node.name != name) {
            node.name = name
            node.invalidateMeasurement()
            node.invalidateSemantics()
        }
        if (node.color != color) node.color = color
        node.invalidateDraw()
    }
}

/** [ChordNameElement]'s node */
private class ChordNameNode(
    /** The chord's name, laid out */
    var name: TextLayoutResult,
    /** The color to draw the name in */
    var color: Color,
) : Modifier.Node(), LayoutModifierNode, DrawModifierNode, SemanticsModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val width = name.size.width.coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = name.size.height.coerceIn(constraints.minHeight, constraints.maxHeight)
        val placeable = measurable.measure(Constraints.fixed(width, height))
        return layout(width, height) { placeable.place(0, 0) }
    }

    override fun ContentDrawScope.draw() {
        drawText(name, color)
        drawContent()
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        text = name.layoutInput.text
    }
}

/** Preview of a chord name, as is and highlighted */
@Preview
@Composable
private fun ChordNamePreview() {
    AppTheme {
        Row {
            ChordName(text = "Am", fontSizeSp = 14f)
            ChordName(text = "Am", fontSizeSp = 14f, highlighted = true)
        }
    }
}
