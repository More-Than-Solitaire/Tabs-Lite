package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** The playlist's [title] with buttons to go to the previous and next songs in it. */
@Composable
fun TabPlaylistNavigation(modifier: Modifier = Modifier, title: String, nextSongButtonEnabled: Boolean, previousSongButtonEnabled: Boolean, onNextSongClick: () -> Unit, onPreviousSongClick: () -> Unit) {
    Row(modifier = modifier) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .padding(all = 6.dp)
                        .weight(1f)
                )
                IconButton(enabled = previousSongButtonEnabled, onClick = onPreviousSongClick) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_skip_back) ,
                        contentDescription = stringResource(R.string.shortcut_previous_song)
                    )
                }
                IconButton(enabled = nextSongButtonEnabled, onClick = onNextSongClick) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_skip_forward),
                        contentDescription = stringResource(R.string.shortcut_next_song)
                    )
                }
            }
        }
    }
}

/** Preview of the first song of a playlist. */
@Composable @Preview
private fun TabPlaylistNavigationPreview() {
    AppTheme {
        TabPlaylistNavigation(
            title = "My Playlist",
            nextSongButtonEnabled = true,
            previousSongButtonEnabled = false,
            onPreviousSongClick = {},
            onNextSongClick = {})
    }
}