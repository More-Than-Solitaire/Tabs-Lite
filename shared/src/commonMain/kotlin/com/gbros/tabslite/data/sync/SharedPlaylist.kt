package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.TABSLITE_ORIGIN

/**
 * A shared playlist is the owner's synced playlist document with its visibility set to
 * [RemotePlaylists.LINK], so the link always shows the current playlist.
 */
object SharedPlaylist {
    /** The start of every shared playlist link, before the playlist's document ID */
    private const val LINK_PREFIX = "$TABSLITE_ORIGIN/playlist/"

    /** `{shareId}` is the playlist's document ID */
    const val LINK_PATTERN = "$LINK_PREFIX{shareId}"

    /** The invite ([SharingRules.inviteLink]) is optional */
    const val INVITE_LINK_PATTERN = "$LINK_PATTERN?invite={invite}"

    /**
     * The names are copied in so the playlist can be listed without downloading every tab first; they're
     * blank if the owner's device didn't have the tab downloaded yet. [dateAdded] is in ms since the epoch, 0 if it isn't known.
     */
    data class Entry(val tabId: String, val transpose: Int, val songName: String, val artistName: String, val dateAdded: Long = 0)

    /**
     * [isMember]: the viewer joined with an invite, rather than opening a link anyone can open; the
     * owner's private tabs in it are shared with them too.
     */
    data class Snapshot(val title: String, val description: String, val entries: List<Entry>, val isMember: Boolean = false)

    /** The link that opens the shared playlist [shareId] */
    fun link(shareId: String): String = LINK_PREFIX + shareId
}
