package com.gbros.tabslite.ui.tab

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.data.tab.TabContentBlock

/**
 * The gap between columns
 */
private val COLUMN_GAP = 32.dp

/**
 * Where the pages of a tab shown in columns are, so a page turner can turn to them
 */
class TabPagePositions {
    /**
     * The top of each page, in pixels from the top of [TabColumnsLayout]
     */
    var pageTops: List<Int> = emptyList()

    /**
     * The height of a full page, in pixels
     */
    var pageHeight: Int = 0
}

/**
 * Shows a tab's [blocks] in [columns] columns, in pages [pageHeight] tall: the first column top to
 * bottom, then the next, and so on to the next page below. A block is never split between columns,
 * and a heading moves to the next column with the block after it (see [TabPageLayout.paginate]).
 *
 * @param pageHeight The height of the screen the tab is shown in, so each page fills it
 * @param topPadding The space at the top of each page, such as under the status bar
 * @param bottomPadding The space at the bottom of each page, such as above the navigation bar
 * @param positions Set to where the pages are, each time they're laid out
 */
@Composable
fun TabColumnsLayout(
    blocks: List<TabContentBlock>,
    columns: Int,
    pageHeight: Dp,
    topPadding: Dp,
    bottomPadding: Dp,
    positions: TabPagePositions,
    modifier: Modifier = Modifier,
    block: @Composable (index: Int, block: TabContentBlock) -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            blocks.forEachIndexed { index, contentBlock ->
                key(index) { block(index, contentBlock) }
            }
        },
    ) { measurables, constraints ->
        val gap = COLUMN_GAP.roundToPx()
        val columnWidth = ((constraints.maxWidth - gap * (columns - 1)) / columns).coerceAtLeast(0)
        val placeables = measurables.map { it.measure(Constraints(maxWidth = columnWidth)) }
        val top = topPadding.roundToPx()
        val bottom = bottomPadding.roundToPx()
        val fullPage = pageHeight.roundToPx()
        val pages = TabPageLayout.paginate(
            heights = placeables.map { it.height },
            columnHeight = fullPage - top - bottom,
            columns = columns,
            keepWithNext = { TabPageLayout.isHeading(blocks[it]) },
        )

        // every page fills the screen, except the last, and a page with a block taller than the
        // screen is as tall as that block
        val pageHeights = pages.mapIndexed { pageIndex, page ->
            val tallestColumn = page.maxOf { column -> column.sumOf { placeables[it].height } }
            val contentHeight = top + tallestColumn + bottom
            if (pageIndex == pages.lastIndex) contentHeight else maxOf(fullPage, contentHeight)
        }
        val pageTops = pageHeights.runningFold(0) { y, height -> y + height }.dropLast(1)
        positions.pageTops = pageTops
        positions.pageHeight = fullPage

        layout(constraints.maxWidth, pageHeights.sum()) {
            pages.forEachIndexed { pageIndex, page ->
                page.forEachIndexed { columnIndex, column ->
                    val x = columnIndex * (columnWidth + gap)
                    var y = pageTops[pageIndex] + top
                    column.forEach { blockIndex ->
                        val placeable = placeables[blockIndex]
                        placeable.placeRelative(x, y)
                        y += placeable.height
                    }
                }
            }
        }
    }
}
