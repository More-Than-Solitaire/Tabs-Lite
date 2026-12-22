package com.gbros.tabslite.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.Playlist.Companion.FAVORITES_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.Playlist.Companion.TOP_TABS_PLAYLIST_ID
import com.gbros.tabslite.data.playlist.TabSuggestion
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Whether the suggestion is a song in a playlist the user made: not one in Favorites or Popular
 * (whose playlist IDs are negative), and not a tab that's only saved on the device
 */
internal val TabSuggestion.isInUserPlaylist: Boolean
    get() = (entryId ?: 0) > 0 && (playlistId ?: 0) > 0

/** A suggested tab: its song and artist, with an icon for where it's saved (Favorites, Popular, a playlist) or a search icon */
@Composable
fun SuggestedTab(
    modifier: Modifier = Modifier,
    suggestion: TabSuggestion,
    onClick: () -> Unit,
) {
    Card(modifier = modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(all = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val icon = when {
                suggestion.playlistId == FAVORITES_PLAYLIST_ID -> Icons.Default.Favorite
                suggestion.playlistId == TOP_TABS_PLAYLIST_ID -> Icons.Default.Person
                suggestion.isInUserPlaylist -> ImageVector.vectorResource(id = R.drawable.ic_playlist_play)
                else -> ImageVector.vectorResource(id = R.drawable.ic_search_activity)
            }
            Icon(
                modifier = Modifier
                    .padding(end = 4.dp),
                imageVector = icon,
                contentDescription = null
            )
            StartAndEnd(spacing = 10.dp, modifier = Modifier.weight(1f)) {
                Text(
                    text = suggestion.tab.songName,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1
                )
                Text(
                    text = suggestion.tab.artistName,
                    fontStyle = FontStyle.Italic,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Lays out [content]'s two children at either end of the width, at least [spacing] apart. If they don't both fit,
 * the second is cut to half the width, or to what the first leaves if that's more, and the first gets the rest.
 */
@Composable
private fun StartAndEnd(spacing: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { (start, end), constraints ->
        val available = (constraints.maxWidth - spacing.roundToPx()).coerceAtLeast(0)
        val endMax = maxOf(available / 2, available - start.maxIntrinsicWidth(Constraints.Infinity))
        val endPlaceable = end.measure(Constraints(maxWidth = endMax))
        val startPlaceable = start.measure(Constraints(maxWidth = available - endPlaceable.width))
        val height = maxOf(startPlaceable.height, endPlaceable.height)
        layout(constraints.maxWidth, height) {
            startPlaceable.placeRelative(0, (height - startPlaceable.height) / 2)
            endPlaceable.placeRelative(constraints.maxWidth - endPlaceable.width, (height - endPlaceable.height) / 2)
        }
    }
}

/** Preview of [SuggestedTab] for a tab that isn't saved */
@Composable
@Preview
private fun SuggestedTabPreview() {
    val suggestion = previewSuggestion(
        songName = "Three Little Birds",
        artistName = "Bob Marley"
    )
    AppTheme {
        SuggestedTab(
            suggestion = suggestion,
            onClick = {}
        )
    }
}

/** Preview of [SuggestedTab] for a tab in Favorites */
@Composable
@Preview
private fun SuggestedTabPreviewFavorite() {
    val suggestion = previewSuggestion(
        playlistId = FAVORITES_PLAYLIST_ID,
        songName = "Three Little Birds",
        artistName = "Bob Marley"
    )
    AppTheme {
        SuggestedTab(
            suggestion = suggestion,
            onClick = {}
        )
    }
}

/** Preview of [SuggestedTab] for a tab in Popular */
@Composable
@Preview
private fun SuggestedTabPreviewPopular() {
    val suggestion = previewSuggestion(
        playlistId = TOP_TABS_PLAYLIST_ID,
        songName = "Three Little Birds",
        artistName = "Bob Marley"
    )
    AppTheme {
        SuggestedTab(
            suggestion = suggestion,
            onClick = {}
        )
    }
}

/** Preview of [SuggestedTab] for a tab in a user's playlist */
@Composable
@Preview
private fun SuggestedTabPreviewPlaylist() {
    val suggestion = previewSuggestion(
        entryId = 1,
        playlistId = 1,
        songName = "Three Little Birds",
        artistName = "Bob Marley"
    )
    AppTheme {
        SuggestedTab(
            suggestion = suggestion,
            onClick = {}
        )
    }
}

/** Preview of [SuggestedTab] with a long title and artist */
@Composable
@Preview
private fun SuggestedTabPreviewTextOverflow() {
    val suggestion = previewSuggestion(
        songName = "Three Little Birds and a lot lot more long title",
        artistName = "Bob Marley with a long artist name as well"
    )
    AppTheme {
        SuggestedTab(
            suggestion = suggestion,
            onClick = {}
        )
    }
}

/** Preview of [SuggestedTab] with a long title */
@Composable
@Preview
private fun SuggestedTabPreviewTextOverflowTitleOnly() {
    val suggestion = previewSuggestion(
        songName = "Three Little Birds and a lot lot more long title",
        artistName = "Bob"
    )
    AppTheme {
        SuggestedTab(
            suggestion = suggestion,
            onClick = {}
        )
    }
}

/** Preview of [SuggestedTab] with a long artist name */
@Composable
@Preview
private fun SuggestedTabPreviewTextOverflowArtistOnly() {
    val suggestion = previewSuggestion(
        songName = "Birds",
        artistName = "Bob with a very very long artist name that should overflow"
    )
    AppTheme {
        SuggestedTab(
            suggestion = suggestion,
            onClick = {}
        )
    }
}

/** A suggestion of a tab with only a song and artist name, for the previews */
private fun previewSuggestion(songName: String, artistName: String, playlistId: Int? = null, entryId: Int? = null) =
    TabSuggestion(Tab(tabId = "0", songName = songName, artistName = artistName), entryId = entryId, playlistId = playlistId)
