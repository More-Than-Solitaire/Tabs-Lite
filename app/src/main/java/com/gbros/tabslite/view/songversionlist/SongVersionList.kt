package com.gbros.tabslite.view.songversionlist

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.data.tab.Tab

@Composable
fun SongVersionList(songVersions: List<Tab>, navigateToTabByTabId: (id: String) -> Unit){
    LazyColumn{
        items(songVersions) { version ->
            SongVersionListItem(song = version) {
                navigateToTabByTabId(version.tabId)
            }
        }
    }
}

@Composable @Preview
private fun SongVersionListPreview() {
    val tabForTest1 = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")
    val tabForTest2 = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")
    val tabListForTest = listOf(tabForTest1, tabForTest2)

    SongVersionList(tabListForTest, {})
}