package com.gbros.tabslite.view.songversionlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.view.ratingicon.RatingIcon

@Composable
fun SongVersionListItem(song: Tab, onClick: () -> Unit){
    Card(
        modifier = Modifier
            .clickable(onClick = onClick)
            .focusable()
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(all = 5.dp)
        ){
            Text(
                text = stringResource(R.string.tab_version_number, song.version),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
            )
            RatingIcon(rating = song.rating)
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .width(48.dp)
            ) {
                Text(
                    text = song.votes.toString(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = 1.dp)
                )
            }
        }
    }
}

@Composable @Preview
private fun SongVersionListItemPreview() {
    val tabForTest = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")
    SongVersionListItem(song = tabForTest) {}
}