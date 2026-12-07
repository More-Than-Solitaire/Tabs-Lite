package com.gbros.tabslite.view.tabview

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.gbros.tabslite.view.ratingicon.ProportionallyFilledStar
import com.gbros.tabslite.view.ratingicon.RatingPicker
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabSummary(
    difficulty: String,
    tuning: String,
    /**
     * The capo fret, or 0 for no capo
     */
    capo: Int,
    key: String,
    author: String,
    version: Int,
    songVersions: List<Tab>,
    /**
     * The tab's average rating from all users (0-5)
     */
    rating: Double,
    /**
     * How many users have rated the tab
     */
    votes: Int,
    /**
     * The signed in user's rating of this tab, or null if they haven't rated it
     */
    myRating: Int?,
    /**
     * Whether the user can rate the tab (they're signed in)
     */
    canRate: Boolean,
    onRate: (stars: Int) -> Unit,
    onSignInToRate: () -> Unit,
    onNavigateToTabById: (String) -> Unit) {
    var versionDropdownExpanded by remember { mutableStateOf(false) }

    Column(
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
        Row (
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = stringResource(id = R.string.tab_difficulty, difficulty),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(id = R.string.tab_tuning, tuning),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(id = R.string.tab_capo, capoText(capo)),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(id = R.string.tab_key, key),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            // versions dropdown to switch versions of this song
            ExposedDropdownMenuBox(
                expanded = versionDropdownExpanded,
                onExpandedChange = { versionDropdownExpanded = !versionDropdownExpanded },
                modifier = Modifier
                    .width(200.dp)
                    .padding(start = 8.dp)
            ) {
                TextField(
                    value = "Version $version",
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = versionDropdownExpanded) },
                    colors = ExposedDropdownMenuDefaults.textFieldColors(),
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                )
                ExposedDropdownMenu(
                    expanded = versionDropdownExpanded,
                    onDismissRequest = { versionDropdownExpanded = false }
                ) {
                    songVersions.forEach { selectionOption ->
                        DropdownMenuItem(
                            text = {
                                Row (
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text(stringResource(R.string.tab_version_number, selectionOption.version))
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
        }

        // author can be long so don't size the version dropdown based on this content
        Text(
            text = stringResource(id = R.string.tab_author, author),
            color = MaterialTheme.colorScheme.onBackground
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.tab_your_rating),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(end = 4.dp)
            )
            if (canRate) {
                RatingPicker(stars = myRating, onRate = onRate)
            } else {
                TextButton(onClick = onSignInToRate) {
                    Text(stringResource(id = R.string.tab_sign_in_to_rate))
                }
            }
            Spacer(Modifier.weight(1f))
            if (votes > 0) {
                val averageRating = String.format(LocalConfiguration.current.locales[0], "%.1f", rating)
                Text(
                    text = stringResource(id = R.string.tab_rating_summary, averageRating, roundToThousands(votes)),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(end = 4.dp)
                )
                ProportionallyFilledStar(fillPercentage = (rating / 5.0).toFloat().coerceIn(0f, 1f), modifier = Modifier.width(24.dp))
            }
        }
    }
}

fun roundToThousands(number: Int): String {
    val formatter = CompactDecimalFormat.getInstance(Locale.getDefault(), CompactDecimalFormat.CompactStyle.SHORT)

    if (number < 1000) return formatter.format(number)
    return formatter.format((number / 1000) * 1000)
}

@Composable @Preview
private fun TabSummaryPreview() {
    val tab = Tab(
        tabId = "0",
        songName = "Three Little Birds and a lot lot more long title",
        artistName = "Bob Marley with a long artist name as well",
        version = 1
    )

    AppTheme {
        Column {
            TabSummary(
                difficulty = "expert",
                tuning = "E A D G B E",
                capo = 2,
                key = "C",
                author = "Joe Blow",
                version = 1,
                songVersions = listOf(tab),
                rating = 4.3,
                votes = 1250,
                myRating = 4,
                canRate = true,
                onRate = {},
                onSignInToRate = {},
                onNavigateToTabById = {}
            )
            // signed out
            TabSummary(
                difficulty = "expert",
                tuning = "E A D G B E",
                capo = 2,
                key = "C",
                author = "Joe Blow",
                version = 1,
                songVersions = listOf(tab),
                rating = 0.0,
                votes = 0,
                myRating = null,
                canRate = false,
                onRate = {},
                onSignInToRate = {},
                onNavigateToTabById = {}
            )
        }
    }
}

/**
 * The capo position as text, with an ordinal number (e.g. "2nd Fret")
 */
@Composable
private fun capoText(capo: Int): String {
    val capoNumber = capo.toString()
    return when {
        capo == 0 -> "None"
        capo == 11 -> stringResource(R.string.capo_11, capoNumber) // 11th, 12th, 13th are exceptions
        capo == 12 -> stringResource(R.string.capo_12, capoNumber)
        capo == 13 -> stringResource(R.string.capo_13, capoNumber)
        capo % 10 == 1 -> stringResource(R.string.capo_number_ending_in_1, capoNumber)
        capo % 10 == 2 -> stringResource(R.string.capo_number_ending_in_2, capoNumber)
        capo % 10 == 3 -> stringResource(R.string.capo_number_ending_in_3, capoNumber)
        else -> stringResource(R.string.capo_generic, capoNumber)
    }
}
