package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * A card for one song
 *
 * @param modifier Applied to the row inside the card rather than the card, so a click's ripple is
 * clipped to the card's shape
 * @param selected Whether the song is picked (see [SongSelection]), which highlights it
 */
@Composable
fun SongListItem(
    modifier: Modifier = Modifier,
    song: Tab,
    selected: Boolean = false,
) {
    Card(colors = songCardColors(selected)) {
        SongListItemRow(song = song, selected = selected, modifier = modifier)
    }
}

/**
 * The colours of a song's card, highlighted while the song is picked
 */
@Composable
fun songCardColors(selected: Boolean): CardColors =
    if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors()

/**
 * What a song's card shows, for a card that holds more than the song (a playlist's drag handle)
 */
@Composable
fun SongListItemRow(song: Tab, selected: Boolean, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .absolutePadding(5.dp, 5.dp, 5.dp, 5.dp)
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = stringResource(R.string.song_selected),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
        ) {
            Text(
                text = song.songName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = song.artistName,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (song.isPrivate && song.isSharedWithOthers) {
            val people = song.readers.size - 1
            Icon(
                imageVector = Icons.Default.Group,
                contentDescription = pluralStringResource(R.plurals.label_shared_with_count, people, people),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            TabTypeBadge(text = song.tabType?.label() ?: song.type)
            if (song.isPrivate || song.status == Tab.STATUS_PENDING) {
                // a short chip without the touch target padding (it does nothing when tapped), so
                // these items are hardly taller than ones with a version
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    TabStatusChip(isPrivate = song.isPrivate, modifier = Modifier.padding(top = 2.dp).height(24.dp))
                }
            } else {
                Text(text = stringResource(R.string.tab_version_abbreviation, song.version))
            }
        }
    }
}

@Composable @Preview
private fun SongListItemPreview(){
    val tabForTest = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")
    AppTheme {
        Column {
            SongListItem(song = tabForTest)
            SongListItem(song = tabForTest.copy(status = Tab.STATUS_PRIVATE))
            SongListItem(song = tabForTest.copy(status = Tab.STATUS_PENDING))
            SongListItem(song = tabForTest, selected = true)
        }
    }
}
