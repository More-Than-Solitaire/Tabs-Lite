package com.gbros.tabslite.ui.tab

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import android.icu.text.CompactDecimalFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.tvFieldKeys
import com.gbros.tabslite.ui.common.ProportionallyFilledStar
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/** How wide the version picker is, before the user's font size makes it wider */
private val VERSIONS_WIDTH = 192.dp
/** The least room to leave beside the version picker, before the user's font size, or it goes below instead */
private val MIN_DETAILS_WIDTH = 140.dp

/** The tab's difficulty, tuning (each left out if blank), capo and key, beside (or with large text, above) a dropdown of the song's versions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabSummary(
    difficulty: String,
    tuning: String,
    /** The capo fret, or 0 for no capo */
    capo: Int,
    key: String,
    version: Int,
    songVersions: List<Tab>,
    onNavigateToTabById: (String) -> Unit,
    /** Shown under the version dropdown, as wide as it (the simplify chords button), or null for nothing */
    belowVersions: (@Composable (Modifier) -> Unit)? = null,
    /** Whether to show the version picker (and [belowVersions]); a TV has them in its settings panel instead */
    showVersions: Boolean = true,
) {
    var versionDropdownExpanded by remember { mutableStateOf(false) }

    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier = Modifier
            .windowInsetsPadding(
                WindowInsets(
                    left = WindowInsets.safeDrawing.asPaddingValues().calculateStartPadding(
                        LayoutDirection.Ltr
                    ),
                    right = WindowInsets.safeContent.asPaddingValues().calculateEndPadding(
                        LayoutDirection.Ltr
                    )
                )
            )
            .fillMaxWidth(),
    ) {
        val versionsWidth = VERSIONS_WIDTH * fontScale
        val beside = maxWidth - versionsWidth >= MIN_DETAILS_WIDTH * fontScale
        val details = @Composable { modifier: Modifier ->
            Column(modifier) {
                // left out when they aren't known
                if (difficulty.isNotBlank()) {
                    Text(
                        text = stringResource(id = R.string.tab_difficulty, difficulty),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                if (tuning.isNotBlank()) {
                    Text(
                        text = stringResource(id = R.string.tab_tuning, tuning),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Text(
                    text = stringResource(id = R.string.tab_capo, capoText(capo)),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(id = R.string.tab_key, key),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
        val versions = @Composable {
            Column(modifier = Modifier.width(versionsWidth)) {
                ExposedDropdownMenuBox(
                    expanded = versionDropdownExpanded,
                    onExpandedChange = { versionDropdownExpanded = !versionDropdownExpanded },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TextField(
                        value = stringResource(R.string.tab_version_number, version),
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = versionDropdownExpanded) },
                        colors = ExposedDropdownMenuDefaults.textFieldColors(),
                        modifier = Modifier.fillMaxWidth().tvFieldKeys { versionDropdownExpanded = true }.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = versionDropdownExpanded,
                        onDismissRequest = { versionDropdownExpanded = false }
                    ) {
                        songVersions.forEach { selectionOption ->
                            DropdownMenuItem(
                                text = {
                                    Row (
                                        modifier = Modifier.heightIn(min = 24.dp)
                                    ) {
                                        Text(stringResource(R.string.tab_version_number, selectionOption.version))
                                        // versions only some people can see, or that aren't approved yet
                                        if (selectionOption.isPrivate || selectionOption.status == Tab.STATUS_PENDING) {
                                            Icon(
                                                imageVector = if (selectionOption.isPrivate) Icons.Default.Lock else Icons.Default.HourglassTop,
                                                contentDescription = stringResource(if (selectionOption.isPrivate) R.string.label_private_tab else R.string.label_tab_under_review),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(start = 6.dp).size(18.dp).align(Alignment.CenterVertically),
                                            )
                                        }
                                        if (selectionOption.votes > 0) {
                                            Spacer(Modifier.weight(1f))
                                            val numStars = String.format(LocalConfiguration.current.locales[0], "%.1f", selectionOption.rating)
                                            Text(numStars, modifier = Modifier.padding(horizontal = 4.dp))
                                            ProportionallyFilledStar(fillPercentage = (selectionOption.rating / 5.0).toFloat().coerceIn(0f, 1f), modifier = Modifier.width(18.dp))
                                            Text("(${roundToThousands(selectionOption.votes)})", modifier = Modifier.padding(start = 4.dp))
                                        }
                                    }
                                },
                                onClick = {
                                    onNavigateToTabById(selectionOption.tabId)
                                    versionDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
                belowVersions?.invoke(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        when {
            !showVersions -> details(Modifier.fillMaxWidth())
            beside -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                details(Modifier.weight(1f))
                versions()
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                details(Modifier.fillMaxWidth())
                versions()
            }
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
@Composable @Preview
private fun TabSummaryPreview() {
    val tab = Tab(
        tabId = "0",
        songName = "Three Little Birds and a lot lot more long title",
        artistName = "Bob Marley with a long artist name as well",
        version = 1
    )

    AppTheme {
        TabSummary(
            difficulty = "expert",
            tuning = "E A D G B E",
            capo = 2,
            key = "C",
            version = 1,
            songVersions = listOf(tab, tab.copy(tabId = "1", version = 2, status = Tab.STATUS_PRIVATE), tab.copy(tabId = "2", version = 3, status = Tab.STATUS_PENDING)),
            onNavigateToTabById = {}
        )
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
