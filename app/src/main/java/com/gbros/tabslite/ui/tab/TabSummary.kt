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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.editedAgo
import com.gbros.tabslite.ui.common.label
import androidx.compose.material3.HorizontalDivider
import com.gbros.tabslite.ui.common.difficultyLabel
import com.gbros.tabslite.ui.common.versionMenuDetails
import com.gbros.tabslite.ui.common.versionMenuTitle
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.theme.AppTheme
import java.util.Locale

/** The narrowest header that fits the tab's details and its controls on one row, before the user's font size */
private val ONE_ROW_WIDTH = 600.dp
/** Between the header's buttons */
private val CONTROLS_SPACING = 4.dp
/** Between the tab's details */
private const val DETAILS_SEPARATOR = " · "
/** The narrowest the version menu gets, so a version's details and rating fit beside each other */
private val VERSION_MENU_MIN_WIDTH = 280.dp

/**
 * The tab's details on one line ([TabDetails]), with the [controls] and, at the right edge, the picker of the song's versions
 * below, or beside it where it's wide, and then the [chips] ([HeaderControls]).
 */
@Composable
fun TabSummary(
    difficulty: String,
    tuning: String,
    /** The capo fret, or 0 for no capo */
    capo: Int,
    key: String,
    /** The key shown and the ones to choose from, in place of [key] and [capo]; null if the tab has no chords */
    keyPicker: KeyPickerState? = null,
    version: Int,
    /** The ID of the tab shown, which is marked in the version menu */
    tabId: String,
    /** [TabUiState.versionGroups] */
    versionGroups: List<VersionGroup>,
    /** [TabUiState.versionMarks] */
    versionMarks: Map<String, VersionMarks> = emptyMap(),
    onNavigateToTabById: (String) -> Unit,
    /** [TabUiState.drafts] */
    drafts: List<DraftSummary> = emptyList(),
    /** Opens the editor for one of [drafts] */
    onNavigateToDraft: (DraftSummary) -> Unit = {},
    /** The version menu opened */
    onVersionsOpened: () -> Unit = {},
    /** Whether to show the version picker and [controls]; a TV has them in its settings panel instead */
    showVersions: Boolean = true,
    /** Shown before the version picker (transposing and simplifying the chords) */
    controls: @Composable () -> Unit = {},
    /** The user's tags on the tab, and the chips to add a tag and a note; each is an item of its own */
    chips: @Composable () -> Unit = {},
) {
    val details = @Composable { modifier: Modifier -> TabDetails(difficulty, tuning, capo, key, keyPicker, modifier) }
    if (!showVersions) return details(Modifier)

    val versions = @Composable {
        VersionPicker(version, tabId, versionGroups, versionMarks, drafts, onNavigateToTabById, onNavigateToDraft, onVersionsOpened)
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= ONE_ROW_WIDTH * LocalDensity.current.fontScale) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CONTROLS_SPACING)) {
                    Box(Modifier.weight(1f)) { details(Modifier) }
                    controls()
                    versions()
                }
                HeaderControls(controls = {}, versions = {}, chips = chips)
            }
        } else {
            Column {
                details(Modifier)
                HeaderControls(controls, versions, chips)
            }
        }
    }
}

/** The room above and below the chips; little, since it pushes the music down, and Compose widens where they take touches */
private val CHIPS_PADDING = 2.dp

/** Items on one row of [HeaderControls], which has [maxWidth] for them, [gap] apart */
private class HeaderRow(private val maxWidth: Int, private val gap: Int) {
    /** The items, from the start of the row */
    val items = mutableListOf<Placeable>()

    /** How wide the items are together */
    var width = 0
        private set

    /** The height of the tallest item, or 0 without any */
    val height: Int get() = items.maxOfOrNull { it.height } ?: 0

    /** Whether there's room for an item [itemWidth] wide */
    fun fits(itemWidth: Int): Boolean = (if (items.isEmpty()) 0 else width + gap) + itemWidth <= maxWidth

    /** Puts [item] at the end */
    fun add(item: Placeable) {
        width += item.width + if (items.isEmpty()) 0 else gap
        items += item
    }
}

/**
 * The [controls], the picker of [versions] at the end of their row, and the [chips] on the rows below. A picker that doesn't
 * fit beside the controls shares the chips' first row, rather than taking one of its own.
 */
@Composable
private fun HeaderControls(controls: @Composable () -> Unit, versions: @Composable () -> Unit, chips: @Composable () -> Unit) {
    Layout(contents = listOf(controls, versions, chips), modifier = Modifier.fillMaxWidth()) { (controlItems, versionItems, chipItems), constraints ->
        val fullWidth = constraints.maxWidth
        val gap = CONTROLS_SPACING.roundToPx()
        val chipsPadding = CHIPS_PADDING.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val version = versionItems.firstOrNull()?.measure(loose)

        /** The rows of [items], going on from [first] */
        fun rows(items: List<Measurable>, first: HeaderRow): List<HeaderRow> {
            val rows = mutableListOf(first)
            for (item in items) {
                val placeable = item.measure(loose)
                if (!rows.last().fits(placeable.width)) rows += HeaderRow(fullWidth, gap)
                rows.last().add(placeable)
            }
            return rows
        }

        val controlRows = rows(controlItems, HeaderRow(fullWidth, gap)).filter { it.items.isNotEmpty() }
        val versionBesideControls = version != null && controlRows.lastOrNull()?.fits(version.width) == true
        val versionWithChips = version?.takeUnless { versionBesideControls }
        val chipRows = rows(chipItems, HeaderRow(fullWidth - (versionWithChips?.let { it.width + gap } ?: 0), gap))
            .filterIndexed { i, row -> row.items.isNotEmpty() || (i == 0 && versionWithChips != null) }

        /** Each row with its top and height, and the version picker if it's at the row's end */
        class PlacedRow(val row: HeaderRow, val version: Placeable?, val top: Int, val height: Int)

        var y = 0
        val placed = mutableListOf<PlacedRow>()
        for ((i, row) in controlRows.withIndex()) {
            val atEnd = version?.takeIf { versionBesideControls && i == controlRows.lastIndex }
            val height = maxOf(row.height, atEnd?.height ?: 0)
            placed += PlacedRow(row, atEnd, y, height)
            y += height
        }
        if (chipRows.isNotEmpty()) y += chipsPadding
        for ((i, row) in chipRows.withIndex()) {
            if (i > 0) y += gap
            val atEnd = versionWithChips?.takeIf { i == 0 }
            val height = maxOf(row.height, atEnd?.height ?: 0)
            placed += PlacedRow(row, atEnd, y, height)
            y += height
        }
        if (chipRows.isNotEmpty()) y += chipsPadding

        layout(fullWidth, y) {
            for (line in placed) {
                var x = 0
                for (item in line.row.items) {
                    item.placeRelative(x, line.top + (line.height - item.height) / 2)
                    x += item.width + gap
                }
                line.version?.let { it.placeRelative(fullWidth - it.width, line.top + (line.height - it.height) / 2) }
            }
        }
    }
}

/** The tab's difficulty, capo, key and tuning on one line if they fit, leaving out what isn't known and no capo; may be empty */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabDetails(difficulty: String, tuning: String, capo: Int, key: String, keyPicker: KeyPickerState?, modifier: Modifier) {
    val before = listOfNotNull(
        difficultyLabel(difficulty),
        if (keyPicker == null && capo > 0) stringResource(R.string.song_version_capo, capo) else null,
        if (keyPicker == null && key.isNotBlank()) stringResource(R.string.tab_key, key) else null,
    )
    val picker = keyPicker?.takeIf { it.summary().isNotEmpty() }
    val after = listOfNotNull(tuning.ifBlank { null })
    CompositionLocalProvider(
        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        if (picker == null) {
            val text = (before + after).joinToString(DETAILS_SEPARATOR)
            if (text.isNotEmpty()) Text(text, modifier = modifier)
        } else {
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically, modifier = modifier) {
                if (before.isNotEmpty()) Text(before.joinToString(DETAILS_SEPARATOR, postfix = DETAILS_SEPARATOR))
                KeyPicker(picker)
                if (after.isNotEmpty()) Text(after.joinToString(DETAILS_SEPARATOR, prefix = DETAILS_SEPARATOR))
            }
        }
    }
}

/** A button with the version shown, which opens a menu of [versionGroups], each version with what sets it apart and its rating, after the user's [drafts] for the song */
@Composable
private fun VersionPicker(
    version: Int,
    tabId: String,
    versionGroups: List<VersionGroup>,
    versionMarks: Map<String, VersionMarks>,
    drafts: List<DraftSummary>,
    onNavigateToTabById: (String) -> Unit,
    onNavigateToDraft: (DraftSummary) -> Unit,
    onOpened: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = {
                expanded = true
                onOpened()
            },
            contentPadding = PaddingValues(start = 10.dp, end = 6.dp),
        ) {
            Text(stringResource(R.string.tab_version_number, version), maxLines = 1)
            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.tab_tv_versions))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            // first, since the versions can take more than the screen's height
            drafts.forEach { draft ->
                DropdownMenuItem(
                    text = { DraftOption(draft) },
                    leadingIcon = { Icon(Icons.Default.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = {
                        expanded = false
                        onNavigateToDraft(draft)
                    },
                    modifier = Modifier.widthIn(min = VERSION_MENU_MIN_WIDTH),
                )
            }
            if (drafts.isNotEmpty()) HorizontalDivider()
            VersionGroups(versionGroups, Modifier.widthIn(min = VERSION_MENU_MIN_WIDTH)) { option ->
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

/** What the version menu says about [draft]: that it's a draft, what of, and when it was last edited */
@Composable
private fun DraftOption(draft: DraftSummary) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("${stringResource(R.string.label_draft)} · ${draft.kind.label()}")
        val details = draft.editedAgo() ?: draft.firstLine
        if (details.isNotBlank()) {
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** What the version menu says about [version], which a screen reader calls selected if it's the [current] one */
@Composable
private fun VersionOption(version: Tab, marks: VersionMarks?, current: Boolean) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { selected = current }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Text(versionMenuTitle(version), modifier = Modifier.weight(1f, fill = false))
                VersionMarkIcons(marks)
                VersionStatusIcon(version.status)
            }
            if (version.votes > 0) {
                val stars = String.format(LocalConfiguration.current.locales[0], "%.1f", version.rating)
                Text(stars, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
                ProportionallyFilledStar(fillPercentage = (version.rating / 5.0).toFloat().coerceIn(0f, 1f), modifier = Modifier.width(18.dp))
                Text("(${roundToThousands(version.votes)})", modifier = Modifier.padding(start = 4.dp))
            }
        }
        val details = versionMenuDetails(version)
        if (details.isNotBlank()) {
            // one line under the rating too, so a song's menu usually fits below its button
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** An icon for a version only some people can see or that isn't approved yet, from its [status]; nothing for others */
@Composable
private fun VersionStatusIcon(status: String) {
    val (icon, label) = when (status) {
        Tab.STATUS_PRIVATE -> Icons.Default.Lock to R.string.label_private_tab
        Tab.STATUS_PENDING -> Icons.Default.HourglassTop to R.string.label_tab_under_review
        Tab.STATUS_REJECTED -> Icons.Default.Info to R.string.label_tab_not_approved
        Tab.STATUS_TAKEDOWN -> Icons.Default.Block to R.string.label_tab_taken_down
        else -> return
    }
    Icon(
        imageVector = icon,
        contentDescription = stringResource(label),
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp).size(18.dp),
    )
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
            versionGroups = listOf(
                VersionGroup(NewTabKind.Chords, listOf(tab, tab.copy(tabId = "1", version = 2, status = Tab.STATUS_PRIVATE), tab.copy(tabId = "2", version = 3, status = Tab.STATUS_PENDING))),
                VersionGroup(NewTabKind.BassTabs, listOf(tab.copy(tabId = "3"))),
            ),
            versionMarks = mapOf("0" to VersionMarks(isFavorite = true, inPlaylist = true), "1" to VersionMarks(isOwn = true)),
            onNavigateToTabById = {},
        ) {
            TabTransposeControls(currentTransposition = 0, {}, {}, {})
            SimplifyChordsButton(state = SimplifyChordsUiState(), onClick = {})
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
