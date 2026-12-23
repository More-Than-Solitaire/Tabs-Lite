package com.gbros.tabslite.ui.tab

import androidx.compose.material.icons.filled.Info
import android.icu.text.CompactDecimalFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.difficultyLabel
import com.gbros.tabslite.ui.common.versionDetails
import com.gbros.tabslite.ui.common.versionTitle
import com.gbros.tabslite.ui.theme.AppTheme
import java.util.Locale

/** The narrowest header that fits the tab's details and its controls on one row, before the user's font size */
private val ONE_ROW_WIDTH = 600.dp
/** The narrowest the version menu gets, so a version's details and rating fit beside each other */
private val VERSION_MENU_MIN_WIDTH = 280.dp

/**
 * The tab's details on one line ([tabDetails]), with the picker of the song's versions and the other [controls] below,
 * or beside it where it's wide. Whatever doesn't fit on a row goes on the next.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TabSummary(
    difficulty: String,
    tuning: String,
    /** The capo fret, or 0 for no capo */
    capo: Int,
    key: String,
    version: Int,
    /** The ID of the tab shown, which is marked in the version menu */
    tabId: String,
    songVersions: List<Tab>,
    /** [TabUiState.versionMarks] */
    versionMarks: Map<String, VersionMarks> = emptyMap(),
    onNavigateToTabById: (String) -> Unit,
    /** Whether to show the version picker and [controls]; a TV has them in its settings panel instead */
    showVersions: Boolean = true,
    /** Shown after the version picker (simplifying and transposing the chords) */
    controls: @Composable () -> Unit = {},
) {
    val text = tabDetails(difficulty = difficulty, tuning = tuning, capo = capo, key = key)
    val details = @Composable { modifier: Modifier ->
        if (text.isNotEmpty()) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
        }
    }
    if (!showVersions) return details(Modifier)

    val pickers = @Composable {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            VersionPicker(version = version, tabId = tabId, songVersions = songVersions, versionMarks = versionMarks, onNavigateToTabById = onNavigateToTabById)
            controls()
        }
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= ONE_ROW_WIDTH * LocalDensity.current.fontScale) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                details(Modifier.weight(1f, fill = false))
                pickers()
            }
        } else {
            Column {
                details(Modifier)
                pickers()
            }
        }
    }
}

/** The tab's difficulty, capo, key and tuning on one line, leaving out what isn't known and no capo; may be empty */
@Composable
private fun tabDetails(difficulty: String, tuning: String, capo: Int, key: String): String = listOfNotNull(
    difficultyLabel(difficulty),
    if (capo > 0) stringResource(R.string.song_version_capo, capo) else null,
    if (key.isNotBlank()) stringResource(R.string.tab_key, key) else null,
    tuning.ifBlank { null },
).joinToString(" · ")

/** A button with the version shown, which opens a menu of [songVersions] in the order given, each with what sets it apart and its rating */
@Composable
private fun VersionPicker(
    version: Int,
    tabId: String,
    songVersions: List<Tab>,
    versionMarks: Map<String, VersionMarks>,
    onNavigateToTabById: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, contentPadding = PaddingValues(start = 12.dp, end = 8.dp)) {
            Text(stringResource(R.string.tab_version_number, version), maxLines = 1)
            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.tab_tv_versions))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            songVersions.forEach { option ->
                val current = option.tabId == tabId
                DropdownMenuItem(
                    text = { VersionOption(option, versionMarks[option.tabId], current) },
                    leadingIcon = {
                        if (current) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    onClick = {
                        expanded = false
                        if (!current) onNavigateToTabById(option.tabId)
                    },
                    modifier = Modifier.widthIn(min = VERSION_MENU_MIN_WIDTH),
                )
            }
        }
    }
}

/** What the version menu says about [version], which a screen reader calls selected if it's the [current] one */
@Composable
private fun VersionOption(version: Tab, marks: VersionMarks?, current: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp).semantics { selected = current }) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(versionTitle(version), modifier = Modifier.weight(1f, fill = false))
                VersionMarkIcons(marks)
            }
            val details = versionDetails(version)
            if (details.isNotBlank()) {
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // versions only some people can see, or that aren't approved yet
        val statusIcon = when (version.status) {
            Tab.STATUS_PRIVATE -> Icons.Default.Lock to R.string.label_private_tab
            Tab.STATUS_PENDING -> Icons.Default.HourglassTop to R.string.label_tab_under_review
            Tab.STATUS_REJECTED -> Icons.Default.Info to R.string.label_tab_not_approved
            else -> null
        }
        if (statusIcon != null) {
            Icon(
                imageVector = statusIcon.first,
                contentDescription = stringResource(statusIcon.second),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 6.dp).size(18.dp),
            )
        }
        if (version.votes > 0) {
            val stars = String.format(LocalConfiguration.current.locales[0], "%.1f", version.rating)
            Text(stars, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
            ProportionallyFilledStar(fillPercentage = (version.rating / 5.0).toFloat().coerceIn(0f, 1f), modifier = Modifier.width(18.dp))
            Text("(${roundToThousands(version.votes)})", modifier = Modifier.padding(start = 4.dp))
        }
    }
}

/** [number] in the locale's short form (like 12K), rounded down to whole thousands from 1000. */
fun roundToThousands(number: Int): String {
    val formatter = CompactDecimalFormat.getInstance(Locale.getDefault(), CompactDecimalFormat.CompactStyle.SHORT)

    if (number < 1000) return formatter.format(number)
    return formatter.format((number / 1000) * 1000)
}

/** Preview of a summary with private and pending versions. */
@Composable @Preview(showBackground = true, widthDp = 384)
private fun TabSummaryPreview() {
    val tab = Tab(tabId = "0", songName = "Three Little Birds", artistName = "Bob Marley", version = 1)
    AppTheme {
        TabSummary(
            difficulty = "novice",
            tuning = "E A D G B E",
            capo = 2,
            key = "C",
            version = 1,
            tabId = "0",
            songVersions = listOf(tab, tab.copy(tabId = "1", version = 2, status = Tab.STATUS_PRIVATE), tab.copy(tabId = "2", version = 3, status = Tab.STATUS_PENDING)),
            versionMarks = mapOf("0" to VersionMarks(isFavorite = true, inPlaylist = true), "1" to VersionMarks(isOwn = true)),
            onNavigateToTabById = {},
        ) {
            SimplifyChordsButton(state = SimplifyChordsUiState(), onClick = {})
            TabTransposeControls(currentTransposition = 0, {}, {}, {})
        }
    }
}

/** The capo position as text, with an ordinal number (e.g. "2nd Fret") */
@Composable
internal fun capoText(capo: Int): String {
    val capoNumber = capo.toString()
    return when {
        capo == 0 -> stringResource(R.string.capo_zero)
        capo == 11 -> stringResource(R.string.capo_11, capoNumber) // 11th, 12th, 13th are exceptions
        capo == 12 -> stringResource(R.string.capo_12, capoNumber)
        capo == 13 -> stringResource(R.string.capo_13, capoNumber)
        capo % 10 == 1 -> stringResource(R.string.capo_number_ending_in_1, capoNumber)
        capo % 10 == 2 -> stringResource(R.string.capo_number_ending_in_2, capoNumber)
        capo % 10 == 3 -> stringResource(R.string.capo_number_ending_in_3, capoNumber)
        else -> stringResource(R.string.capo_generic, capoNumber)
    }
}
