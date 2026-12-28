package com.gbros.tabslite.ui.common

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.filled.MarkUnreadChatAlt
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.instrumentId
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * A card for one song, highlighted while [selected] (see [SongSelection]); [modifier] goes on the row inside the card,
 * so a click's ripple is clipped to the card's shape. [tags] are the names of the user's tags on it, and [detail] a line under the artist. [hasNewResponse] marks it with an icon: moderators answered about it.
 */
@Composable
fun SongListItem(
    modifier: Modifier = Modifier,
    song: Tab,
    selected: Boolean = false,
    hasNewResponse: Boolean = false,
    tags: List<String> = emptyList(),
    detail: String? = null,
) {
    Card(colors = songCardColors(selected)) {
        SongListItemRow(song = song, showSelectedIcon = selected, hasNewResponse = hasNewResponse, tags = tags, detail = detail, modifier = modifier)
    }
}

/** The colours of a song's card, highlighted while the song is picked */
@Composable
fun songCardColors(selected: Boolean): CardColors =
    if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors()

/**
 * What a song's card shows, for a card that holds more than the song (a playlist's drag handle);
 * [showSelectedIcon] draws a check mark in front of the song, and [hasNewResponse] an icon after it: moderators answered
 * about it, and the user hasn't seen that yet. The names of the user's [tags] on it go under the artist, on one line, after [detail].
 */
@Composable
fun SongListItemRow(song: Tab, showSelectedIcon: Boolean, modifier: Modifier = Modifier, hasNewResponse: Boolean = false, tags: List<String> = emptyList(), detail: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .absolutePadding(5.dp, 5.dp, 5.dp, 5.dp)
    ) {
        if (showSelectedIcon) {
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
            if (detail != null) Text(text = detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (tags.isNotEmpty()) {
                val description = stringResource(R.string.song_tags_description, tags.joinToString())
                Text(
                    text = tags.joinToString(TAG_SEPARATOR),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { contentDescription = description },
                )
            }
        }
        if (hasNewResponse) NewReviewResponseIcon(modifier = Modifier.padding(horizontal = 8.dp))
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
            TabTypeBadge(text = song.tabType?.let { tabKindLabel(it, song.instrumentId) } ?: song.type)
            if (song.status in listOf(Tab.STATUS_PRIVATE, Tab.STATUS_PENDING, Tab.STATUS_REJECTED)) {
                // a short badge, so these items are hardly taller than ones with a version; tapping
                // it opens the song like tapping anywhere else on the item
                TabStatusChip(song.status, modifier = Modifier.padding(top = 2.dp).heightIn(min = 24.dp))
            } else {
                Text(text = stringResource(R.string.tab_version_abbreviation, song.version))
            }
        }
    }
}

/** What goes between the names of a song's tags */
const val TAG_SEPARATOR = " \u00b7 "

/** The icon on a tab in a list that moderators answered about, until the user has seen the answer */
@Composable
fun NewReviewResponseIcon(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Default.MarkUnreadChatAlt,
        contentDescription = stringResource(R.string.label_new_review_response),
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}

/** Preview of [SongListItem] as approved, private, pending, declined with a new answer, and picked */
@Composable @Preview
private fun SongListItemPreview(){
    val tabForTest = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")
    AppTheme {
        Column {
            SongListItem(song = tabForTest, tags = listOf("Campfire", "Easy"))
            SongListItem(song = tabForTest.copy(status = Tab.STATUS_PRIVATE))
            SongListItem(song = tabForTest.copy(status = Tab.STATUS_PENDING))
            SongListItem(song = tabForTest.copy(status = Tab.STATUS_REJECTED), hasNewResponse = true)
            SongListItem(song = tabForTest, selected = true)
        }
    }
}
