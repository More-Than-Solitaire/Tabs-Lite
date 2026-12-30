package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.ui.common.TabPlace
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.utilities.UsageMetrics

/** Where the tab screen can go, built in `RootNavHost.kt`; a tab beside a list ([tabPane]) opens other tabs in its place */
data class TabNavigation(
    /** Closes the tab */
    val onBack: () -> Unit = {},
    /** Another tab in place of this one; the source is for usage metrics */
    val toTab: (tabId: String, source: UsageMetrics.TabSource) -> Unit = { _, _ -> },
    /** Another song in the playlist the tab was opened from */
    val toPlaylistEntry: (entryId: Int) -> Unit = {},
    /** This tab as the playlist entry it was just added as, still at this place */
    val asPlaylistEntry: (entryId: Int, place: TabPlace) -> Unit = { _, _ -> },
    /** The artist's songs */
    val toArtist: (artistId: String, artistName: String) -> Unit = { _, _ -> },
    /** Signing in, to rate the tab, write a note or use Smart Scroll */
    val toSignIn: () -> Unit = {},
    /** The account screen, to get Pro */
    val toAccount: () -> Unit = {},
    /** The editor for a new version */
    val toNewVersion: (songId: String, tabId: String) -> Unit = { _, _ -> },
    /** The editor for a fix */
    val toSuggestFix: (songId: String, tabId: String) -> Unit = { _, _ -> },
    /** The editor for the user's own tab */
    val toEditOwn: (songId: String, tabId: String) -> Unit = { _, _ -> },
    /** The editor for one of the user's drafts */
    val toDraft: (DraftSummary) -> Unit = {},
) {
    /** Another version of the song */
    val toVersion: (tabId: String) -> Unit = { toTab(it, UsageMetrics.TabSource.VERSION) }

    /** The next song in [playlist], if there is one */
    fun toNextSong(playlist: TabPlaylistUiState) {
        playlist.nextEntryId?.let(toPlaylistEntry)
    }

    /** The previous song in [playlist], if there is one */
    fun toPreviousSong(playlist: TabPlaylistUiState) {
        playlist.previousEntryId?.let(toPlaylistEntry)
    }
}

/** Does nothing, for previews and for tests of what a screen shows */
object NoTabActions : TabActions, TabChordActions, TabAutoscrollActions, OwnTabActions, TabRemoteActions
