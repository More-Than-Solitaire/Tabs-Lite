package com.gbros.tabslite.data.sync

import kotlinx.coroutines.flow.Flow

/**
 * [PlaylistSyncer] and [PlaylistSharing] only reach the server through this, so each platform can supply
 * its own. Server times are epoch milliseconds.
 */
interface RemotePlaylistStore {
    /** One playlist document, with its document [id] */
    data class Document(val id: String, val fields: Map<String, Any?>)

    /** From the device's cache ([isFromCache]), they may be stale or incomplete */
    data class Snapshot(val documents: List<Document>, val isFromCache: Boolean)

    /**
     * Not tombstones, which pile up and would be billed as reads on every start; a playlist that isn't
     * here may still be a tombstone, which [read] finds.
     */
    fun observeOwned(uid: String): Flow<Snapshot>

    /** In one transaction, so two devices agree on it. Needs the server. */
    suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String

    /**
     * Unlike other writes it isn't queued while offline, but fails. [unchanged] gets null for no document,
     * and may be called more than once, on any thread; false if it refused.
     */
    suspend fun mergeIfUnchanged(id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean

    /** Waits for the server to accept it */
    suspend fun mergeAndWait(id: String, fields: Map<String, Any>)

    /** Waits for the server to accept it */
    suspend fun update(id: String, field: String, value: Any)

    /** Whether the playlist [id] exists, asking the server */
    suspend fun existsOnServer(id: String): Boolean

    /** Null if there's no such document or this user may not read it (only the owner can, unless it's shared) */
    suspend fun read(id: String): Map<String, Any?>?

    /** Null if there's no such invite. Any signed-in user can read an invite whose secret they know. */
    suspend fun readInvite(id: String, secret: String): SharingRules.Invite?

    /**
     * Only its owner can, with Pro, while it isn't shared with a link.
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun createInvite(id: String, secret: String, invite: SharingRules.Invite)

    /**
     * One batch. The server checks the invite [access] names.
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun join(id: String, uid: String, access: Map<String, Any>)

    /**
     * Members can remove themselves, and the owner anyone.
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun removeMember(id: String, uid: String)

    /**
     * Only its owner can list them.
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun hasLiveInvites(id: String, nowMs: Long): Boolean

    /**
     * People who joined with them stay. Only its owner can.
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun cancelLiveInvites(id: String, nowMs: Long)

    /** Only the owner can read them all. */
    suspend fun readAccess(id: String): List<SharingRules.Access>

    /** Null if there's no record of it */
    suspend fun readAccess(id: String, uid: String): SharingRules.Access?
}
