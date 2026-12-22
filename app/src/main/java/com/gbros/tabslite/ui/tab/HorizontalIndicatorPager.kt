package com.gbros.tabslite.ui.tab

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme

/** A horizontal pager of [pageCount] pages drawn by [content], with a row of dots below showing the current page, read out as [pageDescription]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HorizontalIndicatorPager(modifier: Modifier = Modifier, pageCount: Int, pageDescription: (@Composable (page: Int) -> String)? = null, content: @Composable PagerScope.(page: Int) -> Unit) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val pagerState = rememberPagerState(pageCount = { pageCount })
        val indicatorScrollState = rememberLazyListState()

        LaunchedEffect(key1 = pagerState.currentPage, block = {
            val size = indicatorScrollState.layoutInfo.visibleItemsInfo.size
            if (size > 1) {
                val currentPage = pagerState.currentPage
                val lastVisibleIndex =
                    indicatorScrollState.layoutInfo.visibleItemsInfo.last().index
                val firstVisibleItemIndex = indicatorScrollState.firstVisibleItemIndex

                if (currentPage > lastVisibleIndex - 1) {
                    indicatorScrollState.animateScrollToItem(currentPage - size + 2)
                } else if (currentPage <= firstVisibleItemIndex + 1) {
                    indicatorScrollState.animateScrollToItem((currentPage - 1).coerceAtLeast(0))
                }
            }
        })
        HorizontalPager(
            state = pagerState,
            pageContent = content
        )

        val activeColor = MaterialTheme.colorScheme.outline
        val inactiveColor = MaterialTheme.colorScheme.outlineVariant

        val currentDescription = pageDescription?.invoke(pagerState.currentPage)
        LazyRow(
            state = indicatorScrollState,
            userScrollEnabled = false,
            modifier = Modifier
                .clearAndSetSemantics {
                    if (currentDescription != null) {
                        contentDescription = currentDescription
                        liveRegion = LiveRegionMode.Polite
                    }
                }
                .width(((6 + 16) * 2 + 3 * (10 + 16)).dp)
                // the height of the biggest dot: halfway through switching pages, the dot growing and the one
                // shrinking are both smaller than that, which made the whole card shift up and back
                .height((10 + 16).dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(pageCount) { iteration ->
                val color = if (pagerState.currentPage == iteration) activeColor else inactiveColor
                item(key = "item$iteration") {
                    val currentPage = pagerState.currentPage
                    // sized by the current page only: sizing by what's visible made the dots
                    // resize again as the row scrolled to follow the page, which looked like a glitch
                    val size by animateDpAsState(
                        targetValue = if (iteration == currentPage) 10.dp else 6.dp,
                        label = "horizontal indicator size"
                    )
                    Box(
                        modifier = Modifier
                            .padding(8.dp)
                            .background(color, CircleShape)
                            .size(size)
                    )
                }
            }
        }
    }
}

/** Preview of a pager of 100 pages. */
@OptIn(ExperimentalFoundationApi::class)
@Composable @Preview
fun HorizontalIndicatorPagerPreview() {
    AppTheme {
        Box(modifier = Modifier.background(color = MaterialTheme.colorScheme.background)) {
            HorizontalIndicatorPager(pageCount = 100) {
                Box(
                    modifier = Modifier
                        .fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Page $it", color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    }
}
