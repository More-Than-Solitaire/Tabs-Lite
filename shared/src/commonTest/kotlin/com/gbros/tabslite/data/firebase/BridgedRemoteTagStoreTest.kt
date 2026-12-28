package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemoteTags
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The full edition's synced tags */
class BridgedRemoteTagStoreTest {
    /** The fake Firestore under [store] */
    private val firestore = FakeFirestoreBridge()
    /** The [BridgedRemoteTagStore] under test */
    private val store = BridgedRemoteTagStore(firestore)

    @Test
    fun theAccountsLiveTagsAreReadUpToTheLimit() = runTest {
        firestore.queryResult = { FirestoreQuerySnapshot(listOf(FirestoreDocument("t1", emptyMap())), isFromCache = false) }

        val snapshots = mutableListOf<RemotePlaylistStore.Snapshot>()
        val listening = launch { store.observe("u1").toList(snapshots) }
        runCurrent()

        assertEquals(
            FirestoreQuery("tags/u1/items", FirestoreFilter.EqualTo("deleted", false), limit = RemoteTags.MAX_SYNCED),
            firestore.queryListeners.single().first,
        )
        assertEquals(listOf("t1"), snapshots.single().documents.map { it.id })
        listening.cancel()
    }
}
