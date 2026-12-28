package com.gbros.tabslite.ui.tab

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.LocalIsTv
import kotlin.math.roundToInt

/**
 * [chords]' diagrams (or [pianoChords]) in [chosenRows] rows (null for one) that scroll sideways, resized with a handle up to [maxHeight].
 * As [stuckFraction] goes from 0 to 1 it grows by the status bar's height; dragging the handle shut calls [onUnpin], and null leaves it out.
 */
@Composable
fun PinnedChords(
    chords: List<ChordVariation>,
    instrument: Instrument,
    modifier: Modifier = Modifier,
    stuckFraction: Float = 1f,
    pianoChords: List<PianoChordVoicing> = emptyList(),
    notation: ChordNotation = ChordNotation.English,
    chosenRows: Int? = null,
    maxHeight: Dp = Dp.Infinity,
    onRowsChange: (Int) -> Unit = {},
    onUnpin: (() -> Unit)? = null,
    onChordClick: (String) -> Unit = {}
) {
    val fraction = stuckFraction.coerceIn(0f, 1f)
    val topPadding = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() * fraction
    val stuck = fraction >= 1f
    val background = pinnedChordsColor(fraction)
    val dividerAlpha by animateFloatAsState(if (stuck) 1f else 0f, label = "pinned chords divider")
    val scrollState = rememberScrollState()
    val piano = instrument == Instrument.Piano
    val chordCount = if (piano) pianoChords.size else chords.size
    // a TV has no touch screen to drag it on
    val showHandle = onUnpin != null && !LocalIsTv.current
    // the height while the handle is dragged, kept until the saved one catches up
    var draggedRows by remember(chosenRows) { mutableStateOf<Int?>(null) }
    // the chords' own height, which the title's font size changes, once they're laid out
    var measuredRowHeight by remember { mutableIntStateOf(0) }
    val rowHeight = if (measuredRowHeight > 0) with(LocalDensity.current) { measuredRowHeight.toDp() }
        else if (piano) PIANO_CHORD_HEIGHT else CHORD_DIAGRAM_HEIGHT
    val tallest = TabPageLayout.tallestPinnedChords(
        availableHeight = maxHeight.value,
        rowHeight = rowHeight.value,
        gap = RAIL_GAP.value,
        chordCount = chordCount,
    )
    val rows = (draggedRows ?: chosenRows ?: 1).coerceIn(1, tallest)
    val perRow = TabPageLayout.pinnedChordsPerRow(rows, chordCount)
    val shownRows = ((chordCount + perRow - 1) / perRow).coerceAtLeast(1)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(background)
    ) {
        Spacer(Modifier.height(topPadding))
        Column(
            modifier = Modifier
                .fadingEdges(scrollState)
                .horizontalScroll(scrollState)
                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = if (showHandle) 0.dp else 8.dp)
                // dragged shut: letting go unpins it
                .alpha(if (draggedRows == 0) SHUT_ALPHA else 1f),
            verticalArrangement = Arrangement.spacedBy(RAIL_GAP),
        ) {
            val chips: List<@Composable () -> Unit> = if (piano) {
                pianoChords.map { voicing ->
                    { PianoChordChip(voicing = voicing, title = notation.display(voicing.chordId), notation = notation, onClick = { onChordClick(voicing.chordId) }) }
                }
            } else {
                chords.map { chord ->
                    { ChordDiagramChip(chord = chord, title = notation.display(chord.chordId), onClick = { onChordClick(chord.chordId) }) }
                }
            }
            chips.chunked(perRow).forEachIndexed { index, row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(RAIL_GAP),
                    modifier = if (index == 0) Modifier.onSizeChanged { measuredRowHeight = it.height } else Modifier,
                ) {
                    row.forEach { it() }
                }
            }
        }
        if (showHandle) {
            ChordsResizeHandle(
                vertical = true,
                count = shownRows,
                most = tallest,
                step = rowHeight + RAIL_GAP,
                onDrag = { draggedRows = it },
                onCountChange = { if (it == 0) onUnpin() else onRowsChange(it) },
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = HANDLE_TOUCH_HEIGHT, height = ROWS_HANDLE_HEIGHT),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = dividerAlpha))
    }
}

/** The background of [PinnedChords] at [stuckFraction]: the tab's own at 0, so the status bar's matches it all the way */
@Composable
internal fun pinnedChordsColor(stuckFraction: Float): Color =
    lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surfaceContainer, stuckFraction.coerceIn(0f, 1f))

/**
 * A scrolling column of chords down the side, [chosenColumns] across (resized with a handle, up to [maxWidth]) or, if null, as many
 * as fit them all up to [maxColumns]. It leaves [bottomClearance] below them; dragging the handle shut calls [onUnpin].
 */
@Composable
fun ChordRail(
    chords: List<ChordVariation>,
    instrument: Instrument,
    modifier: Modifier = Modifier,
    pianoChords: List<PianoChordVoicing> = emptyList(),
    notation: ChordNotation = ChordNotation.English,
    maxColumns: Int = 1,
    chosenColumns: Int? = null,
    maxWidth: Dp = Dp.Infinity,
    bottomClearance: Dp = 8.dp,
    onColumnsChange: (Int) -> Unit = {},
    onUnpin: () -> Unit = {},
    onChordClick: (String) -> Unit = {}
) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val endPadding = 8.dp + insets.calculateEndPadding(LocalLayoutDirection.current)
    val piano = instrument == Instrument.Piano
    val chordWidth = if (piano) PIANO_CHORD_WIDTH else CHORD_DIAGRAM_WIDTH
    val widest = TabPageLayout.widestChordRail(
        availableWidth = (maxWidth - RAIL_START_PADDING - endPadding).value,
        chordWidth = chordWidth.value,
        gap = RAIL_GAP.value,
        chordCount = if (piano) pianoChords.size else chords.size,
    )
    // the width while the handle is dragged, kept until the saved one catches up
    var draggedColumns by remember(chosenColumns) { mutableStateOf<Int?>(null) }
    // how many columns are on screen, which the layout picks until the user does
    var shownColumns by remember { mutableIntStateOf(1) }
    val topPadding = insets.calculateTopPadding() + 8.dp
    val bottomPadding = insets.calculateBottomPadding() + bottomClearance
    Box(modifier = modifier.fillMaxHeight()) {
        Row(modifier = Modifier.fillMaxHeight()) {
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    // dragged shut: letting go unpins it
                    .alpha(if (draggedColumns == 0) SHUT_ALPHA else 1f)
            ) {
                val availableHeight = maxHeight - topPadding - bottomPadding
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = RAIL_START_PADDING,
                            end = endPadding,
                            top = topPadding,
                            bottom = bottomPadding,
                        ),
                ) {
                    ChordRailGrid(
                        columns = (draggedColumns ?: chosenColumns)?.coerceIn(1, widest),
                        maxColumns = maxColumns,
                        availableHeight = availableHeight,
                        onLaidOut = { shownColumns = it },
                    ) {
                        if (piano) {
                            pianoChords.forEach { voicing ->
                                PianoChordChip(
                                    voicing = voicing,
                                    title = notation.display(voicing.chordId),
                                    notation = notation,
                                    onClick = { onChordClick(voicing.chordId) }
                                )
                            }
                        } else {
                            chords.forEach { chord ->
                                ChordDiagramChip(
                                    chord = chord,
                                    title = notation.display(chord.chordId),
                                    onClick = { onChordClick(chord.chordId) }
                                )
                            }
                        }
                    }
                }
            }
        }
        // a TV has no touch screen to drag it on; one chord wide, it can still be dragged shut
        if (!LocalIsTv.current) {
            ChordsResizeHandle(
                vertical = false,
                count = shownColumns,
                most = widest,
                step = chordWidth + RAIL_GAP,
                onDrag = { draggedColumns = it },
                onCountChange = { if (it == 0) onUnpin() else onColumnsChange(it) },
                // centered on the divider
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = -HANDLE_TOUCH_WIDTH / 2)
                    .size(width = HANDLE_TOUCH_WIDTH, height = HANDLE_TOUCH_HEIGHT),
            )
        }
    }
}

/**
 * The handle that resizes the pinned chords by whole chords, down if [vertical] and across if not; [step] is one chord with its gap.
 * [onDrag] gets the [count] during a drag (null if it ends where it started), and [onCountChange] the one chosen, 0 if dragged shut.
 */
@Composable
private fun ChordsResizeHandle(
    vertical: Boolean,
    count: Int,
    most: Int,
    step: Dp,
    onDrag: (Int?) -> Unit,
    onCountChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentCount by rememberUpdatedState(count)
    val currentMost by rememberUpdatedState(most)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnCountChange by rememberUpdatedState(onCountChange)
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val interactionSource = remember { MutableInteractionSource() }
    // the handle moves with the edge as it's dragged, so the drag is measured in the window
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val label = stringResource(if (vertical) R.string.pinned_chords_height_description else R.string.pinned_chords_width_description)
    val value = pluralStringResource(if (vertical) R.plurals.pinned_chords_height_value else R.plurals.pinned_chords_width_value, count, count)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .onGloballyPositioned { coordinates = it }
            .pointerInput(step, rtl, vertical) {
                fun windowPosition(position: Offset): Offset = coordinates?.takeIf { it.isAttached }?.localToWindow(position) ?: position
                fun along(position: Offset): Float = windowPosition(position).let { if (vertical) it.y else it.x }
                var start = 0f
                var startCount = 1
                var dragged = 1
                var press: DragInteraction.Start? = null
                fun finish() {
                    press?.let { interactionSource.tryEmit(DragInteraction.Stop(it)) }
                    press = null
                    if (dragged != startCount) currentOnCountChange(dragged) else currentOnDrag(null)
                }
                val onDragStart = { position: Offset ->
                    start = along(position)
                    startCount = currentCount
                    dragged = startCount
                    press = DragInteraction.Start().also { interactionSource.tryEmit(it) }
                }
                val onDragCancel = {
                    dragged = startCount
                    finish()
                }
                val onDragged = { change: PointerInputChange ->
                    change.consume()
                    val moved = along(change.position) - start
                    val snapped = if (vertical) {
                        TabPageLayout.draggedPinnedChordRows(startRows = startCount, distance = moved, rowHeight = step.toPx(), tallest = currentMost)
                    } else {
                        TabPageLayout.draggedChordRailColumns(
                            startColumns = startCount,
                            // the rail is at the end of the screen, so it grows towards the start
                            distance = if (rtl) moved else -moved,
                            columnWidth = step.toPx(),
                            widest = currentMost,
                        )
                    }
                    if (snapped != dragged) {
                        dragged = snapped
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        currentOnDrag(snapped)
                    }
                }
                if (vertical) {
                    detectVerticalDragGestures(onDragStart, ::finish, onDragCancel) { change, _ -> onDragged(change) }
                } else {
                    detectHorizontalDragGestures(onDragStart, ::finish, onDragCancel) { change, _ -> onDragged(change) }
                }
            }
            .semantics {
                contentDescription = label
                stateDescription = value
                progressBarRangeInfo = ProgressBarRangeInfo(count.toFloat(), 1f..most.toFloat(), steps = (most - 2).coerceAtLeast(0))
                setProgress { target ->
                    val chosen = target.roundToInt().coerceIn(1, most)
                    if (chosen != count) onCountChange(chosen)
                    chosen != count
                }
            },
    ) {
        if (vertical) HorizontalDragHandle(interactionSource) else VerticalDragHandle(interactionSource = interactionSource)
    }
}

/** A short bar across, like a bottom sheet's, that widens while it's dragged */
@Composable
private fun HorizontalDragHandle(interactionSource: MutableInteractionSource) {
    val dragged by interactionSource.collectIsDraggedAsState()
    val width by animateDpAsState(if (dragged) 48.dp else 32.dp, label = "pinned chords handle")
    Box(
        Modifier
            .size(width = width, height = 4.dp)
            .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
    )
}

/**
 * Lays chords out across then down in [columns] columns or, if null, as many up to [maxColumns] as fit them in
 * [availableHeight]; [onLaidOut] gets the number of columns.
 */
@Composable
private fun ChordRailGrid(
    columns: Int?,
    maxColumns: Int,
    availableHeight: Dp,
    onLaidOut: (columns: Int) -> Unit,
    content: @Composable () -> Unit,
) {
    Layout(content = content) { measurables, _ ->
        val gap = RAIL_GAP.roundToPx()
        val placeables = measurables.map { it.measure(Constraints()) }
        val columnCount = columns ?: TabPageLayout.chordRailColumns(
            maxColumns = maxColumns,
            oneColumnHeight = placeables.sumOf { it.height } + gap * (placeables.size - 1).coerceAtLeast(0),
            availableHeight = availableHeight.roundToPx(),
        )
        onLaidOut(columnCount)
        val cellWidth = placeables.maxOfOrNull { it.width } ?: 0
        val rows = placeables.chunked(columnCount)
        val rowHeights = rows.map { row -> row.maxOf { it.height } }
        val width = cellWidth * columnCount + gap * (columnCount - 1)
        val height = rowHeights.sum() + gap * (rows.size - 1).coerceAtLeast(0)
        layout(width, height) {
            var y = 0
            rows.forEachIndexed { rowIndex, row ->
                row.forEachIndexed { column, placeable ->
                    placeable.placeRelative(column * (cellWidth + gap) + (cellWidth - placeable.width) / 2, y)
                }
                y += rowHeights[rowIndex] + gap
            }
        }
    }
}

/** The space between pinned chords */
private val RAIL_GAP = 8.dp

/** The space between the edge of [ChordRail] and its chords */
private val RAIL_START_PADDING = 8.dp

/** How wide the [ChordRail] is with one chord across, clear of the system's bars */
internal fun narrowestChordRail(instrument: Instrument): Dp =
    1.dp + RAIL_START_PADDING + (if (instrument == Instrument.Piano) PIANO_CHORD_WIDTH else CHORD_DIAGRAM_WIDTH) + 8.dp

/** The width of a pinned chord diagram's card */
private val CHORD_DIAGRAM_WIDTH = 90.dp
/** The width of a pinned piano chord's card */
private val PIANO_CHORD_WIDTH = 114.dp
/** About the height of a pinned chord diagram's card, until one is laid out */
private val CHORD_DIAGRAM_HEIGHT = 128.dp
/** About the height of a pinned piano chord's card, until one is laid out */
private val PIANO_CHORD_HEIGHT = 88.dp

/** The height of the drag handle under [PinnedChords], which is all it adds to their height */
private val ROWS_HANDLE_HEIGHT = 24.dp

/** The width of the drag handle on [ChordRail]'s edge, which reaches over the tab and the chords, so it's only as big as a finger needs */
private val HANDLE_TOUCH_WIDTH = 32.dp

/** A flat root or bass note in a chord's (English) name */
private val FLAT_NOTE = Regex("[A-G]b")

/** How opaque the pinned chords are while dragged shut, about to be unpinned */
private const val SHUT_ALPHA = 0.4f
/** The height of the drag handle on [ChordRail]'s edge, and the width of the one under [PinnedChords] */
private val HANDLE_TOUCH_HEIGHT = 72.dp

/** How wide [fadingEdges] fades each edge */
private val FADE_WIDTH = 24.dp

/** Fades out the start or end of a scrolling row while there's more to scroll to that way, so it's clear the chords go on */
private fun Modifier.fadingEdges(scrollState: ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = FADE_WIDTH.toPx()
        if (scrollState.canScrollBackward) {
            drawRect(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade),
                blendMode = BlendMode.DstIn,
            )
        }
        if (scrollState.canScrollForward) {
            drawRect(
                brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/** The rounded card a pinned chord is drawn on, with its [title] above */
@Composable
private fun ChordCard(
    title: String,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.width(width),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            content()
        }
    }
}

/** A pinned piano chord: [voicing] on a small keyboard */
@Composable
private fun PianoChordChip(
    voicing: PianoChordVoicing,
    title: String,
    notation: ChordNotation,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    ChordCard(title = title, width = PIANO_CHORD_WIDTH, onClick = onClick, modifier = modifier) {
        PianoKeyboard(
            voicing = voicing,
            // the names are only read out, spelled as the chord's is
            useFlats = FLAT_NOTE.containsMatchIn(voicing.chordId),
            notation = notation,
            modifier = Modifier
                .width(106.dp)
                .height(60.dp)
        )
    }
}

/** A pinned chord's small fretboard diagram, without finger numbers or string labels */
@Composable
private fun ChordDiagramChip(
    chord: ChordVariation,
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    ChordCard(title = title, width = CHORD_DIAGRAM_WIDTH, onClick = onClick, modifier = modifier) {
        ChordDiagram(
            variation = chord,
            modifier = Modifier
                .width(80.dp)
                .height(100.dp),
            showFingerNumbers = false,
            showStringLabels = false,
            mutedStringText = "x",
            openStringText = "",
            labelTextSize = 10.sp,
        )
    }
}


/** Preview of pinned guitar chords. */
@Preview
@Composable
private fun PinnedChordsPreview() {
    val chords = listOf(
        ChordVariation("Am_1", "Am", arrayListOf(
            ChordMarker.Note(fret = 1, string = 2),
            ChordMarker.Note(fret = 2, string = 3),
            ChordMarker.Note(fret = 2, string = 4)
        ), arrayListOf(
            ChordMarker.Open(string = 1)
        ), arrayListOf(
            ChordMarker.Muted(string = 6)
        ), arrayListOf(), Instrument.Guitar, "E A D G B E"),
        ChordVariation("G_1", "G", arrayListOf(
            ChordMarker.Note(fret = 3, string = 1),
            ChordMarker.Note(fret = 2, string = 5),
            ChordMarker.Note(fret = 3, string = 6)
        ), arrayListOf(
            ChordMarker.Open(string = 2),
            ChordMarker.Open(string = 3),
            ChordMarker.Open(string = 4)
        ), arrayListOf(), arrayListOf(), Instrument.Guitar, "E A D G B E"),
        ChordVariation("C_1", "C", arrayListOf(
            ChordMarker.Note(fret = 1, string = 2),
            ChordMarker.Note(fret = 2, string = 4),
            ChordMarker.Note(fret = 3, string = 5)
        ), arrayListOf(
            ChordMarker.Open(string = 1),
            ChordMarker.Open(string = 3)
        ), arrayListOf(
            ChordMarker.Muted(string = 6)
        ), arrayListOf(), Instrument.Guitar, "E A D G B E"),
        ChordVariation(
            "F_1",
            "F",
            arrayListOf(
                ChordMarker.Note(fret = 2, string = 3),
                ChordMarker.Note(fret = 3, string = 4),
                ChordMarker.Note(fret = 3, string = 5)
            ),
            arrayListOf(),
            arrayListOf(),
            arrayListOf(ChordMarker.Bar(fret = 1, startString = 1, endString = 6),),
            Instrument.Guitar,
            "E A D G B E"
        )
    )

    AppTheme {
        PinnedChords(chords = chords, instrument = Instrument.Guitar)
    }
}

/** Preview of pinned 7-string guitar chords. */
@Preview
@Composable
private fun PinnedSevenStringChordsPreview() {
    // frets string 1 (high e) first, the low B last; -1 is muted
    val shapes = mapOf(
        "C" to listOf(0, 1, 0, 2, 3, -1, -1),
        "E" to listOf(0, 0, 1, 2, 2, 0, -1),
        "G" to listOf(3, 0, 0, 0, 2, 3, -1),
        "Bb" to listOf(1, 3, 3, 3, 1, -1, -1),
    )
    val chords = shapes.map { (name, frets) ->
        ChordVariation(
            "${name}_1",
            name,
            frets.withIndex().filter { it.value > 0 }.mapTo(ArrayList()) { ChordMarker.Note(fret = it.value, string = it.index + 1) },
            frets.withIndex().filter { it.value == 0 }.mapTo(ArrayList()) { ChordMarker.Open(string = it.index + 1) },
            frets.withIndex().filter { it.value < 0 }.mapTo(ArrayList()) { ChordMarker.Muted(string = it.index + 1) },
            arrayListOf(),
            Instrument.SevenStringGuitar,
            "B E A D G B E",
        )
    }

    AppTheme {
        PinnedChords(chords = chords, instrument = Instrument.SevenStringGuitar)
    }
}

/** Preview of pinned piano chords. */
@Preview
@Composable
private fun PinnedPianoChordsPreview() {
    val pianoChords = listOf("Am", "G/B", "C", "Fmaj7").mapNotNull { PianoChord.voicings(it)?.firstOrNull() }

    AppTheme {
        PinnedChords(chords = emptyList(), pianoChords = pianoChords, instrument = Instrument.Piano)
    }
}
