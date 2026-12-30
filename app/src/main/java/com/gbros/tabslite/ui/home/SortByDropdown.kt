package com.gbros.tabslite.ui.home

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.ListMaxWidth
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.readableWidth

/** The button above a list that says how it's sorted and opens the ways it can be */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SortByDropdown(selected: T?, options: List<T>, label: @Composable (T) -> String, onSelected: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { },  // the button opens and closes it
        modifier = Modifier.readableWidth(ListMaxWidth),  // above the list, as wide as it
    ) {
        Button(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.secondary)
        ) {
            // a long name takes another line rather than the room of the arrow
            Text(stringResource(R.string.sort_by, selected?.let { label(it) } ?: ""), modifier = Modifier.weight(1f, fill = false))
            ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
        }

        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (option in options) {
                DropdownMenuItem(
                    text = { Text(text = label(option)) },
                    onClick = { expanded = false; onSelected(option) }
                )
            }
        }
    }
}

/** This sort order's name, as the Sort By button and menu show it */
@Composable
fun SortBy.label(): String = stringResource(
    when (this) {
        SortBy.DateAdded -> R.string.sort_by_date_added
        SortBy.Popularity -> R.string.sort_by_popularity
        SortBy.ArtistName -> R.string.sort_by_artist_name
        SortBy.Name -> R.string.sort_by_title
        SortBy.NotPlayedRecently -> R.string.sort_by_not_played_recently
        SortBy.MostPlayed -> R.string.sort_by_most_played
        SortBy.NewlyAdded -> R.string.sort_by_newly_added
    }
)

/** This playlist sort order's name, as the Sort By button and menu show it */
@Composable
fun PlaylistsSortBy.label(): String = stringResource(
    when (this) {
        PlaylistsSortBy.Name -> R.string.sort_by_title
        PlaylistsSortBy.DateAdded -> R.string.sort_by_date_added
        PlaylistsSortBy.DateModified -> R.string.sort_by_date_modified
    }
)
