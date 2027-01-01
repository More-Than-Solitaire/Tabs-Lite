package com.gbros.tabslite

import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.testing.SampleApp

/** A [SampleApp] with nothing in it yet, showing tabs in [defaultFontSize] points (the iPhone app's size if it's null). This is what puts it in the framework, and only the debug one is compiled with it. */
fun createSampleApp(
    edition: Edition,
    account: AccountUser,
    onTabSaved: (Tab) -> Unit,
    onDraftsChanged: (List<DraftSummary>) -> Unit,
    onTagsChanged: (List<SongTag>, Map<Int, Set<String>>) -> Unit,
    onSettingsChanged: (Settings) -> Unit,
    onPlaylistsChanged: (List<Playlist>, List<PlaylistEntry>) -> Unit,
    onAccountChanged: (isSignedIn: Boolean, hasPro: Boolean) -> Unit,
    defaultFontSize: Float?,
): SampleApp = SampleApp(edition, account, onTabSaved, onDraftsChanged, onTagsChanged, onSettingsChanged, onPlaylistsChanged, onAccountChanged, defaultFontSize)
