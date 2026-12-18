package com.gbros.tabslite.data.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.kotlincrypto.hash.sha2.SHA256

/**
 * The pure decision logic for syncing playlists with the account's Firestore copy
 * (`playlists/{syncId}`, see [RemotePlaylists]). Nothing here touches Android, Room or Firestore, so it's
 * unit tested directly; [PlaylistSyncer] carries out the actions.
 *
 * Each playlist is compared three ways: the local copy, the remote copy, and the content both had
 * the last time they were in sync (its hash and a copy, stored per playlist in [SyncState]).
 * Whichever side differs from that hash changed since; if both did, they're merged against that
 * last-synced copy ([merge]), so a removal or reorder on either side isn't undone.
 *
 * The web app has the same logic in `web/src/model/playlistSync.ts`, with the same tests, so keep
 * them in step.
 */
object PlaylistSync {
    /**
     * The sync ID used for the Favorites playlist on every device
     */
    const val FAVORITES_SYNC_ID = "favorites"

    /**
     * What [plan]'s `rejectedHashes` holds for a playlist whose deletion the account refused
     */
    const val DELETION = "deleted"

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
            SHA256().digest(canonical.encodeToByteArray())
                .toHexString()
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
     * device (a tombstone), so this device deletes it too instead of uploading it again. Tombstones
     * are kept for [RemotePlaylists.TOMBSTONE_LIFETIME]; after that, a playlist synced before that's
     * missing from the account counts as deleted too.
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

        /**
         * Mark the playlist deleted in the account; it was deleted on this device. Its sync state
         * is kept until the account has the tombstone ([Forget]), so if the account refuses it, the
         * next sync still knows the playlist was deleted here rather than never downloaded.
         */
        data class UploadDeletion(override val syncId: String) : Action()

        /** Both sides already match; just remember the content they match at */
        data class MarkSynced(override val syncId: String, val content: Content) : Action()

        /** Stop tracking a playlist that's deleted everywhere */
        data class Forget(override val syncId: String) : Action()
    }

    /**
     * Work out what to do for every playlist on either side
     *
     * @param local Playlists on this device (never the Popular playlist)
     * @param remote Playlists in the account
     * @param lastSyncedHashes The content hash each playlist had when it was last in sync, by sync ID
     * @param rejectedHashes The content the account last refused to save, as its hash by sync ID
     * ([DELETION] for a refused deletion). That content isn't written again, so a refused write
     * waits for the playlist to change, rather than being refused again by every sync.
     * @param lastSyncedContents The content each playlist had when it was last in sync, by sync ID,
     * where it's known: the base [merge] compares both sides with
     */
    fun plan(
        local: List<LocalPlaylist>,
        remote: List<RemotePlaylist>,
        lastSyncedHashes: Map<String, String>,
        rejectedHashes: Map<String, String> = emptyMap(),
        lastSyncedContents: Map<String, Content> = emptyMap(),
    ): List<Action> {
        val localById = local.associateBy { it.syncId }
        val remoteById = remote.associateBy { it.syncId }
        val allIds = (localById.keys + remoteById.keys + lastSyncedHashes.keys).sorted()
        return allIds.mapNotNull { id -> decide(id, localById[id], remoteById[id], lastSyncedHashes[id], lastSyncedContents[id]) }
            .filterNot { action -> writtenHash(action)?.let { it == rejectedHashes[action.syncId] } == true }
    }

    /**
     * The content hash this action writes to the account ([DELETION] for a tombstone), or null if
     * it doesn't write to the account
     */
    fun writtenHash(action: Action): String? = when (action) {
        is Action.Upload -> action.playlist.content.hash
        is Action.Merge -> action.merged.hash
        is Action.UploadDeletion -> DELETION
        is Action.ApplyRemote, is Action.DeleteLocal, is Action.MarkSynced, is Action.Forget -> null
    }

    /**
     * Decide what to do for one playlist
     *
     * @param lastSynced The content the playlist had when it was last in sync, if it's known. Only
     * used if its hash is [lastSyncedHash].
     * @return The action, or null if nothing needs doing
     */
    fun decide(syncId: String, local: LocalPlaylist?, remote: RemotePlaylist?, lastSyncedHash: String?, lastSynced: Content? = null): Action? {
        val liveRemote = remote?.takeUnless { it.deleted }

        // only here
        if (local != null && remote == null) {
            return when {
                // Synced before and unchanged since: deleted elsewhere, and its tombstone has since
                // been cleaned up (the backend deletes them after RemotePlaylists.TOMBSTONE_LIFETIME),
                // so it's deleted here too, as it would have been if this device had synced sooner.
                // (Writes this device made are planned from as written until the listener has them,
                // so a playlist just uploaded doesn't look missing.)
                lastSyncedHash != null && local.content.hash == lastSyncedHash && syncId != FAVORITES_SYNC_ID -> Action.DeleteLocal(syncId)
                // new, or edited here since it was deleted elsewhere: uploading never loses anything
                else -> Action.Upload(syncId, local)
            }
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
            return if (lastSyncedHash == localHash) null else Action.MarkSynced(syncId, local.content)
        }
        val localChanged = localHash != lastSyncedHash
        val remoteChanged = remoteHash != lastSyncedHash
        return when {
            localChanged && !remoteChanged -> Action.Upload(syncId, local)
            !localChanged && remoteChanged -> Action.ApplyRemote(syncId, liveRemote)
            else -> {
                val base = lastSynced?.takeIf { it.hash == lastSyncedHash }
                Action.Merge(syncId, minOf(local.dateCreated, liveRemote.dateCreated), merge(local.content, liveRemote.content, base))
            }
        }
    }

    /**
     * Combine two edited copies of a playlist, [base] being what both had when they were last in
     * sync. Each side's changes since [base] are kept:
     * - An entry either side added is kept, and one either side removed stays removed. An entry is
     *   a tab's first, second, ... occurrence, so a tab that's in the playlist twice is two entries.
     * - A transpose, title or description changed on one side takes that side's value; changed on
     *   both, this device's wins.
     * - If only this device reordered the entries, its order is kept; otherwise the account's is.
     *   Entries only the other side has go at the end, in that side's order.
     *
     * Without a [base] (the first sync of a playlist, or a sync state from an older version) nothing
     * counts as removed: it's the account's order, then entries only this device has, in this
     * device's order, with this device's title, description and transposes.
     */
    fun merge(local: Content, remote: Content, base: Content? = null): Content {
        val baseEntries = base?.let(::byKey).orEmpty()
        val localEntries = byKey(local)
        val remoteEntries = byKey(remote)
        fun kept(key: EntryKey) = (key in localEntries && key in remoteEntries) || key !in baseEntries

        val localReordered = base != null && reordered(localEntries.keys, baseEntries.keys)
        val remoteReordered = base != null && reordered(remoteEntries.keys, baseEntries.keys)
        val (first, second) = if (localReordered && !remoteReordered) localEntries to remoteEntries else remoteEntries to localEntries
        val order = first.keys.filter(::kept) + second.keys.filter { key -> key !in first && kept(key) }

        val entries = order.map { key ->
            val here = localEntries[key]
            val there = remoteEntries[key]
            when {
                here == null -> there!!
                there == null -> here
                else -> here.copy(transpose = pick(baseEntries[key]?.transpose, here.transpose, there.transpose))
            }
        }
        return Content(
            title = pick(base?.title, local.title, remote.title),
            description = pick(base?.description, local.description, remote.description),
            entries = entries,
        )
    }

    /**
     * An entry's identity when merging: its tab, and which occurrence of that tab it is
     */
    private data class EntryKey(val tabId: String, val occurrence: Int)

    private fun byKey(content: Content): Map<EntryKey, Entry> {
        val seen = mutableMapOf<String, Int>()
        return content.entries.associateBy { entry ->
            val occurrence = seen[entry.tabId] ?: 0
            seen[entry.tabId] = occurrence + 1
            EntryKey(entry.tabId, occurrence)
        }
    }

    /**
     * Whether the entries [side] kept from [base] are in a different order than in [base]
     */
    private fun reordered(side: Set<EntryKey>, base: Set<EntryKey>): Boolean =
        side.filter { it in base } != base.filter { it in side }

    /**
     * This device's value, unless only the account changed it since [base]
     */
    private fun <T> pick(base: T?, local: T, remote: T): T = if (base != null && local == base) remote else local

    //#region switching accounts

    /**
     * A playlist's sync state with one account: the [hash] and a copy of the [content] it had when
     * this device and the account last matched (see [plan])
     */
    data class SyncedState(val syncId: String, val hash: String, val content: Content?)

    /**
     * A playlist's sync state with an account this device has switched away from, kept so that
     * signing back in to it carries on where it left off
     *
     * @property syncId The playlist's ID in that account
     * @property localSyncId The sync ID the playlist has on this device now (kept up to date as it
     * changes), or null if it had already been deleted here when this device left the account, so
     * its deletion may not have reached the account yet
     * @property hash The [SyncedState.hash], or null if it hadn't been in sync yet
     */
    data class SavedState(val syncId: String, val localSyncId: String?, val hash: String?, val content: Content?)

    /**
     * What to change when a different account starts syncing
     *
     * @property renames The new sync ID of each local playlist, by its current one. The
     * [SavedState.localSyncId]s other accounts' saved states have must be renamed the same way.
     * @property syncStates The sync states to sync the new account from
     * @property saved The previous account's sync states, to keep until it's signed in again, with
     * the local playlists' new sync IDs
     */
    data class AccountSwitch(val renames: Map<String, String>, val syncStates: List<SyncedState>, val saved: List<SavedState>)

    /**
     * Switch syncing from one account to another.
     *
     * The playlists on a device are one library, which is merged into whichever account is signed
     * in: signing in to an account uploads the device's playlists to it, and downloads its own.
     * Document IDs belong to one account, so each account has its own sync IDs for the same local
     * playlists. When the device leaves an account, its sync states and the ID each playlist has
     * in it are kept ([AccountSwitch.saved]); when it returns, they're restored, so the account's
     * copies match up with the local playlists again instead of being downloaded as new ones (and
     * the local ones uploaded a second time). Playlists that arrived while another account was
     * signed in get new IDs and are uploaded, as on any sign-in.
     *
     * A playlist of the returning account that was deleted here while another account was signed
     * in loses its sync state, so it's downloaded again rather than deleted from this account: a
     * deletion only reaches the account that was signed in when it was made. One deleted here
     * before leaving the account keeps its sync state, so its deletion is still sent.
     *
     * @param localSyncIds The sync IDs of the user playlists here (not Favorites or Popular)
     * @param current The sync states with the account that synced last, if any
     * @param returning What [AccountSwitch.saved] held when this device last left the new account,
     * or nothing if it hasn't synced with it before
     * @param newId Makes a new sync ID
     */
    fun switchAccount(
        localSyncIds: List<String>,
        current: List<SyncedState>,
        returning: List<SavedState>,
        newId: () -> String,
    ): AccountSwitch {
        val here = localSyncIds.toSet() + FAVORITES_SYNC_ID

        // every new ID differs from every current one, so the playlists can be renamed one at a time
        val returningIds = returning.mapNotNull { state -> state.localSyncId?.let { it to state.syncId } }.toMap()
        val taken = here.toMutableSet()
        val renames = localSyncIds.associateWith { id ->
            val restored = returningIds[id]?.takeUnless { it in taken && it != id }
            val newSyncId = restored ?: generateSequence { newId() }.first { it !in taken }
            taken += newSyncId
            newSyncId
        }
        fun renamed(id: String) = renames[id] ?: id

        val synced = current.map { it.syncId }.toSet()
        val saved = current.map { state -> SavedState(state.syncId, state.syncId.takeIf { it in here }?.let(::renamed), state.hash, state.content) } +
            localSyncIds.filter { it !in synced }.map { id -> SavedState(id, renamed(id), null, null) }

        val syncStates = returning
            .filter { state -> state.hash != null && (state.localSyncId == null || state.localSyncId in here) }
            .map { state -> SyncedState(state.syncId, state.hash!!, state.content) }
        return AccountSwitch(renames, syncStates, saved)
    }

    //#endregion

    //#region storing content

    @Serializable
    private class StoredEntry(val tabId: String, val transpose: Int = 0, val dateAdded: Long = 0L)

    @Serializable
    private class StoredContent(val title: String, val description: String, val entries: List<StoredEntry>)

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * [content] as text, to store with a sync state
     */
    fun encode(content: Content): String = json.encodeToString(
        StoredContent.serializer(),
        StoredContent(content.title, content.description, content.entries.map { StoredEntry(it.tabId, it.transpose, it.dateAdded) }),
    )

    /**
     * Content stored with [encode], or null if there's none or it can't be read
     */
    fun decode(text: String?): Content? {
        if (text == null) return null
        return try {
            val stored = json.decodeFromString(StoredContent.serializer(), text)
            Content(stored.title, stored.description, stored.entries.map { Entry(it.tabId, it.transpose, it.dateAdded) })
        } catch (_: IllegalArgumentException) {
            null // SerializationException is one
        }
    }

    //#endregion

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
