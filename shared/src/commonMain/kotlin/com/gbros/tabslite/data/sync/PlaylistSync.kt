package com.gbros.tabslite.data.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.kotlincrypto.hash.sha2.SHA256

/**
 * If both sides changed since they were last in sync, they're merged against that last-synced copy ([merge]).
 * The web app has the same logic in `web/src/model/playlistSync.ts`, with the same tests, so keep them in step.
 */
object PlaylistSync {
    /** The same on every device */
    const val FAVORITES_SYNC_ID = "favorites"

    /** What [plan]'s `rejectedHashes` holds for a playlist whose deletion the account refused */
    const val DELETION = "deleted"

    /** Order is the list order. */
    data class Entry(val tabId: String, val transpose: Int, val dateAdded: Long)

    /** A playlist's synced content */
    data class Content(val title: String, val description: String, val entries: List<Entry>) {
        /**
         * Equal content gives an equal hash on every device. When entries were added isn't included,
         * since it isn't something users edit.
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
     * Favorites' title and description aren't synced (they're fixed text, and older installs have
     * different wording), so they're left blank for Favorites.
     */
    fun contentOf(syncId: String, title: String, description: String, entries: List<Entry>): Content =
        if (syncId == FAVORITES_SYNC_ID) Content("", "", entries) else Content(title, description, entries)

    /** A playlist on this device */
    data class LocalPlaylist(val syncId: String, val dateCreated: Long, val content: Content)

    /**
     * Tombstones ([deleted]) are kept for good, so a playlist missing from the account was never
     * uploaded (or the account lost it), and is uploaded.
     */
    data class RemotePlaylist(val syncId: String, val dateCreated: Long, val deleted: Boolean, val content: Content)

    /** What to do to bring one playlist in sync */
    sealed class Action {
        /** The sync ID of the playlist this is for */
        abstract val syncId: String

        /** Write the local playlist to the account */
        data class Upload(override val syncId: String, val playlist: LocalPlaylist) : Action()

        /** Creates the local playlist if needed */
        data class ApplyRemote(override val syncId: String, val playlist: RemotePlaylist) : Action()

        /** Save the merged content locally and to the account */
        data class Merge(override val syncId: String, val dateCreated: Long, val merged: Content) : Action()

        /** Delete the local playlist; it was deleted elsewhere */
        data class DeleteLocal(override val syncId: String) : Action()

        /**
         * The sync state is kept until the account has the tombstone ([Forget]), so if the account refuses
         * it, the next sync still knows the playlist was deleted here rather than never downloaded.
         */
        data class UploadDeletion(override val syncId: String) : Action()

        /** Both sides already match; only remember the content they match at */
        data class MarkSynced(override val syncId: String, val content: Content) : Action()

        /** For a playlist that's deleted everywhere */
        data class Forget(override val syncId: String) : Action()
    }

    /**
     * Content in [rejectedHashes] (the account last refused it) isn't written again, so a refused write
     * waits for the playlist to change, rather than being refused again by every sync.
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

    /** [DELETION] for a tombstone, or null if the action doesn't write to the account */
    fun writtenHash(action: Action): String? = when (action) {
        is Action.Upload -> action.playlist.content.hash
        is Action.Merge -> action.merged.hash
        is Action.UploadDeletion -> DELETION
        is Action.ApplyRemote, is Action.DeleteLocal, is Action.MarkSynced, is Action.Forget -> null
    }

    /** [lastSynced] is only used if its hash is [lastSyncedHash]. Null if nothing needs doing. */
    fun decide(syncId: String, local: LocalPlaylist?, remote: RemotePlaylist?, lastSyncedHash: String?, lastSynced: Content? = null): Action? {
        val liveRemote = remote?.takeUnless { it.deleted }

        // only here: not uploaded yet, or the account lost its copy. Uploading never loses anything.
        if (local != null && remote == null) {
            return Action.Upload(syncId, local)
        }

        if (local == null && liveRemote != null) {
            return when {
                lastSyncedHash == null -> Action.ApplyRemote(syncId, liveRemote) // new from another device
                liveRemote.content.hash == lastSyncedHash -> Action.UploadDeletion(syncId) // deleted here
                else -> Action.ApplyRemote(syncId, liveRemote) // deleted here but edited elsewhere since: keep the edits
            }
        }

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
     * A value changed on both sides takes this device's; if both reordered, the account's order wins. Without a
     * [base] (the first sync of a playlist, or a sync state from an older version) nothing counts as removed.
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

    /** A tab that's in the playlist twice is two entries */
    private data class EntryKey(val tabId: String, val occurrence: Int)

    /** Each entry of [content] by its [EntryKey] */
    private fun byKey(content: Content): Map<EntryKey, Entry> {
        val seen = mutableMapOf<String, Int>()
        return content.entries.associateBy { entry ->
            val occurrence = seen[entry.tabId] ?: 0
            seen[entry.tabId] = occurrence + 1
            EntryKey(entry.tabId, occurrence)
        }
    }

    /** Whether the entries [side] kept from [base] are in a different order than in [base] */
    private fun reordered(side: Set<EntryKey>, base: Set<EntryKey>): Boolean =
        side.filter { it in base } != base.filter { it in side }

    /** This device's value, unless only the account changed it since [base] */
    private fun <T> pick(base: T?, local: T, remote: T): T = if (base != null && local == base) remote else local

    /** A playlist's sync state with one account: the [hash] and, if known, a copy of the [content] when they last matched */
    data class SyncedState(val syncId: String, val hash: String, val content: Content?) {
        /** [content] as it's stored, or null if there's none */
        fun encodedContent(): String? = content?.let(::encode)
    }

    /**
     * [localSyncId] is null if the playlist had already been deleted here when this device left the account,
     * so its deletion may not have reached the account yet; [hash] is null if it hadn't been in sync yet.
     */
    data class SavedState(val syncId: String, val localSyncId: String?, val hash: String?, val content: Content?) {
        /** [content] as it's stored, or null if there's none */
        fun encodedContent(): String? = content?.let(::encode)
    }

    /** The [SavedState.localSyncId]s other accounts' saved states have must be renamed as in [renames]. */
    data class AccountSwitch(val renames: Map<String, String>, val syncStates: List<SyncedState>, val saved: List<SavedState>)

    /**
     * Each account has its own sync IDs for the same local playlists; restoring them when the device returns
     * matches the account's copies up again instead of downloading them as new ones (and uploading the local ones twice).
     */
    fun switchAccount(
        localSyncIds: List<String>,
        current: List<SyncedState>,
        returning: List<SavedState>,
        newId: () -> String,
    ): AccountSwitch {
        val here = localSyncIds.toSet() + FAVORITES_SYNC_ID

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

    /** An entry as [encode] stores it */
    @Serializable
    private class StoredEntry(val tabId: String, val transpose: Int = 0, val dateAdded: Long = 0L)

    /** Content as [encode] stores it */
    @Serializable
    private class StoredContent(val title: String, val description: String, val entries: List<StoredEntry>)

    /** Reads and writes stored content, ignoring fields it doesn't know */
    private val json = Json { ignoreUnknownKeys = true }

    /** [content] as text, to store with a sync state */
    fun encode(content: Content): String = json.encodeToString(
        StoredContent.serializer(),
        StoredContent(content.title, content.description, content.entries.map { StoredEntry(it.tabId, it.transpose, it.dateAdded) }),
    )

    /** Null if there's none or it can't be read */
    fun decode(text: String?): Content? {
        if (text == null) return null
        return try {
            val stored = json.decodeFromString(StoredContent.serializer(), text)
            Content(stored.title, stored.description, stored.entries.map { Entry(it.tabId, it.transpose, it.dateAdded) })
        } catch (_: IllegalArgumentException) {
            null // SerializationException is one
        }
    }

    /** An entry already in a local playlist */
    data class ExistingEntry(val entryId: Int, val tabId: String, val transpose: Int)

    /** Keeps the IDs of entries that are still there, so an open playlist screen doesn't lose its place */
    data class EntryChanges(
        /** The final order: an existing entry to keep, or a new entry to insert */
        val order: List<Slot>,
        /** New transposes of kept entries whose transpose changed, by entry ID */
        val transposeUpdates: Map<Int, Int>,
        /** Entries that are no longer in the playlist */
        val deleteEntryIds: List<Int>,
    ) {
        /** One place in the final order */
        sealed class Slot {
            /** Keep the existing entry [entryId] here */
            data class Keep(val entryId: Int) : Slot()
            /** Insert a new entry for [entry] here */
            data class Insert(val entry: Entry) : Slot()
        }
    }

    /** The changes that turn [existing] entries into [target], reusing an existing entry for each occurrence of the same tab */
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
