package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The full edition's synced playlists read at most as many documents as the website does */
class BridgedRemotePlaylistStoreTest {
    /** The fake Firestore under [store] */
    private val firestore = FakeFirestoreBridge()
    /** The [BridgedRemotePlaylistStore] under test */
    private val store = BridgedRemotePlaylistStore(firestore)

    /** Sets [ErrorReports.reporter] back to [ErrorReporter.None] after each test */
    @AfterTest
    fun stopReporting() {
        ErrorReports.reporter = ErrorReporter.None
    }

    /** A query snapshot of [count] playlists, `p1` up to `p<count>`, owned by `u1` */
    private fun playlists(count: Int, isFromCache: Boolean = false) =
        FirestoreQuerySnapshot((1..count).map { FirestoreDocument("p$it", mapOf("ownerUid" to "u1")) }, isFromCache)

    @Test
    fun theAccountsPlaylistsAreReadUpToTheLimit() = runTest {
        firestore.queryResult = { playlists(2) }

        val snapshots = mutableListOf<RemotePlaylistStore.Snapshot>()
        val listening = launch { store.observeOwned("u1").toList(snapshots) }
        runCurrent()

        assertEquals(
            FirestoreQuery(RemotePlaylists.COLLECTION, FirestoreFilter.And(listOf(FirestoreFilter.EqualTo("ownerUid", "u1"), FirestoreFilter.EqualTo("deleted", false))), limit = RemotePlaylists.MAX_PLAYLISTS),
            firestore.queryListeners.single().first,
        )
        assertEquals(2, snapshots.single().documents.size)
        listening.cancel()
    }

    @Test
    fun anAccountWithTooManyPlaylistsStopsSyncingRatherThanMissSome() = runTest {
        firestore.queryResult = { playlists(RemotePlaylists.MAX_PLAYLISTS) }

        val snapshots = mutableListOf<RemotePlaylistStore.Snapshot>()
        val listening = launch { store.observeOwned("u1").toList(snapshots) }
        runCurrent()

        // nothing is sent, so sync doesn't take the playlists past the limit as missing, and the
        // listener is removed so it reads no more
        assertEquals(emptyList(), snapshots)
        assertEquals(1, firestore.removedListeners)
        listening.cancel()
        runCurrent()
        assertEquals(1, firestore.removedListeners)
    }

    @Test
    fun peopleAPlaylistIsSharedWithAreReadUpToTheMostItCanHave() = runTest {
        store.readAccess("p1")

        assertEquals(FirestoreQuery("playlists/p1/access", FirestoreFilter.GreaterThan("joinedAt", FirestoreFieldValue.Timestamp(0)), limit = 50) to true, firestore.queries.single())
    }
}
