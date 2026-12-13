package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.TABSLITE_ORIGIN

/**
 * Playlists that Tabs Lite Pro subscribers share with a link
 * (`https://tabslite.com/playlist/{id}`). A shared playlist is the owner's synced playlist
 * document with its visibility set to [RemotePlaylists.LINK], so the link always shows the
 * current playlist. [PlaylistSharing] reads and writes them.
 */
object SharedPlaylist {
    private const val LINK_PREFIX = "$TABSLITE_ORIGIN/playlist/"

    /**
     * The deep link pattern for a shared playlist, with `{shareId}` (the playlist's document ID) as
     * the placeholder
     */
    const val LINK_PATTERN = "$LINK_PREFIX{shareId}"

    /**
     * The deep link pattern for a shared playlist with an optional invite to a private playlist
     * ([SharingRules.inviteLink]), with `{shareId}` and `{invite}` as the placeholders
     */
    const val INVITE_LINK_PATTERN = "$LINK_PATTERN?invite={invite}"

    /**
     * One tab in a shared playlist. The song and artist names are copied in so the playlist can be
     * listed without downloading every tab first; they're blank if the owner's device didn't have
     * the tab downloaded yet.
     */
    data class Entry(val tabId: String, val transpose: Int, val songName: String, val artistName: String)

    /**
     * What someone opening a shared playlist sees
     *
     * @property isMember Whether it's shared with the viewer as one of the people it's shared with
     * (they joined with an invite), rather than with a link anyone can open. Its owner's private
     * tabs in it are shared with them too.
     */
    data class Snapshot(val title: String, val description: String, val entries: List<Entry>, val isMember: Boolean = false)

    /**
     * The link that opens a shared playlist
     */
    fun link(shareId: String): String = LINK_PREFIX + shareId
}
