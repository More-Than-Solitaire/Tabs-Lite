package com.gbros.tabslite.ui.create

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.toFontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.ListMaxWidth
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.theme.AppTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The route of the guide to writing tabs */
@Serializable
data object TabGuideRoute

/** Opens the guide to writing tabs */
fun NavController.navigateToTabGuide() {
    navigate(TabGuideRoute)
}

/** Registers the guide's destination */
fun NavGraphBuilder.tabGuideScreen(onNavigateBack: () -> Unit) {
    composable<TabGuideRoute> { TabGuideScreen(onNavigateBack = onNavigateBack) }
}

/** How many pages the guide has */
private const val PAGES = 3

/** The line of lyrics in the first page's picture. In the public domain, and not translated: it's an example of a tab. */
private const val EXAMPLE_LYRICS = "Amazing grace"
/** The chords above [EXAMPLE_LYRICS], over the words they're played on */
private const val EXAMPLE_CHORDS = "G       C"
/** How many characters of [EXAMPLE_LYRICS] are before the cursor */
private const val EXAMPLE_CURSOR = 8

/** A window lower than this (a phone held sideways) shows the picture beside the words */
private val MIN_STACKED_HEIGHT = 480.dp

/** How to write a tab and what moderators approve, a picture and a sentence or two on each of three pages */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabGuideScreen(onNavigateBack: () -> Unit) {
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.tab_guide_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.generic_action_back))
                }
            },
        )
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            when (page) {
                0 -> GuidePage(R.string.tab_guide_chords_title, listOf(R.string.tab_guide_chords)) { ChordsPicture() }
                1 -> GuidePage(R.string.tab_guide_music_title, listOf(R.string.tab_guide_music, R.string.tab_guide_whole_tab)) { MusicPicture() }
                else -> GuidePage(R.string.tab_guide_share_title, listOf(R.string.tab_guide_share)) { SharePicture() }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.readableWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            PageDots(current = pager.currentPage, modifier = Modifier.weight(1f))
            val last = pager.currentPage == PAGES - 1
            Button(onClick = { if (last) onNavigateBack() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) {
                Text(stringResource(if (last) R.string.tab_guide_start else R.string.generic_action_next))
            }
        }
    }
}

/** A page of the guide: its [picture], with [title] and the sentences of [text] under it, or beside it where there's little height */
@Composable
private fun GuidePage(@StringRes title: Int, text: List<Int>, picture: @Composable () -> Unit) {
    val words: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            text.forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    val frame: @Composable (Modifier) -> Unit = { modifier ->
        // the words under it say the same
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.extraLarge, modifier = modifier.clearAndSetSemantics {}) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) { picture() }
        }
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // large text can need more than the screen
        val scroll = Modifier.verticalScroll(rememberScrollState())
        if (maxHeight < MIN_STACKED_HEIGHT && maxWidth > maxHeight) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                modifier = scroll.readableWidth(ListMaxWidth).padding(horizontal = 24.dp),
            ) {
                frame(Modifier.weight(1f).height(160.dp))
                words(Modifier.weight(1f))
            }
        } else {
            Column(modifier = scroll.readableWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                frame(Modifier.fillMaxWidth().height(240.dp))
                words(Modifier.padding(top = 24.dp))
            }
        }
    }
}

/** A line of lyrics with the cursor before a word, and the bar of chords to pick from */
@Composable
private fun ChordsPicture() {
    val mono = remember { Font(R.font.roboto_mono_regular).toFontFamily() }
    val style = MaterialTheme.typography.titleMedium.copy(fontFamily = mono)
    val accent = MaterialTheme.colorScheme.primary
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column {
            Text(EXAMPLE_CHORDS, style = style.copy(fontWeight = FontWeight.Bold), color = accent, maxLines = 1)
            Text(
                text = EXAMPLE_LYRICS,
                style = style,
                maxLines = 1,
                modifier = Modifier.drawWithContent {
                    drawContent()
                    // every character is as wide in this font
                    val x = size.width * EXAMPLE_CURSOR / EXAMPLE_LYRICS.length
                    drawLine(accent, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExampleChip("G", picked = false)
            ExampleChip("C", picked = true)
            ExampleChip("+ " + stringResource(R.string.label_create_tab_chord), picked = false)
        }
    }
}

/** A chord to pick in [ChordsPicture], filled in if it's the one [picked] */
@Composable
private fun ExampleChip(text: String, picked: Boolean) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = if (picked) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/** What belongs in a tab, and what doesn't */
@Composable
private fun MusicPicture() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MarkedLine(Icons.Default.Check, MaterialTheme.colorScheme.primary, R.string.tab_guide_music_yes)
        MarkedLine(Icons.Default.Close, MaterialTheme.colorScheme.error, R.string.tab_guide_music_no)
    }
}

/** A line of [MusicPicture], after a tick or a cross */
@Composable
private fun MarkedLine(icon: ImageVector, tint: Color, @StringRes text: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
    }
}

/** The review's Keep private switch, turned off */
@Composable
private fun SharePicture() {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Icon(Icons.Default.Lock, contentDescription = null)
            Text(stringResource(R.string.label_keep_private), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = false, onCheckedChange = null)
        }
    }
}

/** A dot for each page, the [current] one filled in */
@Composable
private fun PageDots(current: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.tab_guide_page, current + 1, PAGES)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.semantics { contentDescription = description }) {
        repeat(PAGES) { page ->
            val color = if (page == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(8.dp).background(color, CircleShape))
        }
    }
}

/** Offers the guide above the editor. Reading it keeps the card, which is the only way back to the guide; [onDismiss] closes it for good. */
@Composable
fun TabGuideCard(onOpenGuide: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant), modifier = modifier) {
        Row {
            // on one row where it fits: a phone held sideways has little height left for the editor
            FlowRow(
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f).padding(start = 16.dp),
            ) {
                Text(stringResource(R.string.tab_guide_card), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
                TextButton(onClick = onOpenGuide, contentPadding = PaddingValues(end = 12.dp)) {
                    Text(stringResource(R.string.tab_guide_card_action))
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.generic_action_dismiss))
            }
        }
    }
}

/** Preview of [TabGuideScreen] */
@PhoneAndTabletPreviews
@Composable
private fun TabGuideScreenPreview() {
    AppTheme { TabGuideScreen(onNavigateBack = {}) }
}

/** Preview of [TabGuideCard] */
@Preview
@Composable
private fun TabGuideCardPreview() {
    AppTheme { TabGuideCard(onOpenGuide = {}, onDismiss = {}) }
}
