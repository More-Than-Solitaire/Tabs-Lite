package com.gbros.tabslite.data.sync

import kotlinx.coroutines.flow.Flow

/**
 * The server side of synced and shared playlists: the `playlists/{id}` documents and the account's
 * `users/{uid}.favoritesPlaylistId` (see [RemotePlaylists] for their fields). [PlaylistSyncer] and
 * [PlaylistSharing] only reach the server through this, so each platform can supply its own; on
 * Android it's [com.gbros.tabslite.platform.FirestoreRemotePlaylistStore].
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
     * The IDs of the playlists [uid] shares with a link, as they change. Failures are logged and
     * nothing more is sent.
     */
    fun observeShared(uid: String): Flow<Set<String>>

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
     * @param onRejected Called if the server refuses the write, which is then rolled back
     */
    fun merge(id: String, fields: Map<String, Any>, onRejected: (Exception) -> Unit)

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
}
