package com.gbros.tabslite.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.SongFilterUiState

/** Below the favorites that are in the picked playlist: how many of its songs aren't favorites, and a button that opens it */
@Composable
fun MoreInPlaylist(more: SongFilterUiState.MoreInPlaylist, onOpenPlaylist: (playlistId: Int) -> Unit, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Text(
            text = pluralStringResource(R.plurals.favorites_filter_more_in_playlist, more.count, more.count, more.title),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        TextButton(onClick = { onOpenPlaylist(more.playlistId) }) { Text(stringResource(R.string.action_open_playlist)) }
    }
}
