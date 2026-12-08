package com.gbros.tabslite.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Offers Tabs Lite Pro users to suggest the song that's playing, at the bottom of the open search
 * bar (just above the keyboard)
 */
@Composable
fun NowPlayingBanner(onTurnOn: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().padding(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 16.dp, top = 12.dp)
        ) {
            Icon(imageVector = Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.padding(top = 2.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(id = R.string.now_playing_banner_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = stringResource(id = R.string.now_playing_banner_description),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 2.dp)
                )
                TextButton(onClick = onTurnOn, modifier = Modifier.padding(top = 4.dp)) {
                    Text(text = stringResource(id = R.string.now_playing_banner_turn_on))
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(id = R.string.now_playing_banner_dismiss))
            }
        }
    }
}

@Composable @Preview
private fun NowPlayingBannerPreview() {
    AppTheme {
        NowPlayingBanner(onTurnOn = {}, onDismiss = {})
    }
}
