package com.gbros.tabslite.data.sync

import kotlinx.coroutines.flow.Flow

/** One kind of thing an account syncs in a collection of its own ([RemoteTags], [RemoteSavedSearches]) */
interface RemoteItems {
    /** What one is called in logs and reports */
    val label: String

    /** Most live ones read from an account; one with this many stops syncing, as with [RemotePlaylists.MAX_PLAYLISTS] */
    val maxSynced: Int

    /** The path of the collection holding [uid]'s */
    fun collection(uid: String): String
}

/** An account's [RemoteItems] of one kind on the server. Only their syncer reaches them, so each platform can supply its own. */
interface RemoteItemStore {
    /** The live items of [uid], not tombstones, as [RemotePlaylistStore.observeOwned] does for playlists */
    fun observe(uid: String): Flow<RemotePlaylistStore.Snapshot>

    /** The fields of [uid]'s item [id], which may be a tombstone, asking the server; null if there's no such document */
    suspend fun read(uid: String, id: String): Map<String, Any?>?

    /** As [RemotePlaylistStore.mergeIfUnchanged], for [uid]'s item [id] */
    suspend fun mergeIfUnchanged(uid: String, id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean
}
