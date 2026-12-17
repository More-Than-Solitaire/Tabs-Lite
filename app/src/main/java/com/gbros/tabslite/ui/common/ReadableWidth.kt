package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The widest a form (settings, account, a tab's details) gets: on a tablet, wider lines are hard to
 * read and fields far apart, so the form keeps this width in the middle of the screen
 */
val FormMaxWidth = 600.dp

/**
 * The widest a list of songs or playlists gets, in the middle of the screen. Wide enough for a row's
 * title, artist and details side by side, narrow enough that the eye finds the next row
 */
val ListMaxWidth = 720.dp

/**
 * Centers this content and makes it [maxWidth] wide, or the whole width on narrower screens (phones)
 */
fun Modifier.readableWidth(maxWidth: Dp = FormMaxWidth): Modifier =
    this.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = maxWidth).fillMaxWidth()

/**
 * Content padding that lets a list scroll under the navigation bar while its last item still ends
 * above it, with [extra] space around the list
 */
@Composable
fun navigationBarPadding(extra: Dp = 0.dp): PaddingValues =
    PaddingValues(start = extra, top = extra, end = extra, bottom = extra + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())

/**
 * Gives [content] the content padding that centers a scrolling list at most [maxWidth] wide: the
 * list's own [contentPadding], plus whatever is needed on each side. Padding the list's content,
 * rather than making the list narrower, keeps it scrolling with a drag anywhere across the screen.
 * On screens narrower than [maxWidth] (phones) it's just [contentPadding].
 */
@Composable
fun CenteredListWidth(
    modifier: Modifier = Modifier,
    maxWidth: Dp = ListMaxWidth,
    contentPadding: PaddingValues = PaddingValues(),
    content: @Composable (contentPadding: PaddingValues) -> Unit,
) {
    BoxWithConstraints(modifier = modifier) {
        val side = if (constraints.hasBoundedWidth) ((this.maxWidth - maxWidth) / 2).coerceAtLeast(0.dp) else 0.dp
        val direction = LocalLayoutDirection.current
        content(
            PaddingValues(
                start = contentPadding.calculateStartPadding(direction) + side,
                top = contentPadding.calculateTopPadding(),
                end = contentPadding.calculateEndPadding(direction) + side,
                bottom = contentPadding.calculateBottomPadding(),
            )
        )
    }
}
