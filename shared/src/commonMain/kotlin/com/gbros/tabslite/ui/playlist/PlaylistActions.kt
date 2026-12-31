package com.gbros.tabslite.ui.playlist

import com.gbros.tabslite.data.PlaylistExportFormat
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.ui.common.InviteLinksChoice
import com.gbros.tabslite.ui.common.SongFilterActions
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.utilities.Screenshot

/** What the user can do with a playlist and its songs, and how they are shown */
interface PlaylistActions : SongFilterActions {
    /** Saves the playlist's new title */
    fun titleChanged(newTitle: String) {}
    /** Saves the playlist's new description */
    fun descriptionChanged(newDescription: String) {}
    /** The user picked how to sort the songs on this screen */
    fun sort(sortBy: SortBy) {}
    /** Moves the song in an entry to just after (if [after]) or before the one in [targetEntryId] */
    fun moveEntry(entryId: Int, targetEntryId: Int, after: Boolean) {}
    /** Removes a song from the playlist */
    fun entryRemoved(entry: PlaylistEntry) {}
    /** Deletes the playlist and its entries */
    fun playlistDeleted() {}
    /** Exports the playlist's songs to the folder the user picked (a URI), or a song list to the file they picked */
    fun export(format: PlaylistExportFormat, destination: String) {}
    /** Ends the export after the song it's on */
    fun cancelExport() {}
    /** The user closed the export's result */
    fun onExportClosed() {}
    /** The snackbar finished showing [PlaylistUiState.userMessage] */
    fun onUserMessageShown() {}
    /** Sends feedback from the feedback form; the email is null if the user left it out */
    fun sendFeedback(message: String, email: String?, screenshot: Screenshot?) {}
}

/** What the user can do to share a playlist, with a link or with people */
interface PlaylistSharingActions {
    /** Shares the playlist with a link (or gets the link it already has), to send */
    fun share() {}
    /** Stops sharing the playlist, so its link stops working */
    fun stopSharing() {}
    /** Makes a new invite link to the playlist (Pro), to send */
    fun invite() {}
    /** The share dialog offers Pro, which inviting people needs */
    fun onProNeeded() {}
    /** Reads who the playlist is shared with, for the share dialog */
    fun loadPeople() {}
    /** Asks before removing someone ([PlaylistUiState.confirmingRemoval]) */
    fun askToRemoveMember(uid: String) {}
    /** Removes the person [askToRemoveMember] asked about, doing what the user chose with the invite links that still work */
    fun onRemoveMemberConfirmed(links: InviteLinksChoice) {}
    /** Doesn't remove the person [askToRemoveMember] asked about */
    fun onRemoveMemberDismissed() {}
    /** The user closed the sharing error */
    fun dismissShareError() {}
}

/** What the user can do to see a shared playlist's songs another way */
interface SharedPlaylistListActions : SongFilterActions {
    /** The user picked how to sort the songs */
    fun sort(sortBy: SortBy) {}
    /** Downloads the songs' tabs, for more filters or after it failed */
    fun downloadDetails() {}
}
