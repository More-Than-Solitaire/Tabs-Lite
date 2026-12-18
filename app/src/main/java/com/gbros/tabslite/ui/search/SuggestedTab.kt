package com.gbros.tabslite.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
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
                .padding(all = 4.dp),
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
            Text(
                text = suggestion.tab.songName,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1
            )

            Spacer(modifier = Modifier.weight(1f, fill=true))

            Text(
                text = suggestion.tab.artistName,
                fontStyle = FontStyle.Italic,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                modifier = Modifier
                    .padding(start = 6.dp)
            )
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
