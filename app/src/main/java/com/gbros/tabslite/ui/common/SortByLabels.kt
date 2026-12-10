package com.gbros.tabslite.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gbros.tabslite.R

@Composable
fun SortBy.Companion.getString(entry: SortBy): String {
    return when (entry) {
        SortBy.DateAdded -> stringResource(id = R.string.sort_by_date_added)
        SortBy.Popularity -> stringResource(id = R.string.sort_by_popularity)
        SortBy.ArtistName -> stringResource(id = R.string.sort_by_artist_name)
        SortBy.Name -> stringResource(id = R.string.sort_by_title)
    }
}

@Composable
fun PlaylistsSortBy.Companion.getString(entry: PlaylistsSortBy): String {
    return when (entry) {
        PlaylistsSortBy.Name -> stringResource(id = R.string.sort_by_title)
        PlaylistsSortBy.DateAdded -> stringResource(id = R.string.sort_by_date_added)
        PlaylistsSortBy.DateModified -> stringResource(id = R.string.sort_by_date_modified)
    }
}
