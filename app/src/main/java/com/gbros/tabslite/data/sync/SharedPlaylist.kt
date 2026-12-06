package com.gbros.tabslite.data.sync

import java.security.MessageDigest

/**
 * Read-only playlist snapshots that Tabs Lite Plus subscribers publish with a link
 * (`sharedPlaylists/{shareId}` in Firestore, opened from `https://tabslite.com/playlist/{shareId}`).
 * Nothing here touches Android, Room or Firestore, so it's unit tested directly;
 * [com.gbros.tabslite.utilities.PlaylistShareManager] reads and writes the snapshots.
 */
object SharedPlaylist {
    /**
     * The Firestore collection holding published snapshots
     */
    const val COLLECTION = "sharedPlaylists"

    private const val LINK_PREFIX = "https://tabslite.com/playlist/"

    /**
     * The deep link pattern for a shared playlist, with `{shareId}` as the placeholder
     */
    const val LINK_PATTERN = "$LINK_PREFIX{shareId}"

    /**
     * One tab in a shared playlist. The song and artist names are copied in so the playlist can be
     * listed without downloading every tab first; they're blank if the owner's device didn't have
     * the tab downloaded yet.
     */
    data class Entry(val tabId: String, val transpose: Int, val songName: String, val artistName: String)

    /**
     * The published content of a shared playlist
     */
    data class Snapshot(val title: String, val description: String, val entries: List<Entry>) {
        /**
         * A hash of everything that's published, stored with the snapshot so devices can tell when
         * it's out of date without comparing every field
         */
        val hash: String by lazy {
            val canonical = buildString {
                append(title).append('\u0000').append(description)
                for (entry in entries) {
                    append('\u0000').append(entry.tabId).append('|').append(entry.transpose)
                        .append('|').append(entry.songName).append('|').append(entry.artistName)
                }
            }
            MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
        }
    }

    /**
     * A snapshot the signed-in account has published
     *
     * @property syncId The sync ID of the playlist it was published from
     * @property hash The [Snapshot.hash] of what's currently published
     */
    data class Published(val shareId: String, val syncId: String, val hash: String)

    /**
     * The link that opens a shared playlist
     */
    fun link(shareId: String): String = LINK_PREFIX + shareId

    /**
     * Which published snapshots are out of date and what to publish instead. Snapshots of playlists
     * that aren't on this device are left alone: the playlist may just not have synced here yet.
     *
     * @param published The account's published snapshots
     * @param local The current snapshot of each playlist on this device, by sync ID
     * @return The share ID and new content of each snapshot to update
     */
    fun planRepublish(published: List<Published>, local: Map<String, Snapshot>): List<Pair<String, Snapshot>> =
        published.mapNotNull { share ->
            val current = local[share.syncId] ?: return@mapNotNull null
            if (current.hash == share.hash) null else share.shareId to current
        }
}
