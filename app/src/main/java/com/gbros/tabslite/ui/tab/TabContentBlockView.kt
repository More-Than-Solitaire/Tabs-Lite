package com.gbros.tabslite.ui.tab

import androidx.compose.ui.unit.Dp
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
import androidx.compose.ui.text.ParagraphStyle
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
import androidx.compose.ui.unit.Density
import kotlin.math.roundToInt
import com.gbros.tabslite.R
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tab.ChordSpan
import com.gbros.tabslite.data.tab.TabContentBlock
import com.gbros.tabslite.data.tab.TabText
import com.gbros.tabslite.ui.theme.AppTheme

/** The smallest fraction of the user's font size a monospace block shrinks to to fit the width; wider ones scroll */
private const val MIN_MONOSPACE_SCALE = 0.6f

/** A line break and the blank lines after it, up to the next line with text */
private val BLANK_LINES = Regex("\\n(?:[ \\t]*\\n)+")

/** How tall a line of plain text is, in text sizes */
private const val PLAIN_LINE_HEIGHT = 1.5f

/** [PLAIN_LINE_HEIGHT] with compact spacing */
private const val COMPACT_PLAIN_LINE_HEIGHT = 1.3f

/** How far a chord's baseline is above its lyrics' with compact spacing, in text sizes: just clear of tall letters in either font */
private const val COMPACT_CHORD_RISE = 1.05f

/** How tall a line with its chords above it is, in text sizes; [compactSpacing] leaves just enough room for them */
internal fun chordLineHeight(compactSpacing: Boolean): Float = if (compactSpacing) 2.1f else 2.8f

/** How many layouts a [rememberTabTextMeasurer] keeps: enough for a tab's chord names and the lines on screen */
private const val TAB_TEXT_CACHE_SIZE = 64

/** A [TextMeasurer] to share between a tab's [TabContentBlockView]s, so each chord name is only laid out once */
@Composable
fun rememberTabTextMeasurer(): TextMeasurer = rememberTextMeasurer(cacheSize = TAB_TEXT_CACHE_SIZE)

/**
 * One [block] of the tab with its chords over the text, always left to right, as their places are measured from the left. [onTextTap] gets
 * the character tapped off a chord. Chords shown simplified are underlined if [markSimplified], and [compactSpacing] halves the gaps and brings chords closer to their lyrics. Sharing [textMeasurer] ([rememberTabTextMeasurer]) between blocks saves laying out chord names again.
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
    onChordTap: ((charOffset: Int) -> Unit)? = null,
    textMeasurer: TextMeasurer = rememberTabTextMeasurer(),
    markSimplified: Boolean = true,
    compactSpacing: Boolean = false,
    onChordClick: (chord: ChordSpan) -> Unit
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    // as wide as there is room for, so every block starts at the left there too
    BlockView(modifier.fillMaxWidth(), block, fontSizeSp, fontStyle, notation, highlightedChordOffset, onHighlightedChordPositioned, onTextTap, onChordTap, textMeasurer, markSimplified, compactSpacing, onChordClick)
}

/** [TabContentBlockView]'s content: a [MonospaceBlockView], or text that wraps with its chords. */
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
    onChordTap: ((charOffset: Int) -> Unit)?,
    textMeasurer: TextMeasurer,
    markSimplified: Boolean,
    compactSpacing: Boolean,
    onChordClick: (chord: ChordSpan) -> Unit
) {
    // it only keeps the block's place in the list, for a view mode it has nothing to show in
    if (block.content.text.isEmpty()) return
    if (block.monospace) {
        MonospaceBlockView(
            modifier = modifier,
            block = block,
            fontSizeSp = fontSizeSp,
            notation = notation,
            highlightedChordOffset = highlightedChordOffset,
            onHighlightedChordPositioned = onHighlightedChordPositioned,
            onTextTap = onTextTap,
            onChordTap = onChordTap,
            textMeasurer = textMeasurer,
            markSimplified = markSimplified,
            compactSpacing = compactSpacing,
            onChordClick = onChordClick
        )
        return
    }

    val selectedContentFontFamily = remember(fontStyle) { if (fontStyle == FontStyle.Mono) Font(R.font.roboto_mono_regular).toFontFamily() else null }
    val selectedChordFontFamily = remember(fontStyle) { if (fontStyle == FontStyle.Mono) Font(R.font.roboto_mono_bold).toFontFamily() else null }

    Column(modifier = modifier) {
        Spacer(modifier = Modifier.height(block.spaceAbove(compactSpacing)))

        ChordAnnotatedText(
            modifier = modifier,
            content = block.content,
            textStyle = block.wrappingTextStyle(fontSizeSp, selectedContentFontFamily, compactSpacing).copy(color = MaterialTheme.colorScheme.onSurface),
            chordFontFamily = selectedChordFontFamily,
            chordFontSizeSp = fontSizeSp,
            notation = notation,
            softWrap = true,
            // lyrics with chords above them: keep words whole and put any room their chords need between words
            makeRoomForChords = block.tab,
            highlightedChordOffset = highlightedChordOffset,
            onHighlightedChordPositioned = onHighlightedChordPositioned,
            onTextTap = onTextTap,
            onChordTap = onChordTap,
            textMeasurer = textMeasurer,
            markSimplified = markSimplified,
            compactSpacing = compactSpacing,
            onChordClick = onChordClick
        )
    }
}

/**
 * A block that must keep its alignment ([TabContentBlock.monospace]): monospace, single-spaced unless it has chords,
 * and shrunk (to [MIN_MONOSPACE_SCALE] at most) to fit the width rather than wrapping, then scrolling.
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
    onChordTap: ((charOffset: Int) -> Unit)? = null,
    textMeasurer: TextMeasurer,
    markSimplified: Boolean,
    compactSpacing: Boolean,
    onChordClick: (chord: ChordSpan) -> Unit
) {
    val contentFontFamily = remember { Font(R.font.roboto_mono_regular).toFontFamily() }
    val chordFontFamily = remember { Font(R.font.roboto_mono_bold).toFontFamily() }
    val density = LocalDensity.current
    val longestLineLength = remember(block.content) {
        block.content.text.lines().maxOfOrNull { it.trimEnd().length } ?: 0
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val availableWidthPx = constraints.maxWidth
        val fittedFontSizeSp = remember(longestLineLength, fontSizeSp, availableWidthPx) {
            if (longestLineLength == 0 || !constraints.hasBoundedWidth) {
                fontSizeSp
            } else {
                maxOf(sizeThatFitsLine(longestLineLength, fontSizeSp, availableWidthPx, contentFontFamily, textMeasurer, density), fontSizeSp * MIN_MONOSPACE_SCALE)
            }
        }

        Column {
            Spacer(modifier = Modifier.height(block.spaceAbove(compactSpacing)))

            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                ChordAnnotatedText(
                    content = block.content,
                    textStyle = block.monospaceTextStyle(fittedFontSizeSp, contentFontFamily, compactSpacing).copy(color = MaterialTheme.colorScheme.onSurface),
                    chordFontFamily = chordFontFamily,
                    chordFontSizeSp = fittedFontSizeSp,
                    notation = notation,
                    softWrap = false,
                    highlightedChordOffset = highlightedChordOffset,
                    onHighlightedChordPositioned = onHighlightedChordPositioned,
                    onTextTap = onTextTap,
                    onChordTap = onChordTap,
                    textMeasurer = textMeasurer,
                    markSimplified = markSimplified,
                    compactSpacing = compactSpacing,
                    onChordClick = onChordClick
                )
            }
        }
    }
}

/** The room above this block */
private fun TabContentBlock.spaceAbove(compactSpacing: Boolean): Dp = when {
    spaceBefore || !(tab || compact) -> if (compactSpacing) 12.dp else 24.dp
    monospace -> 8.dp
    tab -> if (compactSpacing) 2.dp else 4.dp
    else -> 0.dp
}

/** The style of this block's text if it wraps, but for its color */
private fun TabContentBlock.wrappingTextStyle(fontSizeSp: Float, fontFamily: FontFamily?, compactSpacing: Boolean) = TextStyle(
    fontSize = TextUnit(fontSizeSp, TextUnitType.Sp),
    fontFamily = fontFamily,
    lineHeight = (if (tab) chordLineHeight(compactSpacing) else if (compactSpacing) COMPACT_PLAIN_LINE_HEIGHT else PLAIN_LINE_HEIGHT).em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None),
    baselineShift = if (tab) BaselineShift(.15f) else BaselineShift(0f)
)

/** The style of this block's text if it's [TabContentBlock.monospace], but for its color */
private fun TabContentBlock.monospaceTextStyle(fontSizeSp: Float, fontFamily: FontFamily, compactSpacing: Boolean): TextStyle {
    // some tabs put chord names above notes in the staff, which need room between the lines
    val hasChords = content.chords.isNotEmpty()
    return TextStyle(
        fontSize = TextUnit(fontSizeSp, TextUnitType.Sp),
        fontFamily = fontFamily,
        lineHeight = if (hasChords) chordLineHeight(compactSpacing).em else TextUnit.Unspecified,
        lineHeightStyle = if (hasChords) LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None) else null,
        baselineShift = if (hasChords) BaselineShift(.15f) else null
    )
}

/** The biggest text size, up to [fontSizeSp], at which a line of [characters] in the monospace font [family] fits in [widthPx] */
private fun sizeThatFitsLine(characters: Int, fontSizeSp: Float, widthPx: Int, family: FontFamily, measurer: TextMeasurer, density: Density): Float {
    // every character in a monospace font is the same width, so a line of zeros measures the longest line
    val lineWidthPx = measurer.measure(
        text = "0".repeat(characters),
        style = TextStyle(fontFamily = family, fontSize = TextUnit(fontSizeSp, TextUnitType.Sp)),
        layoutDirection = LayoutDirection.Ltr,
        density = density,
    ).size.width
    // leave a little room for rounding so the longest line doesn't end up just too wide
    return if (lineWidthPx <= widthPx) fontSizeSp else fontSizeSp * widthPx / lineWidthPx * 0.98f
}

/** Works out how tall [TabContentBlockView]s are without showing them. Sharing [measurer] with what's on screen isn't safe on another thread. */
internal class TabContentMeasurer(
    private val measurer: TextMeasurer,
    private val density: Density,
    private val fontStyle: FontStyle,
    private val notation: ChordNotation,
    private val compactSpacing: Boolean = false,
) {
    /** The regular monospace font */
    private val monoRegular = Font(R.font.roboto_mono_regular).toFontFamily()

    /** The monospace font chords are in */
    private val monoBold = Font(R.font.roboto_mono_bold).toFontFamily()

    /** Whether all of [blocks] fit in [heightPx], in a column [widthPx] wide with text [fontSizeSp] big, with none that has to scroll sideways */
    fun fits(blocks: List<TabContentBlock>, fontSizeSp: Float, widthPx: Int, heightPx: Int): Boolean {
        var height = 0
        for (block in blocks) {
            height += height(block, fontSizeSp, widthPx) ?: return false
            if (height > heightPx) return false
        }
        return true
    }

    /** How tall [block] is, in pixels, or null if it has to scroll sideways */
    fun height(block: TabContentBlock, fontSizeSp: Float, widthPx: Int): Int? {
        if (block.content.text.isEmpty()) return 0
        val space = with(density) { block.spaceAbove(compactSpacing).roundToPx() }
        if (!block.monospace) {
            val mono = fontStyle == FontStyle.Mono
            val style = block.wrappingTextStyle(fontSizeSp, if (mono) monoRegular else null, compactSpacing)
            return space + textHeight(block, style, chordNameStyle(fontSizeSp, if (mono) monoBold else null), widthPx, softWrap = true)
        }
        val longestLine = block.content.text.lines().maxOf { it.trimEnd().length }
        val fitted = if (longestLine == 0) fontSizeSp else sizeThatFitsLine(longestLine, fontSizeSp, widthPx, monoRegular, measurer, density)
        if (fitted < fontSizeSp * MIN_MONOSPACE_SCALE) return null
        return space + textHeight(block, block.monospaceTextStyle(fitted, monoRegular, compactSpacing), chordNameStyle(fitted, monoBold), widthPx, softWrap = false)
    }

    /** How tall [block]'s text is as [ChordAnnotatedText] lays it out */
    private fun textHeight(block: TabContentBlock, style: TextStyle, chordStyle: TextStyle, widthPx: Int, softWrap: Boolean): Int {
        val text = if (block.tab && softWrap) {
            val names = block.content.chords.map { measurer.measure(notation.display(it.chord), chordStyle, layoutDirection = LayoutDirection.Ltr, density = density) }
            block.content.toShownTextWithRoomForChords(measurer, style, names, density).text
        } else block.content.toAnnotatedString().let { if (compactSpacing && !block.tab) it.withHalvedBlankLines() else it }
        val constraints = if (softWrap) Constraints(maxWidth = widthPx) else Constraints()
        return measurer.measure(text, style, softWrap = softWrap, constraints = constraints, layoutDirection = LayoutDirection.Ltr, density = density).size.height
    }
}

/** Text with a clickable chord button placed over each character annotated with a chord */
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
    onChordTap: ((charOffset: Int) -> Unit)? = null,
    textMeasurer: TextMeasurer,
    markSimplified: Boolean,
    compactSpacing: Boolean,
    onChordClick: (chord: ChordSpan) -> Unit
) {
    val textLayoutResult = remember { mutableStateOf<TextLayoutResult?>(null) }
    val currentOnTextTap by rememberUpdatedState(onTextTap)
    val currentOnChordClick by rememberUpdatedState(onChordClick)
    val currentOnChordTap by rememberUpdatedState(onChordTap)
    val density = LocalDensity.current
    val chordAnnotations = content.chords
    val chordNames = remember(chordAnnotations, chordFontFamily, chordFontSizeSp, notation, density, textMeasurer) {
        val chordStyle = chordNameStyle(chordFontSizeSp, chordFontFamily)
        // shown in the chosen notation, but clicks and lookups use the English name
        chordAnnotations.map { textMeasurer.measure(notation.display(it.chord), chordStyle, layoutDirection = LayoutDirection.Ltr, density = density) }
    }
    val halveBlankLines = compactSpacing && softWrap && !makeRoomForChords
    val shown = remember(content, makeRoomForChords, halveBlankLines, textStyle, chordNames, density) {
        if (makeRoomForChords) content.toShownTextWithRoomForChords(textMeasurer, textStyle, chordNames, density)
        else ShownChordText(content.toAnnotatedString().let { if (halveBlankLines) it.withHalvedBlankLines() else it })
    }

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

            for ((i, annotation) in chordAnnotations.withIndex()) {
                val highlighted = annotation.start == highlightedChordOffset
                ChordButton(
                    name = chordNames[i],
                    highlighted = highlighted,
                    simplified = markSimplified && annotation.original != null,
                    // report where the chord being played is, so the tab can scroll to keep it in view
                    modifier = if (highlighted) Modifier.onGloballyPositioned { onHighlightedChordPositioned(it.positionInWindow().y) } else Modifier,
                    // while following chords, a tap follows from the chord, so its chart moves to a long press
                    onLongClick = if (onChordTap != null) { { currentOnChordClick(annotation) } } else null,
                ) {
                    currentOnChordTap?.invoke(annotation.start) ?: currentOnChordClick(annotation)
                }
            }
        }
    ) { measurables, constraints ->
        placeChordButtons(chordAnnotations, shown::shown, textLayoutResult, measurables, constraints, softWrap, compactChordNames = if (compactSpacing) chordNames else null)
    }
}

/** This text, for compact spacing, with its blank lines half as tall, and every character where it was */
private fun AnnotatedString.withHalvedBlankLines(): AnnotatedString {
    val gaps = BLANK_LINES.findAll(text).toList()
    if (gaps.isEmpty()) return this
    return buildAnnotatedString {
        append(this@withHalvedBlankLines)
        for (gap in gaps) {
            // a paragraph of only line breaks has a line more than it has breaks, and the text around it needs none of them
            val breaks = gap.value.count { it == '\n' }
            val height = COMPACT_PLAIN_LINE_HEIGHT / 2 * (breaks - 1) / (breaks + 1)
            addStyle(ParagraphStyle(lineHeight = height.em, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None)), gap.range.first, gap.range.last + 1)
        }
    }
}

/** Text as drawn, and where the tab text's characters are in it ([ChordSpaceBreaks] adds breaks) */
private class ShownChordText(
    /** The text to draw */
    val text: AnnotatedString,
    /** The breaks added to the tab text, or null if [text] has none */
    private val breaks: ChordSpaceBreaks? = null,
) {
    /** Where the character at [index] of the tab text is drawn */
    fun shown(index: Int): Int = breaks?.shown(index) ?: index

    /** The character of the tab text at [shownIndex] of [text] */
    fun original(shownIndex: Int): Int = breaks?.original(shownIndex) ?: shownIndex
}

/**
 * The text to draw, with spaces widened where a chord would run into the next ([roomForChords]) and breaks at spaces
 * under chords ([ChordSpaceBreaks]); text of more than one line is left as it is.
 */
private fun TabText.toShownTextWithRoomForChords(
    measurer: TextMeasurer,
    textStyle: TextStyle,
    chordNames: List<TextLayoutResult>,
    density: Density,
): ShownChordText {
    val plain = toAnnotatedString()
    val placed = chords.indices.filter { !chords[it].inline }
    if (placed.isEmpty() || text.contains('\n')) return ShownChordText(plain)

    val breaks = ChordSpaceBreaks.of(text, placed.map { chords[it].start })
    val base = plain.withBreaks(breaks)
    val layout = measurer.measure(breaks.text, textStyle, softWrap = false, layoutDirection = LayoutDirection.Ltr, density = density)
    val padding = with(density) { CHORD_BUTTON_PADDING.roundToPx() } * 2
    val room = roomForChords(
        text = breaks.text,
        chordColumns = placed.map { breaks.shown(chords[it].start) },
        chordWidths = placed.map { chordNames[it].size.width + padding },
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

/** Places the text (the first of [measurables]) and a chord button at each of [chordAnnotations]' characters (above it, or on its line if inline). With compact spacing, [compactChordNames] are the names on the buttons. */
private fun MeasureScope.placeChordButtons(
    chordAnnotations: List<ChordSpan>,
    shown: (index: Int) -> Int,
    textLayoutResult: MutableState<TextLayoutResult?>,
    measurables: List<Measurable>,
    constraints: Constraints,
    softWrap: Boolean,
    compactChordNames: List<TextLayoutResult>?,
): MeasureResult {
    val basicTextPlaceable = measurables[0].measure(constraints)

    return layout(basicTextPlaceable.width, basicTextPlaceable.height) {
        basicTextPlaceable.placeRelative(0, 0)

        textLayoutResult.value?.let { layoutResult ->
            val chordButtons = chordAnnotations.indices.map { i -> measurables[i + 1].measure(Constraints()) }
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
            val compactRise = with(layoutResult.layoutInput) { with(density) { style.fontSize.toPx() } } * COMPACT_CHORD_RISE

            for (i in chordAnnotations.indices) {
                val chordButton = chordButtons[i]
                val boundingBox = boundingBoxes[i]
                val inline = chordAnnotations[i].inline
                val y = when {
                    inline -> boundingBox.bottom.toInt() - chordButton.height
                    // from baseline to baseline, as fonts differ in the room they have over their letters
                    compactChordNames != null -> (layoutResult.getLineBaseline(slots[i].line) - compactRise - compactChordNames[i].firstBaseline).roundToInt()
                    else -> boundingBox.top.toInt() + (chordButton.height * 0.25f).toInt()
                }
                chordButton.placeRelative(xs[i], y)
            }
        }
    }
}

/** Preview of lyrics with chords. */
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
/** Preview of a line of chords in a mono font. */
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

/** Preview of tablature shrunk to fit a narrow screen. */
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
