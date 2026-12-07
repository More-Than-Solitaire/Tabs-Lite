package com.gbros.tabslite.view.songlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.gbros.tabslite.R
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.view.card.InfoCard

/**
 * The view including both the list of songs and the dropdown for sorting them
 */
@Composable
fun SongListView(
    modifier: Modifier = Modifier,
    viewState: ISongListViewState,
    navigateByPlaylistEntryId: Boolean,
    navigateToTabByPlaylistEntryId: (playlistEntryId: Int) -> Unit,
    navigateToTabById: (id: String) -> Unit,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    emptyListText: String = stringResource(id = R.string.message_empty_list),
){
    Column {
        val songs = viewState.songs.observeAsState(listOf())
        if (songs.value.isEmpty()) {
            // no songs
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(all = 16.dp)
            ) {
                InfoCard(text = emptyListText)
            }
        } else {
            LazyColumn(
                verticalArrangement = verticalArrangement,
                modifier = modifier
            ) {
                item {
                    Spacer(modifier = Modifier.height(height = 6.dp))
                    Spacer(modifier = Modifier.windowInsetsPadding(WindowInsets(
                        top = WindowInsets.safeDrawing.getTop(LocalDensity.current),
                    )))
                }
                items(songs.value) { song ->
                    SongListItem(
                        modifier = Modifier.clickable {
                            if (navigateByPlaylistEntryId) {
                                navigateToTabByPlaylistEntryId(song.entry.entryId)
                            } else {
                                navigateToTabById(song.tab.tabId)
                            }
                        },
                        song = song.tab,
                    )
                }
                item {
                    Spacer(modifier = Modifier.height(height = 24.dp))
                    Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.safeContent))
                }
            }
        }
    }
}

@Composable @Preview
private fun SongListViewPreview(){
    val tabForTest1 = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")
    val tabForTest2 = Tab(tabId = "1", songId = "0", songName = "Long Time Ago", songGenre = "rock", artistName = "CoolGuyz", artistId = "1", versionsCount = 5, type = "Chords", version = 1, votes = 4, rating = 3.6, date = 1234, tonalityName = "C", difficulty = "expert", capo = 2, contributorUserName = "Joe Blow")
    val tabListForTest = MutableLiveData(listOf(tabForTest1, tabForTest2).mapIndexed { i, tab -> PlaylistTab(tab, PlaylistEntry(entryId = i, playlistId = 1, tabId = tab.tabId, nextEntryId = null, prevEntryId = null, dateAdded = 1234, transpose = 0)) })

    val viewState = SongListViewStateForTest(
        songs = tabListForTest,
        sortBy = MutableLiveData(SortBy.Name)
    )

    AppTheme {
        SongListView(
            viewState = viewState,
            navigateToTabById = {},
            navigateToTabByPlaylistEntryId = {},
            navigateByPlaylistEntryId = false
        )
    }
}

private class SongListViewStateForTest(
    override val songs: LiveData<List<PlaylistTab>>,
    override val sortBy: LiveData<SortBy>
) : ISongListViewState