package com.gbros.tabslite.ui.tab

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * The tab's description (background on the song and notes on this version), shown as one line that
 * expands to all of it when tapped. Shows nothing when [text] is blank.
 *
 * @param key resets the description to one line when it changes (pass the tab ID)
 */
@Composable
fun TabDescription(text: String, key: String, modifier: Modifier = Modifier) {
    if (text.isBlank()) return

    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    // whether the collapsed line is cut off, so there's more to show
    var truncated by rememberSaveable(key, text) { mutableStateOf(false) }
    val tappable = expanded || truncated

    Text(
        text = text.trim(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (expanded) Int.MAX_VALUE else 1,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) truncated = it.hasVisualOverflow },
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets(
                    left = WindowInsets.safeDrawing.asPaddingValues().calculateStartPadding(LayoutDirection.Ltr),
                    right = WindowInsets.safeContent.asPaddingValues().calculateEndPadding(LayoutDirection.Ltr),
                ),
            )
            .fillMaxWidth()
            .animateContentSize()
            .clickable(
                enabled = tappable,
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.action_collapse_tab_description else R.string.action_expand_tab_description),
            ) { expanded = !expanded },
    )
}

@Composable @Preview
private fun TabDescriptionPreview() {
    AppTheme {
        TabDescription(
            text = "Written for their second album after a long tour. This version uses 7 and maj7 chords to be more true to the original, and the bridge is simply single strums.",
            key = "1",
        )
    }
}
