package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.toFontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import kotlin.math.roundToInt
import com.gbros.tabslite.R
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.ChordSpan
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabText
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * The smallest fraction of the user's font size that a monospace block is shrunk to in order to fit
 * the screen width. Wider blocks scroll horizontally instead.
 */
private const val MIN_MONOSPACE_SCALE = 0.6f

/**
 * Displays a single TabContentBlock with chords positioned above the text. Always laid out left to
 * right, whatever the phone's language: tablature and chords read that way, and the chords' places
 * are measured from the left.
 *
 * @param onTextTap Called with the character tapped, when the tap isn't on a chord. Null to leave taps alone.
 */
@Composable
fun TabContentBlockView(
    modifier: Modifier = Modifier,
    block: TabContentBlock,
    fontSizeSp: Float,
    fontStyle: FontStyle,
    notation: ChordNotation = ChordNotation.English,
    highlightedChordOffset: Int? = null,
    onHighlightedChordPositioned: (yInWindow: Float) -> Unit = {},
    onTextTap: ((charOffset: Int) -> Unit)? = null,
    onChordClick: (chord: String) -> Unit
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    // as wide as there is room for, so every block starts at the left there too
    BlockView(modifier.fillMaxWidth(), block, fontSizeSp, fontStyle, notation, highlightedChordOffset, onHighlightedChordPositioned, onTextTap, onChordClick)
}

@Composable
private fun BlockView(
    modifier: Modifier,
    block: TabContentBlock,
    fontSizeSp: Float,
    fontStyle: FontStyle,
    notation: ChordNotation,
    highlightedChordOffset: Int?,
    onHighlightedChordPositioned: (yInWindow: Float) -> Unit,
    onTextTap: ((charOffset: Int) -> Unit)?,
    onChordClick: (chord: String) -> Unit
) {
    if (block.monospace) {
        MonospaceBlockView(
            modifier = modifier,
            block = block,
            fontSizeSp = fontSizeSp,
            notation = notation,
            highlightedChordOffset = highlightedChordOffset,
            onHighlightedChordPositioned = onHighlightedChordPositioned,
            onTextTap = onTextTap,
            onChordClick = onChordClick
        )
        return
    }

    // only Android 8+ supports variable weight fonts
    val selectedContentFontFamily = remember(fontStyle) { if (fontStyle == FontStyle.Mono) Font(R.font.roboto_mono_regular).toFontFamily() else null }
    val selectedChordFontFamily = remember(fontStyle) { if (fontStyle == FontStyle.Mono) Font(R.font.roboto_mono_bold).toFontFamily() else null }

    Column(modifier = modifier) {
        val spacerSize = if (block.tab && !block.spaceBefore) 4.dp else 24.dp
        Spacer(modifier = Modifier.height(spacerSize))

        ChordAnnotatedText(
            modifier = modifier,
            content = block.content,
            textStyle = TextStyle(
                fontSize = TextUnit(fontSizeSp, TextUnitType.Sp),
                fontFamily = selectedContentFontFamily,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = if (block.tab) 2.8.em else 1.5.em, // double spaced for tabs, normal for non-tab content
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None),
                baselineShift = if (block.tab) BaselineShift(.15f) else BaselineShift(0f)
            ),
            chordFontFamily = selectedChordFontFamily,
            chordFontSizeSp = fontSizeSp,
            notation = notation,
            softWrap = true,
            // lyrics with chords above them: keep words whole and put any room their chords need between words
            makeRoomForChords = block.tab,
            highlightedChordOffset = highlightedChordOffset,
            onHighlightedChordPositioned = onHighlightedChordPositioned,
            onTextTap = onTextTap,
            onChordClick = onChordClick
        )
    }
}

/**
 * Displays a block that must keep its alignment (see [TabContentBlock.monospace]), such as tablature or a
 * chord chart: always monospace, single-spaced unless it has chords, and shrunk (down to
 * [MIN_MONOSPACE_SCALE] of the user's font size) to fit the screen width rather than wrapping. Blocks
 * that are still too wide scroll horizontally.
 */
@Composable
private fun MonospaceBlockView(
    modifier: Modifier = Modifier,
    block: TabContentBlock,
    fontSizeSp: Float,
    notation: ChordNotation,
    highlightedChordOffset: Int? = null,
    onHighlightedChordPositioned: (yInWindow: Float) -> Unit = {},
    onTextTap: ((charOffset: Int) -> Unit)? = null,
    onChordClick: (chord: String) -> Unit
) {
    val contentFontFamily = remember { Font(R.font.roboto_mono_regular).toFontFamily() }
    val chordFontFamily = remember { Font(R.font.roboto_mono_bold).toFontFamily() }
    val textMeasurer = rememberTextMeasurer()
    val longestLineLength = remember(block.content) {
        block.content.text.lines().maxOfOrNull { it.trimEnd().length } ?: 0
    }
    // some tabs put chord names above notes in the staff, which need room between the lines
    val hasChords = block.content.chords.isNotEmpty()

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val availableWidthPx = constraints.maxWidth
        val fittedFontSizeSp = remember(longestLineLength, fontSizeSp, availableWidthPx) {
            if (longestLineLength == 0 || !constraints.hasBoundedWidth) {
                fontSizeSp
            } else {
                // every character in a monospace font is the same width, so a line of zeros measures the longest line
                val lineWidthPx = textMeasurer.measure(
                    text = "0".repeat(longestLineLength),
                    style = TextStyle(fontFamily = contentFontFamily, fontSize = TextUnit(fontSizeSp, TextUnitType.Sp))
                ).size.width
                if (lineWidthPx <= availableWidthPx) {
                    fontSizeSp
                } else {
                    // leave a little room for rounding so the longest line doesn't end up just too wide
                    val fittedSize = fontSizeSp * availableWidthPx / lineWidthPx * 0.98f
                    maxOf(fittedSize, fontSizeSp * MIN_MONOSPACE_SCALE)
                }
            }
        }

        Column {
            Spacer(modifier = Modifier.height(if (block.spaceBefore) 24.dp else 8.dp))

            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                ChordAnnotatedText(
                    content = block.content,
                    textStyle = TextStyle(
                        fontSize = TextUnit(fittedFontSizeSp, TextUnitType.Sp),
                        fontFamily = contentFontFamily,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = if (hasChords) 2.8.em else TextUnit.Unspecified,
                        lineHeightStyle = if (hasChords) LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None) else null,
                        baselineShift = if (hasChords) BaselineShift(.15f) else null
                    ),
                    chordFontFamily = chordFontFamily,
                    chordFontSizeSp = fittedFontSizeSp,
                    notation = notation,
                    softWrap = false,
                    highlightedChordOffset = highlightedChordOffset,
                    onHighlightedChordPositioned = onHighlightedChordPositioned,
                    onTextTap = onTextTap,
                    onChordClick = onChordClick
                )
            }
        }
    }
}

/**
 * Text with a clickable chord button placed over each character annotated with a chord
 */
@Composable
private fun ChordAnnotatedText(
    modifier: Modifier = Modifier,
    content: TabText,
    textStyle: TextStyle,
    chordFontFamily: FontFamily?,
    chordFontSizeSp: Float,
    notation: ChordNotation,
    softWrap: Boolean,
    makeRoomForChords: Boolean = false,
    highlightedChordOffset: Int? = null,
    onHighlightedChordPositioned: (yInWindow: Float) -> Unit = {},
    onTextTap: ((charOffset: Int) -> Unit)? = null,
    onChordClick: (chord: String) -> Unit
) {
    val textLayoutResult = remember { mutableStateOf<TextLayoutResult?>(null) }
    val currentOnTextTap by rememberUpdatedState(onTextTap)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val shown = remember(content, makeRoomForChords, textStyle, chordFontFamily, chordFontSizeSp, notation, density) {
        val chordStyle = TextStyle(fontSize = TextUnit(chordFontSizeSp, TextUnitType.Sp), fontWeight = FontWeight.Bold, fontFamily = chordFontFamily)
        if (makeRoomForChords) content.toShownTextWithRoomForChords(textMeasurer, textStyle, chordStyle, notation, density)
        else ShownChordText(content.toAnnotatedString())
    }
    val chordAnnotations = content.chords

    Layout(
        modifier = modifier,
        content = {
            Text(
                text = shown.text,
                onTextLayout = {
                    textLayoutResult.value = it
                },
                softWrap = softWrap,
                style = textStyle,
                // the chords are drawn over the text and take their own taps
                modifier = if (onTextTap == null) Modifier else Modifier.pointerInput(Unit) {
                    detectTapGestures { tap -> textLayoutResult.value?.let { currentOnTextTap?.invoke(shown.original(it.getOffsetForPosition(tap))) } }
                },
            )

            for (annotation in chordAnnotations) {
                val chord = annotation.chord
                val highlighted = annotation.start == highlightedChordOffset
                ChordButton(
                    // shown in the chosen notation, but clicks and lookups use the English name
                    text = notation.display(chord),
                    fontFamily = chordFontFamily,
                    fontSizeSp = chordFontSizeSp,
                    highlighted = highlighted,
                    // report where the chord being played is, so the tab can scroll to keep it in view
                    modifier = if (highlighted) Modifier.onGloballyPositioned { onHighlightedChordPositioned(it.positionInWindow().y) } else Modifier,
                ) {
                    onChordClick(chord)
                }
            }
        }
    ) { measurables, constraints ->
        placeChordButtons(chordAnnotations, shown::shown, textLayoutResult, measurables, constraints, softWrap)
    }
}

/**
 * Text as drawn, and where the tab text's characters are in it ([ChordSpaceBreaks] adds breaks)
 */
private class ShownChordText(
    val text: AnnotatedString,
    private val breaks: ChordSpaceBreaks? = null,
) {
    /** Where the character at [index] of the tab text is drawn */
    fun shown(index: Int): Int = breaks?.shown(index) ?: index

    /** The character of the tab text at [shownIndex] of [text] */
    fun original(shownIndex: Int): Int = breaks?.original(shownIndex) ?: shownIndex
}

/**
 * The text to draw, with spaces widened where a chord would otherwise run into the next one (see [roomForChords]),
 * so words are never split, and chords over a space able to wrap without the word before them
 * ([ChordSpaceBreaks]). Chords in the same word are still moved apart by [placeChords]. Only for single lines
 * that wrap: tablature and chord charts keep their columns.
 */
private fun TabText.toShownTextWithRoomForChords(
    measurer: TextMeasurer,
    textStyle: TextStyle,
    chordStyle: TextStyle,
    notation: ChordNotation,
    density: Density,
): ShownChordText {
    val plain = toAnnotatedString()
    val placed = chords.filter { !it.inline }
    if (placed.isEmpty() || text.contains('\n')) return ShownChordText(plain)

    val breaks = ChordSpaceBreaks.of(text, placed.map { it.start })
    val base = plain.withBreaks(breaks)
    val layout = measurer.measure(breaks.text, textStyle, softWrap = false)
    val padding = with(density) { CHORD_BUTTON_PADDING.roundToPx() } * 2
    val room = roomForChords(
        text = breaks.text,
        chordColumns = placed.map { breaks.shown(it.start) },
        chordWidths = placed.map { measurer.measure(notation.display(it.chord), chordStyle).size.width + padding },
        letterLeft = { layout.getHorizontalPosition(it, true).roundToInt() },
    )
    if (room.isEmpty()) return ShownChordText(base, breaks)
    return ShownChordText(
        buildAnnotatedString {
            append(base)
            for ((index, extra) in room) {
                addStyle(SpanStyle(letterSpacing = with(density) { extra.toSp() }), index, index + 1)
            }
        },
        breaks,
    )
}

/** This text as [breaks] draws it: each space under a chord becomes a break and a space that doesn't break */
private fun AnnotatedString.withBreaks(breaks: ChordSpaceBreaks): AnnotatedString {
    if (breaks.breaksBefore.isEmpty()) return this
    return buildAnnotatedString {
        var from = 0
        for (index in breaks.breaksBefore) {
            append(this@withBreaks.subSequence(from, index))
            append(breaks.text.substring(breaks.shown(index) - 1, breaks.shown(index) + 1))
            from = index + 1
        }
        append(this@withBreaks.subSequence(from, this@withBreaks.length))
    }
}

private fun MeasureScope.placeChordButtons(
    chordAnnotations: List<ChordSpan>,
    shown: (index: Int) -> Int,
    textLayoutResult: MutableState<TextLayoutResult?>,
    measurables: List<Measurable>,
    constraints: Constraints,
    softWrap: Boolean
): MeasureResult {
    val basicTextPlaceable = measurables[0].measure(constraints)

    return layout(basicTextPlaceable.width, basicTextPlaceable.height) {
        basicTextPlaceable.placeRelative(0, 0)

        textLayoutResult.value?.let { layoutResult ->
            val chordButtons = chordAnnotations.indices.map { i -> measurables[i + 1].measure(Constraints()) } // Unconstrained button size
            // the annotation tells us which chord goes above this place in the text
            val boundingBoxes = chordAnnotations.map { layoutResult.getBoundingBox(shown(it.start)) }
            val slots = chordAnnotations.indices.map { i ->
                ChordSlot(
                    line = layoutResult.getLineForOffset(shown(chordAnnotations[i].start)),
                    letterLeft = boundingBoxes[i].left.toInt(),
                    width = chordButtons[i].width
                )
            }
            // wrapping text keeps chords on screen; text that doesn't wrap scrolls horizontally instead
            val maxWidth = if (softWrap && constraints.hasBoundedWidth) constraints.maxWidth else null
            val xs = placeChords(slots, maxWidth)

            for (i in chordAnnotations.indices) {
                val chordButton = chordButtons[i]
                val boundingBox = boundingBoxes[i]
                val inline = chordAnnotations[i].inline
                val y = if (inline) boundingBox.bottom.toInt() - chordButton.height
                        else boundingBox.top.toInt() + (chordButton.height.toDouble() * 0.25).toInt()
                chordButton.placeRelative(xs[i], y)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TabContentBlockViewTabPreview() {
    AppTheme {
        val text = TabText.build {
            append("I ")
            chord("C", inline = false) { append("h") }
            append("eard there was a ")
            chord("Am", inline = false) { append("s") }
            append("ecret chord")
        }

        TabContentBlockView(
            block = TabContentBlock(text, true),
            fontSizeSp = 14f,
            fontStyle = FontStyle.Modern,
            onChordClick = {}
        )
    }
}
@Preview(showBackground = true)
@Composable
private fun TabContentBlockViewNonTabPreview() {
    AppTheme {
        val text = TabText.build {
            append("[Intro]\n")
            chord("C", inline = false) { append(" ") }
            append(" ")
            chord("Am", inline = false) { append(" ") }
            chord("C", inline = false) { append(" ") }
            chord("Am", inline = false) { append(" ") }
            append("\n")
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            TabContentBlockView(
                block = TabContentBlock(text, false),
                fontSizeSp = 14f,
                fontStyle = FontStyle.Mono,
                onChordClick = {}
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun TabContentBlockViewMonospacePreview() {
    AppTheme {
        val tablature = """
            e|-------------------------12-10-------------------|
            B|-----------------10-13-------------13-10---------|
            G|---------9-12-------------------------------12---|
            D|-----12------------------------------------------|
            A|-------------------------------------------------|
            E|-------------------------------------------------|
        """.trimIndent()

        TabContentBlockView(
            block = TabContentBlock(TabText(tablature), tab = true, monospace = true),
            fontSizeSp = 14f,
            fontStyle = FontStyle.Modern,
            onChordClick = {}
        )
    }
}
