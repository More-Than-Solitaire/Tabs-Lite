package com.gbros.tabslite.data.sync

/**
 * Playlists that Tabs Lite Pro subscribers share with a link
 * (`https://tabslite.com/playlist/{id}`). A shared playlist is the owner's synced playlist
 * document with its visibility set to [RemotePlaylists.LINK], so the link always shows the
 * current playlist. [PlaylistSharing] reads and writes them.
 */
object SharedPlaylist {
    private const val LINK_PREFIX = "https://tabslite.com/playlist/"

    /**
     * The deep link pattern for a shared playlist, with `{shareId}` (the playlist's document ID) as
     * the placeholder
     */
    const val LINK_PATTERN = "$LINK_PREFIX{shareId}"

    /**
     * One tab in a shared playlist. The song and artist names are copied in so the playlist can be
     * listed without downloading every tab first; they're blank if the owner's device didn't have
     * the tab downloaded yet.
     */
    data class Entry(val tabId: String, val transpose: Int, val songName: String, val artistName: String)

    /**
     * What someone opening a shared playlist sees
     */
    data class Snapshot(val title: String, val description: String, val entries: List<Entry>)

    /**
     * The link that opens a shared playlist
     */
    fun link(shareId: String): String = LINK_PREFIX + shareId
}
