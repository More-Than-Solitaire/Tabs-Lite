package com.gbros.tabslite.ui.tab

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.tab.TabContentBlock

/** How tall a line of lyrics with its chords is, in text sizes, as [TabContentBlockView] spaces them */
private const val LYRIC_LINE_HEIGHT = 2.8f

/** The room above a line of lyrics */
private val LYRIC_LINE_SPACE = 4.dp

/** How visible what's under the end of a column is, where the next column repeats it */
private const val REPEATED_ALPHA = 0.15f

/**
 * The tab in columns: its list, which is as tall as the columns on top of each other, so it scrolls as it does without them, and
 * whose items [InColumns] moves to where their column is.
 */
@Stable
internal class TabColumns(private val list: LazyListState) {
    /** Where the columns are, or null before the list is laid out */
    var layout by mutableStateOf<SongColumnsLayout?>(null)

    /** The text size the columns are counted for, in sp: as it was before a pinch until that ends, so they don't jump under the fingers */
    var settledFontSizeSp by mutableFloatStateOf(0f)

    /** How much of the list's height one column is, 0 to 1 */
    val columnFraction: Float get() = layout?.let { it.height.toFloat() / it.listHeight } ?: 1f

    /** The columns the list's item [index] is in */
    fun columnsOf(index: Int): ItemColumns {
        val items = list.layoutInfo.visibleItemsInfo
        // they're in order, and each item asks on every frame the list scrolls
        val item = items.getOrNull(index - (items.firstOrNull()?.index ?: 0))?.takeIf { it.index == index }
        val layout = layout
        if (item == null || layout == null) return ItemColumns.NONE
        return ItemColumns(layout.columnsHolding(item.offset, item.size), layout.columnsShowing(item.offset, item.size))
    }
}

/** The columns an item of the list is in: [SongColumnsLayout.columnsHolding] and [SongColumnsLayout.columnsShowing] */
internal data class ItemColumns(val holding: List<Int>, val showing: List<Int>) {
    companion object {
        /** For an item that isn't laid out */
        val NONE = ItemColumns(emptyList(), emptyList())
    }
}

/** The columns to show the tab of [state] in, scrolled by [list], or null when it's shown as one because there's no [room] for more */
@Composable
internal fun rememberTabColumns(state: TabUiState, list: LazyListState, room: Boolean): TabColumns? {
    if (state.songColumns == SongColumns.One || !room) return null
    return remember(list) { TabColumns(list).apply { settledFontSizeSp = state.fontSizeSp } }
}

/** How many characters the longest line that can't wrap has, or 0 if every line can */
internal fun longestFixedLine(content: List<TabContentBlock>): Int =
    content.filter { it.monospace }.maxOfOrNull { block -> block.content.text.lines().maxOf { it.trimEnd().length } } ?: 0

/**
 * Where the columns are on a page of [size] with text [fontSizeSp] big, as many as fit with [countedFontSizeSp]. The rest is as
 * [tabColumns] has it.
 */
internal fun Density.songColumnsLayout(
    chosen: SongColumns,
    size: IntSize,
    top: Int,
    bottom: Int,
    longestFixedLine: Int,
    fontSizeSp: Float,
    countedFontSizeSp: Float = fontSizeSp,
): SongColumnsLayout {
    val overlap = (LYRIC_LINE_HEIGHT * fontSizeSp).sp.roundToPx() + LYRIC_LINE_SPACE.roundToPx()
    val gap = SongColumnsLayout.GAP_DP.dp.roundToPx()
    val fitting = SongColumnsLayout.columnCount(chosen, size.width.toDp().value, countedFontSizeSp.sp.toDp().value, longestFixedLine)
    // text so big that a column is only a line or two would barely move on from one column to the next
    val count = if (size.height - bottom - top < overlap * 3) 1 else fitting
    return SongColumnsLayout(
        count = count,
        width = (size.width - gap * (count - 1)) / count,
        gap = gap,
        height = size.height,
        top = top,
        bottom = size.height - bottom,
        overlap = overlap,
    )
}

/**
 * Makes the list as tall as its [columns] on top of each other, while it takes the room of the screen. [chosen], [longestFixedLine]:
 * as [SongColumnsLayout.columnCount]; [top], [bottom]: how much of the screen the system's bars and the remote cover, in pixels.
 */
internal fun Modifier.tabColumns(columns: TabColumns, chosen: SongColumns, longestFixedLine: Int, fontSizeSp: Float, top: Int, bottom: Int): Modifier =
    layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val layout = songColumnsLayout(chosen, IntSize(width, height), top, bottom, longestFixedLine, fontSizeSp, columns.settledFontSizeSp)
        columns.layout = layout
        val list = measurable.measure(constraints.copy(minHeight = layout.listHeight, maxHeight = layout.listHeight))
        layout(width, height) { list.place(0, 0) }
    }

/**
 * The list's item [index] in its column of [columns]; as it is if that's null. An item that's cut at the end of every column it's in is
 * there in each, so all of it can be tapped. [content] gets what turns a y on the screen into one down the list.
 */
@Composable
internal fun InColumns(columns: TabColumns?, index: Int, content: @Composable (toListY: (Float) -> Float) -> Unit) {
    if (columns == null) {
        content { it }
        return
    }
    // where an item is in the list changes on every frame it scrolls, but the columns it's in rarely do, so only that places or draws it again
    val itemColumns by remember(columns, index) { derivedStateOf { columns.columnsOf(index) } }
    val copies by remember(columns, index) { derivedStateOf { itemColumns.holding.size.coerceAtLeast(1) } }
    // the column each copy was last placed in
    val placedIn = remember { IntArray(MAX_COLUMNS) }
    Layout(
        content = {
            repeat(copies) { copy ->
                key(copy) {
                    Column { content { y -> y + placedIn[copy] * (columns.layout?.stride ?: 0) } }
                }
            }
        },
        modifier = Modifier
            // a screen reader would otherwise go across the columns line by line
            .semantics {
                isTraversalGroup = true
                traversalIndex = index.toFloat()
            }
            .drawWithContent {
                drawContent()
                drawInOtherColumns(columns.layout, itemColumns, copies) { drawContent() }
            },
    ) { measurables, constraints ->
        val width = columns.layout?.width ?: constraints.maxWidth
        val placeables = measurables.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
        val height = placeables.maxOf { it.height }
        layout(constraints.maxWidth, height) {
            // read here and not as it's composed, so it changes columns in the frame the list scrolls in
            val holding = itemColumns.holding
            val layout = columns.layout
            placeables.forEachIndexed { copy, placeable ->
                val column = holding.getOrNull(copy) ?: if (copy == 0) 0 else return@forEachIndexed
                placedIn[copy] = column
                placeable.place(layout?.left(column) ?: 0, -column * (layout?.stride ?: 0))
            }
        }
    }
}

/** The most columns there can be */
private val MAX_COLUMNS = SongColumns.entries.maxOf { it.most }

/** Draws an item, as [drawItem] does in the first column that holds it, in those of [itemColumns] that show some of it but have none of its [copies] */
private fun DrawScope.drawInOtherColumns(layout: SongColumnsLayout?, itemColumns: ItemColumns, copies: Int, drawItem: () -> Unit) {
    // nearly always
    if (layout == null || itemColumns.showing.size < 2) return
    val placed = itemColumns.holding.take(copies)
    val from = placed.firstOrNull() ?: return
    for (column in itemColumns.showing - placed.toSet()) {
        val left = layout.left(column).toFloat()
        val up = column * layout.stride.toFloat()
        // only this column, as the item may have copies in others
        clipRect(left = left, top = -up, right = left + layout.width, bottom = size.height - up) {
            translate(left = left - layout.left(from), top = from * layout.stride - up) { drawItem() }
        }
    }
}

/** Over the list, between its [columns]: a line, and a fade where a column ends or starts partway through a line of the tab */
internal fun Modifier.columnEdges(columns: TabColumns, background: Color, divider: Color): Modifier = drawBehind {
    val layout = columns.layout ?: return@drawBehind
    val fadeIn = 12.dp.toPx()
    for (column in 0 until layout.count) {
        val left = layout.left(column).toFloat()
        val width = layout.width.toFloat()
        if (column > 0) {
            drawRect(
                Brush.verticalGradient(listOf(background, background.copy(alpha = 0f)), startY = layout.top.toFloat(), endY = layout.top + fadeIn),
                topLeft = Offset(left, layout.top.toFloat()),
                size = Size(width, fadeIn),
            )
            drawLine(
                color = divider,
                start = Offset(left - layout.gap / 2f, layout.top + fadeIn),
                end = Offset(left - layout.gap / 2f, layout.bottom - fadeIn),
                strokeWidth = 1.dp.toPx(),
            )
        }
        if (column < layout.count - 1) {
            val end = layout.bottom.toFloat()
            val start = end - layout.overlap
            drawRect(
                Brush.verticalGradient(listOf(background.copy(alpha = 0f), background.copy(alpha = 1f - REPEATED_ALPHA)), startY = start, endY = end),
                topLeft = Offset(left, start),
                size = Size(width, end - start),
            )
            drawRect(background, topLeft = Offset(left, end), size = Size(width, size.height - end))
        }
    }
}
