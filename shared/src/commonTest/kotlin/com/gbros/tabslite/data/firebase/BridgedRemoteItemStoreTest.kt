package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemoteItems
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemoteSavedSearches
import com.gbros.tabslite.data.sync.RemoteTags
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The full edition's synced tags and saved searches */
class BridgedRemoteItemStoreTest {
    @Test
    fun theAccountsLiveTagsAreReadUpToTheLimit() = liveItemsAreReadUpToTheLimit(RemoteTags, "tags/u1/items")

    @Test
    fun theAccountsLiveSavedSearchesAreReadUpToTheLimit() = liveItemsAreReadUpToTheLimit(RemoteSavedSearches, "savedSearches/u1/items")

    /** Checks that u1's [items] are listened to in [collection], without tombstones */
    private fun liveItemsAreReadUpToTheLimit(items: RemoteItems, collection: String) = runTest {
        val firestore = FakeFirestoreBridge()
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("i1", emptyMap())), isFromCache = false) }

        val snapshots = mutableListOf<RemotePlaylistStore.Snapshot>()
        val listening = launch { BridgedRemoteItemStore(firestore, items).observe("u1").toList(snapshots) }
        runCurrent()

        assertEquals(
            FirestoreQuery(collection, FirestoreFilter.EqualTo("deleted", false), limit = 1000),
            firestore.queryListeners.single().first,
        )
        assertEquals(listOf("i1"), snapshots.single().documents.map { it.id })
        listening.cancel()
    }
}
