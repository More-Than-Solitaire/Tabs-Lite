package com.gbros.tabslite.ui.create

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.theme.AppTheme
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

/** A point of the guide: its name, and a sentence or two about it */
private data class GuidePoint(@param:StringRes val title: Int, @param:StringRes val text: Int)

/** What's hard to guess about the editor */
private val HOW_IT_WORKS = listOf(
    GuidePoint(R.string.tab_guide_chords_title, R.string.tab_guide_chords),
    GuidePoint(R.string.tab_guide_capo_title, R.string.tab_guide_capo),
    GuidePoint(R.string.tab_guide_private_title, R.string.tab_guide_private),
)

/** The moderators' rules people are most likely to trip on; the full policy is `moderation/` in the backend's repository */
private val RULES = listOf(
    GuidePoint(R.string.tab_guide_rule_music_title, R.string.tab_guide_rule_music),
    GuidePoint(R.string.tab_guide_rule_credits_title, R.string.tab_guide_rule_credits),
    GuidePoint(R.string.tab_guide_rule_whole_song_title, R.string.tab_guide_rule_whole_song),
    GuidePoint(R.string.tab_guide_rule_details_title, R.string.tab_guide_rule_details),
    GuidePoint(R.string.tab_guide_rule_fixes_title, R.string.tab_guide_rule_fixes),
)

/** How to write a tab and what moderators approve, short enough to fit a phone's screen without scrolling */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabGuideScreen(onNavigateBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.tab_guide_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.generic_action_back))
                }
            },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // large text, or a phone held sideways, still needs it
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .readableWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GuideHeading(R.string.tab_guide_how_title)
            HOW_IT_WORKS.forEach { GuidePointText(it) }
            GuideHeading(R.string.tab_guide_rules_title, modifier = Modifier.padding(top = 8.dp))
            RULES.forEach { GuidePointText(it) }
            Text(
                text = stringResource(R.string.tab_guide_declined),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** The heading of a part of the guide */
@Composable
private fun GuideHeading(@StringRes text: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.semantics { heading() },
    )
}

/** A point of the guide, with its name above its text */
@Composable
private fun GuidePointText(point: GuidePoint) {
    Column {
        Text(text = stringResource(point.title), style = MaterialTheme.typography.titleSmall)
        Text(text = stringResource(point.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Text(stringResource(R.string.tab_guide_card), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp, bottom = 12.dp))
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
