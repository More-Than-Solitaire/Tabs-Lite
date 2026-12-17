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
     * The playlists owned by [uid], each time they change or switch between cached and server
     * data. Failures are logged and nothing more is sent.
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
     * Merge [fields] into the playlist [id] without waiting for the server: the write is applied
     * locally right away and sent when the device is online, which can be much later.
     *
     * Neither callback is called if the app is closed before the server answers.
     *
     * @param onAccepted Called once the server has saved the write
     * @param onRejected Called if the server refuses the write, which is then rolled back
     */
    fun merge(id: String, fields: Map<String, Any>, onAccepted: () -> Unit, onRejected: (Exception) -> Unit)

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
