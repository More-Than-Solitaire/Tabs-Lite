package com.gbros.tabslite.data.sync

import kotlinx.coroutines.flow.Flow

/**
 * The server side of synced and shared playlists: the `playlists/{id}` documents and the account's
 * `users/{uid}.favoritesPlaylistId` (see [RemotePlaylists] for their fields). [PlaylistSyncer] and
 * [PlaylistSharing] only reach the server through this, so each platform can supply its own; on
 * the full edition it's [com.gbros.tabslite.data.firebase.BridgedRemotePlaylistStore].
 *
 * Documents are plain values: strings, booleans, numbers, lists and maps, with server times as
 * epoch milliseconds. Every write merges its fields into the document (so fields it doesn't
 * mention, such as the visibility, are kept) and sets [RemotePlaylists.UPDATED_AT_FIELD] to the
 * server's time.
 */
interface RemotePlaylistStore {
    /**
     * One playlist document
     *
     * @property id The document ID
     */
    data class Document(val id: String, val fields: Map<String, Any?>)

    /**
     * The account's playlist documents at one moment
     *
     * @property isFromCache Whether these came from the device's cache rather than the server, so
     * they may be stale or incomplete
     */
    data class Snapshot(val documents: List<Document>, val isFromCache: Boolean)

    /**
     * The live playlists owned by [uid] (not deleted ones, the tombstones, which pile up and would
     * be billed as reads on every start), each time they change or switch between cached and server
     * data. Failures are logged and nothing more is sent. A playlist that isn't here may still be a
     * tombstone, which [read] finds.
     */
    fun observeOwned(uid: String): Flow<Snapshot>

    /**
     * The document ID of [uid]'s Favorites, saving [newId] as it if the account doesn't have one
     * yet, in one transaction so two devices agree on it. Needs the server.
     *
     * @throws Exception if the server couldn't be reached
     */
    suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String

    /**
     * Merge [fields] into the playlist [id] in a transaction, if [unchanged] accepts the document as
     * the server has it then. Waits for the server's answer; unlike other writes it isn't queued
     * while offline, but fails.
     *
     * @param unchanged Given the document's fields on the server (null if there's no such
     * document), whether to write. May be called more than once, on any thread.
     * @return Whether it was written: false if [unchanged] refused
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses the write
     * @throws com.gbros.tabslite.utilities.TabsBackend.NoInternetException if the server can't be reached
     */
    suspend fun mergeIfUnchanged(id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean

    /**
     * Merge [fields] into the playlist [id], waiting for the server to accept it
     */
    suspend fun mergeAndWait(id: String, fields: Map<String, Any>)

    /**
     * Set one field of the existing playlist [id], waiting for the server to accept it
     */
    suspend fun update(id: String, field: String, value: Any)

    /**
     * Whether the playlist [id] exists, asking the server
     */
    suspend fun existsOnServer(id: String): Boolean

    /**
     * Read the playlist [id] from the server
     *
     * @return Its fields, or null if there's no such document or this user may not read it (only
     * the owner can, unless it's shared)
     */
    suspend fun read(id: String): Map<String, Any?>?

    //#region sharing with people (see [SharingRules])

    /**
     * The invite [secret] to the playlist [id] (`invites/{secret}`), or null if there's no such
     * invite. Any signed-in user can read an invite whose secret they know.
     */
    suspend fun readInvite(id: String, secret: String): SharingRules.Invite?

    /**
     * Create the invite [secret] to the playlist [id], waiting for the server. Only its owner can,
     * with Pro, while it isn't shared with a link.
     *
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun createInvite(id: String, secret: String, invite: SharingRules.Invite)

    /**
     * Join the playlist [id] as [uid], in one batch: its `access/{uid}` document set to [access]
     * (see [SharingRules.accessDocument]) with `joinedAt` the server's time, and [uid] added to its
     * `members`. The server checks the invite [access] names.
     *
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun join(id: String, uid: String, access: Map<String, Any>)

    /**
     * Remove [uid] from the playlist [id], in one batch: off its `members`, and its `access/{uid}`
     * document deleted. Members can remove themselves, and the owner anyone.
     *
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun removeMember(id: String, uid: String)

    /**
     * Whether the playlist [id] has invites that haven't expired by [nowMs], whose links would let
     * someone join. Only its owner can list them.
     *
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun hasLiveInvites(id: String, nowMs: Long): Boolean

    /**
     * Delete the invites to the playlist [id] that haven't expired by [nowMs], so their links stop
     * working. People who joined with them stay. Only its owner can.
     *
     * @throws com.gbros.tabslite.utilities.AccessDeniedException if the server refuses
     */
    suspend fun cancelLiveInvites(id: String, nowMs: Long)

    /**
     * How each member joined the playlist [id] (its `access` documents). Only the owner can read them all.
     */
    suspend fun readAccess(id: String): List<SharingRules.Access>

    /**
     * How [uid] joined the playlist [id], or null if there's no record of it
     */
    suspend fun readAccess(id: String, uid: String): SharingRules.Access?

    //#endregion
}
