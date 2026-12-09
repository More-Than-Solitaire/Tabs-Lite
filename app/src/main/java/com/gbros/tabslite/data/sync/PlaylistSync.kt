package com.gbros.tabslite.data.sync

import java.security.MessageDigest

/**
 * The pure decision logic for syncing playlists with the account's Firestore copy
 * (`playlists/{syncId}`, see [RemotePlaylists]). Nothing here touches Android, Room or Firestore, so it's
 * unit tested directly; [PlaylistSyncer] carries out the actions.
 *
 * Each playlist is compared three ways: the local copy, the remote copy, and the content hash both
 * had the last time they were in sync (stored per playlist in [SyncState]). Whichever side differs
 * from that hash changed since; if both did, they're merged rather than one overwriting the other.
 */
object PlaylistSync {
    /**
     * The sync ID used for the Favorites playlist on every device
     */
    const val FAVORITES_SYNC_ID = "favorites"

    /**
     * One entry in a playlist, as synced. Order is the list order.
     */
    data class Entry(val tabId: String, val transpose: Int, val dateAdded: Long)

    /**
     * A playlist's synced content
     */
    data class Content(val title: String, val description: String, val entries: List<Entry>) {
        /**
         * A hash of everything that's synced. Equal content gives an equal hash on every device.
         * When entries were added isn't included, since it isn't something users edit.
         */
        val hash: String by lazy {
            val canonical = buildString {
                append(title).append('\u0000').append(description)
                for (entry in entries) append('\u0000').append(entry.tabId).append('|').append(entry.transpose)
            }
            MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
        }
    }

    /**
     * The synced content of a local playlist. Favorites' title and description aren't synced (they're
     * fixed text, and older installs have different wording), so they're left blank for Favorites.
     */
    fun contentOf(syncId: String, title: String, description: String, entries: List<Entry>): Content =
        if (syncId == FAVORITES_SYNC_ID) Content("", "", entries) else Content(title, description, entries)

    /**
     * A playlist on this device
     */
    data class LocalPlaylist(val syncId: String, val dateCreated: Long, val content: Content)

    /**
     * A playlist in the account's Firestore copy. [deleted] marks a playlist deleted on another
     * device (a tombstone), so this device deletes it too instead of uploading it again.
     */
    data class RemotePlaylist(val syncId: String, val dateCreated: Long, val deleted: Boolean, val content: Content)

    /**
     * What to do to bring one playlist in sync
     */
    sealed class Action {
        abstract val syncId: String

        /** Write the local playlist to the account */
        data class Upload(override val syncId: String, val playlist: LocalPlaylist) : Action()

        /** Replace the local playlist with the account's copy (creating it if needed) */
        data class ApplyRemote(override val syncId: String, val playlist: RemotePlaylist) : Action()

        /** Both changed: save the merged content locally and to the account */
        data class Merge(override val syncId: String, val dateCreated: Long, val merged: Content) : Action()

        /** Delete the local playlist; it was deleted on another device */
        data class DeleteLocal(override val syncId: String) : Action()

        /** Mark the playlist deleted in the account; it was deleted on this device */
        data class UploadDeletion(override val syncId: String) : Action()

        /** Both sides already match; just remember the hash they match at */
        data class MarkSynced(override val syncId: String, val hash: String) : Action()

        /** Stop tracking a playlist that's deleted everywhere */
        data class Forget(override val syncId: String) : Action()
    }

    /**
     * Work out what to do for every playlist on either side
     *
     * @param local Playlists on this device (never the Popular playlist)
     * @param remote Playlists in the account
     * @param lastSyncedHashes The content hash each playlist had when it was last in sync, by sync ID
     * @param rejectedHashes The content the account last refused to save, as its hash by sync ID.
     * That content isn't written again, so a refused write waits for the playlist to change. (A
     * refused write is rolled back, which changes the account's copy and starts the next sync; if
     * that wrote the same content again, it would be refused again, nonstop.)
     */
    fun plan(
        local: List<LocalPlaylist>,
        remote: List<RemotePlaylist>,
        lastSyncedHashes: Map<String, String>,
        rejectedHashes: Map<String, String> = emptyMap(),
    ): List<Action> {
        val localById = local.associateBy { it.syncId }
        val remoteById = remote.associateBy { it.syncId }
        val allIds = (localById.keys + remoteById.keys + lastSyncedHashes.keys).sorted()
        return allIds.mapNotNull { id -> decide(id, localById[id], remoteById[id], lastSyncedHashes[id]) }
            .filterNot { action -> action.writtenHash != null && action.writtenHash == rejectedHashes[action.syncId] }
    }

    /**
     * The content hash this action writes to the account, or null if it doesn't write a playlist
     */
    private val Action.writtenHash: String?
        get() = when (this) {
            is Action.Upload -> playlist.content.hash
            is Action.Merge -> merged.hash
            else -> null
        }

    /**
     * Decide what to do for one playlist
     *
     * @return The action, or null if nothing needs doing
     */
    fun decide(syncId: String, local: LocalPlaylist?, remote: RemotePlaylist?, lastSyncedHash: String?): Action? {
        val liveRemote = remote?.takeUnless { it.deleted }

        // only here: new, or the account lost its copy. Uploading never loses anything.
        if (local != null && remote == null) {
            return Action.Upload(syncId, local)
        }

        // only in the account
        if (local == null && liveRemote != null) {
            return when {
                lastSyncedHash == null -> Action.ApplyRemote(syncId, liveRemote) // new from another device
                liveRemote.content.hash == lastSyncedHash -> Action.UploadDeletion(syncId) // deleted here
                else -> Action.ApplyRemote(syncId, liveRemote) // deleted here but edited elsewhere since: keep the edits
            }
        }

        // deleted in the account
        if (remote != null && remote.deleted) {
            return when {
                local == null -> if (lastSyncedHash != null) Action.Forget(syncId) else null
                syncId == FAVORITES_SYNC_ID -> Action.Upload(syncId, local) // Favorites can't be deleted
                local.content.hash == lastSyncedHash -> Action.DeleteLocal(syncId)
                else -> Action.Upload(syncId, local) // edited here after the other device deleted it: keep it
            }
        }

        if (local == null || liveRemote == null) {
            return if (lastSyncedHash != null) Action.Forget(syncId) else null
        }

        // on both sides
        val localHash = local.content.hash
        val remoteHash = liveRemote.content.hash
        if (localHash == remoteHash) {
            return if (lastSyncedHash == localHash) null else Action.MarkSynced(syncId, localHash)
        }
        val localChanged = localHash != lastSyncedHash
        val remoteChanged = remoteHash != lastSyncedHash
        return when {
            localChanged && !remoteChanged -> Action.Upload(syncId, local)
            !localChanged && remoteChanged -> Action.ApplyRemote(syncId, liveRemote)
            else -> Action.Merge(syncId, minOf(local.dateCreated, liveRemote.dateCreated), merge(local.content, liveRemote.content))
        }
    }

    /**
     * Combine two edited copies of a playlist without losing additions from either: the account's
     * order, then entries only this device has, in this device's order. This device's title and
     * description win.
     */
    fun merge(local: Content, remote: Content): Content {
        val remoteTabIds = remote.entries.map { it.tabId }.toSet()
        val localOnly = local.entries.filter { it.tabId !in remoteTabIds }
        return Content(title = local.title, description = local.description, entries = remote.entries + localOnly)
    }

    /**
     * An entry already in a local playlist
     */
    data class ExistingEntry(val entryId: Int, val tabId: String, val transpose: Int)

    /**
     * How to change a local playlist's entries to match synced content while keeping the IDs of
     * entries that are still there (so an open playlist screen doesn't lose its place)
     *
     * @property order The final order: an existing entry ID to keep, or the index into the target
     * entries of a new entry to insert
     * @property transposeUpdates Kept entries whose transpose changed, by entry ID
     * @property deleteEntryIds Entries that are no longer in the playlist
     */
    data class EntryChanges(
        val order: List<Slot>,
        val transposeUpdates: Map<Int, Int>,
        val deleteEntryIds: List<Int>,
    ) {
        sealed class Slot {
            data class Keep(val entryId: Int) : Slot()
            data class Insert(val entry: Entry) : Slot()
        }
    }

    /**
     * Plan the changes that turn [existing] entries into [target], reusing an existing entry for
     * each occurrence of the same tab
     */
    fun planEntryChanges(existing: List<ExistingEntry>, target: List<Entry>): EntryChanges {
        val unused = existing.groupBy { it.tabId }.mapValues { (_, entries) -> ArrayDeque(entries) }
        val transposeUpdates = mutableMapOf<Int, Int>()
        val order = target.map { entry ->
            val reuse = unused[entry.tabId]?.removeFirstOrNull()
            if (reuse != null) {
                if (reuse.transpose != entry.transpose) transposeUpdates[reuse.entryId] = entry.transpose
                EntryChanges.Slot.Keep(reuse.entryId)
            } else {
                EntryChanges.Slot.Insert(entry)
            }
        }
        val deleteEntryIds = unused.values.flatten().map { it.entryId }
        return EntryChanges(order, transposeUpdates, deleteEntryIds)
    }
}
