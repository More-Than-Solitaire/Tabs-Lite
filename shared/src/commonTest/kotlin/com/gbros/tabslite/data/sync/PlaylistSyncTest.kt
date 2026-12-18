package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.sync.PlaylistSync.Action
import com.gbros.tabslite.data.sync.PlaylistSync.Content
import com.gbros.tabslite.data.sync.PlaylistSync.Entry
import com.gbros.tabslite.data.sync.PlaylistSync.EntryChanges.Slot
import com.gbros.tabslite.data.sync.PlaylistSync.ExistingEntry
import com.gbros.tabslite.data.sync.PlaylistSync.LocalPlaylist
import com.gbros.tabslite.data.sync.PlaylistSync.RemotePlaylist
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class PlaylistSyncTest {
    private fun entry(tabId: String, transpose: Int = 0, dateAdded: Long = 1L) = Entry(tabId, transpose, dateAdded)

    private fun content(vararg tabIds: String, title: String = "Title", description: String = "") =
        Content(title, description, tabIds.map { entry(it) })

    private fun local(content: Content, syncId: String = "p1", dateCreated: Long = 100L) = LocalPlaylist(syncId, dateCreated, content)

    private fun remote(content: Content, syncId: String = "p1", deleted: Boolean = false, dateCreated: Long = 100L) =
        RemotePlaylist(syncId, dateCreated, deleted, content)

    /** How [decide] is told what this device last synced */
    private fun syncedAs(content: Content) = content.hash

    /** Whether editing a synced playlist from [before] to [edited] on this device uploads the edit */
    private fun editIsUploaded(before: Content, edited: Content) =
        PlaylistSync.decide("p1", local(edited), remote(before), syncedAs(before)) == Action.Upload("p1", local(edited))

    //#region what counts as an edit

    @Test
    fun everyEditISeeInAPlaylistIsUploaded() {
        val before = content("a", "b")
        assertTrue(editIsUploaded(before, content("b", "a")), "order")
        assertTrue(editIsUploaded(before, content("a", "b", "c")), "song added")
        assertTrue(editIsUploaded(before, content("a")), "song removed")
        assertTrue(editIsUploaded(before, Content("Title", "", listOf(entry("a", transpose = 2), entry("b")))), "transposition")
        assertTrue(editIsUploaded(before, content("a", "b", title = "Other")), "title")
        assertTrue(editIsUploaded(before, content("a", "b", description = "desc")), "description")
    }

    @Test
    fun editsThatLookAlikeWhenRunTogetherAreStillUploaded() {
        assertTrue(editIsUploaded(content(title = "ab", description = "c"), content(title = "a", description = "bc")))
        assertTrue(editIsUploaded(content("a|1"), Content("Title", "", listOf(entry("a", transpose = 1)))))
    }

    @Test
    fun playlistsThatOnlyDifferInWhenSongsWereAddedAreAlreadyInSync() {
        val here = Content("T", "", listOf(Entry("a", 0, 1L)))
        val there = Content("T", "", listOf(Entry("a", 0, 999L)))
        assertNull(PlaylistSync.decide("p1", local(here), remote(there), syncedAs(here)))
    }

    @Test
    fun favoritesWordingDiffersBetweenDevicesWithoutSyncing() {
        // e.g. a different app language names Favorites differently
        val entries = listOf(entry("a"))
        val here = PlaylistSync.contentOf(PlaylistSync.FAVORITES_SYNC_ID, "Favorites", "new text", entries)
        val there = PlaylistSync.contentOf(PlaylistSync.FAVORITES_SYNC_ID, "Favoris", "old text", entries)
        val favorites = PlaylistSync.FAVORITES_SYNC_ID
        assertNull(PlaylistSync.decide(favorites, local(here, syncId = favorites), remote(there, syncId = favorites), syncedAs(there)))
    }

    //#endregion

    //#region decide

    @Test
    fun newLocalPlaylistIsUploaded() {
        val playlist = local(content("a"))
        assertEquals(Action.Upload("p1", playlist), PlaylistSync.decide("p1", playlist, null, null))
    }

    @Test
    fun localPlaylistMissingFromAccountIsUploadedEvenIfSyncedBefore() {
        val playlist = local(content("a"))
        assertEquals(Action.Upload("p1", playlist), PlaylistSync.decide("p1", playlist, null, "old-hash"))
    }

    @Test
    fun playlistSyncedBeforeAndUnchangedThatsMissingFromTheAccountIsUploaded() {
        // tombstones are kept, so missing means not uploaded (or lost), never deleted
        val playlist = local(content("a"))
        assertEquals(Action.Upload("p1", playlist), PlaylistSync.decide("p1", playlist, null, playlist.content.hash))
    }

    @Test
    fun favoritesMissingFromTheAccountIsUploadedEvenIfUnchanged() {
        val favorites = local(content("a"), syncId = PlaylistSync.FAVORITES_SYNC_ID)
        assertEquals(
            Action.Upload(PlaylistSync.FAVORITES_SYNC_ID, favorites),
            PlaylistSync.decide(PlaylistSync.FAVORITES_SYNC_ID, favorites, null, favorites.content.hash),
        )
    }

    @Test
    fun newRemotePlaylistIsDownloaded() {
        val playlist = remote(content("a"))
        assertEquals(Action.ApplyRemote("p1", playlist), PlaylistSync.decide("p1", null, playlist, null))
    }

    @Test
    fun playlistDeletedHereIsDeletedInAccount() {
        val playlist = remote(content("a"))
        assertEquals(Action.UploadDeletion("p1"), PlaylistSync.decide("p1", null, playlist, playlist.content.hash))
    }

    @Test
    fun playlistDeletedHereButEditedElsewhereIsKept() {
        val playlist = remote(content("a", "b"))
        assertEquals(Action.ApplyRemote("p1", playlist), PlaylistSync.decide("p1", null, playlist, content("a").hash))
    }

    @Test
    fun playlistDeletedElsewhereIsDeletedHere() {
        val synced = content("a")
        assertEquals(
            Action.DeleteLocal("p1"),
            PlaylistSync.decide("p1", local(synced), remote(Content("", "", emptyList()), deleted = true), synced.hash),
        )
    }

    @Test
    fun playlistDeletedElsewhereButEditedHereIsUploadedAgain() {
        val edited = local(content("a", "b"))
        assertEquals(
            Action.Upload("p1", edited),
            PlaylistSync.decide("p1", edited, remote(Content("", "", emptyList()), deleted = true), content("a").hash),
        )
    }

    @Test
    fun favoritesIsNeverDeleted() {
        val favorites = local(content("a"), syncId = PlaylistSync.FAVORITES_SYNC_ID)
        val tombstone = remote(Content("", "", emptyList()), syncId = PlaylistSync.FAVORITES_SYNC_ID, deleted = true)
        assertEquals(
            Action.Upload(PlaylistSync.FAVORITES_SYNC_ID, favorites),
            PlaylistSync.decide(PlaylistSync.FAVORITES_SYNC_ID, favorites, tombstone, favorites.content.hash),
        )
    }

    @Test
    fun tombstoneForPlaylistNeverSeenHereIsIgnored() {
        assertNull(PlaylistSync.decide("p1", null, remote(Content("", "", emptyList()), deleted = true), null))
    }

    @Test
    fun deletedEverywhereIsForgotten() {
        val tombstone = remote(Content("", "", emptyList()), deleted = true)
        assertEquals(Action.Forget("p1"), PlaylistSync.decide("p1", null, tombstone, "old-hash"))
        assertEquals(Action.Forget("p1"), PlaylistSync.decide("p1", null, null, "old-hash"))
    }

    @Test
    fun matchingPlaylistsNeedNothing() {
        val synced = content("a")
        assertNull(PlaylistSync.decide("p1", local(synced), remote(synced), synced.hash))
    }

    @Test
    fun matchingPlaylistsWithoutSyncStateAreMarkedSynced() {
        val synced = content("a")
        assertEquals(Action.MarkSynced("p1", synced), PlaylistSync.decide("p1", local(synced), remote(synced), null))
    }

    @Test
    fun localEditIsUploaded() {
        val edited = local(content("a", "b"))
        assertEquals(Action.Upload("p1", edited), PlaylistSync.decide("p1", edited, remote(content("a")), content("a").hash))
    }

    @Test
    fun remoteEditIsDownloaded() {
        val edited = remote(content("a", "b"))
        assertEquals(Action.ApplyRemote("p1", edited), PlaylistSync.decide("p1", local(content("a")), edited, content("a").hash))
    }

    @Test
    fun editsOnBothSidesAreMerged() {
        val action = PlaylistSync.decide(
            "p1",
            local(content("a", "local"), dateCreated = 50L),
            remote(content("a", "remote"), dateCreated = 100L),
            content("a").hash,
        )
        assertEquals(Action.Merge("p1", 50L, content("a", "remote", "local")), action)
    }

    @Test
    fun firstSyncOfDifferingPlaylistsMerges() {
        val action = PlaylistSync.decide("p1", local(content("a", "b")), remote(content("b", "c")), null)
        assertEquals(Action.Merge("p1", 100L, content("b", "c", "a")), action)
    }

    @Test
    fun planCoversPlaylistsOnEitherSideAndInSyncState() {
        val actions = PlaylistSync.plan(
            local = listOf(local(content("a"), syncId = "local-only")),
            remote = listOf(remote(content("b"), syncId = "remote-only")),
            lastSyncedHashes = mapOf("gone" to "old-hash"),
        )
        assertEquals(listOf("gone", "local-only", "remote-only"), actions.map { it.syncId })
        assertEquals(listOf(Action.Forget::class, Action.Upload::class, Action.ApplyRemote::class), actions.map { it::class })
    }

    @Test
    fun refusedUploadIsNotRetriedWhenTheAccountsCopyIsRolledBack() {
        // the account refused to save "a"; rolling the write back left it without the playlist
        val refused = content("a")
        val actions = PlaylistSync.plan(
            local = listOf(local(refused)),
            remote = emptyList(),
            lastSyncedHashes = emptyMap(),
            rejectedHashes = mapOf("p1" to refused.hash),
        )
        assertEquals(emptyList<Action>(), actions)
    }

    @Test
    fun refusedPlaylistIsUploadedAgainOnceItChanges() {
        val actions = PlaylistSync.plan(
            local = listOf(local(content("a", "b"))),
            remote = emptyList(),
            lastSyncedHashes = emptyMap(),
            rejectedHashes = mapOf("p1" to content("a").hash),
        )
        assertEquals(listOf(Action.Upload("p1", local(content("a", "b")))), actions)
    }

    @Test
    fun refusedMergeIsNotRetried() {
        val merged = content("b", "a")
        val actions = PlaylistSync.plan(
            local = listOf(local(content("a"))),
            remote = listOf(remote(content("b"))),
            lastSyncedHashes = mapOf("p1" to syncedAs(content())),
            rejectedHashes = mapOf("p1" to merged.hash),
        )
        assertEquals(emptyList<Action>(), actions)
    }

    @Test
    fun refusalOfOnePlaylistDoesNotHoldBackOthers() {
        val refused = content("a")
        val actions = PlaylistSync.plan(
            local = listOf(local(refused, syncId = "p1"), local(refused, syncId = "p2")),
            remote = listOf(remote(content("b"), syncId = "p3")),
            lastSyncedHashes = emptyMap(),
            rejectedHashes = mapOf("p1" to refused.hash),
        )
        assertEquals(listOf("p2", "p3"), actions.map { it.syncId })
    }

    //#endregion

    //#region merge

    @Test
    fun mergeKeepsRemoteOrderThenLocalAdditionsAndLocalTitle() {
        val merged = PlaylistSync.merge(
            local = content("x", "a", "y", title = "Local", description = "local desc"),
            remote = content("b", "a", title = "Remote", description = "remote desc"),
        )
        assertEquals(content("b", "a", "x", "y", title = "Local", description = "local desc"), merged)
    }

    @Test
    fun mergeOfDisjointFavoritesIsTheUnion() {
        val merged = PlaylistSync.merge(content("a", "b"), content("c"))
        assertEquals(listOf("c", "a", "b"), merged.entries.map { it.tabId })
    }

    private fun tabIds(content: Content) = content.entries.map { it.tabId }

    @Test
    fun aSongRemovedHereStaysRemovedWhenMerged() {
        val merged = PlaylistSync.merge(local = content("a", "c"), remote = content("a", "b", "c", "d"), base = content("a", "b", "c"))
        assertEquals(listOf("a", "c", "d"), tabIds(merged))
    }

    @Test
    fun aSongRemovedElsewhereStaysRemovedWhenMerged() {
        val merged = PlaylistSync.merge(local = content("a", "b", "c", "d"), remote = content("a", "c"), base = content("a", "b", "c"))
        assertEquals(listOf("a", "c", "d"), tabIds(merged))
    }

    @Test
    fun aReorderHereIsKeptWhenMerged() {
        val merged = PlaylistSync.merge(local = content("c", "a", "b"), remote = content("a", "b", "c", "d"), base = content("a", "b", "c"))
        assertEquals(listOf("c", "a", "b", "d"), tabIds(merged))
    }

    @Test
    fun aReorderElsewhereIsKeptWhenMerged() {
        val merged = PlaylistSync.merge(local = content("a", "b", "c", "d"), remote = content("c", "b", "a"), base = content("a", "b", "c"))
        assertEquals(listOf("c", "b", "a", "d"), tabIds(merged))
    }

    @Test
    fun reordersOnBothSidesKeepTheAccountsOrder() {
        val merged = PlaylistSync.merge(local = content("b", "a", "c"), remote = content("c", "a", "b"), base = content("a", "b", "c"))
        assertEquals(listOf("c", "a", "b"), tabIds(merged))
    }

    @Test
    fun aTransposeHereIsKeptWhenMerged() {
        val merged = PlaylistSync.merge(
            local = Content("Title", "", listOf(entry("a", transpose = 2), entry("b"))),
            remote = content("a", "b", "c"),
            base = content("a", "b"),
        )
        assertEquals(Content("Title", "", listOf(entry("a", transpose = 2), entry("b"), entry("c"))), merged)
    }

    @Test
    fun aTransposeElsewhereIsKeptWhenMerged() {
        val merged = PlaylistSync.merge(
            local = content("a", "b", "c"),
            remote = Content("Title", "", listOf(entry("a", transpose = -3), entry("b"))),
            base = content("a", "b"),
        )
        assertEquals(Content("Title", "", listOf(entry("a", transpose = -3), entry("b"), entry("c"))), merged)
    }

    @Test
    fun aTitleChangedOnlyElsewhereIsKeptWhenMerged() {
        val merged = PlaylistSync.merge(local = content("a", "b"), remote = content("a", title = "Renamed", description = "new"), base = content("a"))
        assertEquals(content("a", "b", title = "Renamed", description = "new"), merged)
    }

    @Test
    fun aSongInAPlaylistTwiceCanBeRemovedOnce() {
        val merged = PlaylistSync.merge(local = content("a"), remote = content("a", "a", "b"), base = content("a", "a"))
        assertEquals(listOf("a", "b"), tabIds(merged))
    }

    @Test
    fun editsOnBothSidesMergeAgainstWhatWasLastSynced() {
        val synced = content("a", "b", "c")
        val action = PlaylistSync.decide("p1", local(content("a", "c")), remote(content("c", "b", "a", "d")), synced.hash, synced)
        assertEquals(Action.Merge("p1", 100L, content("c", "a", "d")), action)
    }

    @Test
    fun aLastSyncedCopyThatDoesntMatchTheHashIsntUsed() {
        val action = PlaylistSync.decide("p1", local(content("a", "c")), remote(content("a", "b", "c", "d")), content("x").hash, content("a", "b", "c"))
        assertEquals(Action.Merge("p1", 100L, content("a", "b", "c", "d")), action)
    }

    @Test
    fun planMergesAgainstTheLastSyncedContent() {
        val synced = content("a", "b")
        val actions = PlaylistSync.plan(
            local = listOf(local(content("a"))),
            remote = listOf(remote(content("a", "b", "c"))),
            lastSyncedHashes = mapOf("p1" to synced.hash),
            lastSyncedContents = mapOf("p1" to synced),
        )
        assertEquals(listOf(Action.Merge("p1", 100L, content("a", "c"))), actions)
    }

    @Test
    fun aRemovalTheAccountRefusedIsntUndoneByALaterMerge() {
        // "b" was removed here, but the account refused the upload and rolled back to the synced
        // copy, which is kept as the sync state rather than forgotten
        val synced = content("a", "b")
        val waiting = PlaylistSync.plan(
            local = listOf(local(content("a"))),
            remote = listOf(remote(synced)),
            lastSyncedHashes = mapOf("p1" to synced.hash),
            rejectedHashes = mapOf("p1" to content("a").hash),
            lastSyncedContents = mapOf("p1" to synced),
        )
        assertEquals(emptyList<Action>(), waiting)

        // then another device adds "c"
        val actions = PlaylistSync.plan(
            local = listOf(local(content("a"))),
            remote = listOf(remote(content("a", "b", "c"))),
            lastSyncedHashes = mapOf("p1" to synced.hash),
            rejectedHashes = mapOf("p1" to content("a").hash),
            lastSyncedContents = mapOf("p1" to synced),
        )
        assertEquals(listOf(Action.Merge("p1", 100L, content("a", "c"))), actions)
    }

    @Test
    fun storedContentReadsBackTheSame() {
        val stored = Content("Title \"quoted\"", "desc\nline", listOf(entry("a", transpose = -2, dateAdded = 5L), entry("b")))
        assertEquals(stored, PlaylistSync.decode(PlaylistSync.encode(stored)))
        assertNull(PlaylistSync.decode(null))
        assertNull(PlaylistSync.decode("not json"))
    }

    //#endregion

    //#region deletions the account refuses

    @Test
    fun aDeletionTheAccountRefusedDoesntBringThePlaylistBack() {
        // deleted here; the account refused the tombstone and rolled back, so it still has the playlist
        val synced = content("a")
        val actions = PlaylistSync.plan(
            local = emptyList(),
            remote = listOf(remote(synced)),
            lastSyncedHashes = mapOf("p1" to synced.hash),
            rejectedHashes = mapOf("p1" to PlaylistSync.DELETION),
        )
        assertEquals(emptyList<Action>(), actions)
    }

    @Test
    fun aRefusedDeletionIsSentAgainOnceItMayBeAccepted() {
        // the refusals are forgotten when the app restarts or another account signs in
        val synced = content("a")
        val actions = PlaylistSync.plan(local = emptyList(), remote = listOf(remote(synced)), lastSyncedHashes = mapOf("p1" to synced.hash))
        assertEquals(listOf(Action.UploadDeletion("p1")), actions)
    }

    @Test
    fun aDeletionIsForgottenOnceTheAccountHasIt() {
        val tombstone = remote(Content("", "", emptyList()), deleted = true)
        val actions = PlaylistSync.plan(local = emptyList(), remote = listOf(tombstone), lastSyncedHashes = mapOf("p1" to content("a").hash))
        assertEquals(listOf(Action.Forget("p1")), actions)
    }

    //#endregion

    //#region switching accounts

    private fun syncedState(syncId: String, content: Content) = PlaylistSync.SyncedState(syncId, content.hash, content)

    private fun ids(vararg ids: String): () -> String {
        val remaining = ArrayDeque(ids.toList())
        return { remaining.removeFirst() }
    }

    @Test
    fun switchingToAnotherAccountAndBackDoesntDuplicatePlaylists() {
        val roadTrip = content("a", "b", title = "Road trip")
        val favorites = content("f", title = "")
        val favoritesId = PlaylistSync.FAVORITES_SYNC_ID

        // synced with account A, where Road trip is a1; then account B signs in
        val toB = PlaylistSync.switchAccount(
            localSyncIds = listOf("a1"),
            current = listOf(syncedState("a1", roadTrip), syncedState(favoritesId, favorites)),
            returning = emptyList(),
            newId = ids("b1"),
        )
        assertEquals(mapOf("a1" to "b1"), toB.renames)
        assertEquals(emptyList(), toB.syncStates)
        // B gets Road trip as its own b1, and has a playlist of its own (b2) that's downloaded
        val withB = PlaylistSync.plan(local = listOf(local(roadTrip, syncId = "b1")), remote = listOf(remote(content("c", title = "Gig"), syncId = "b2")), lastSyncedHashes = emptyMap())
        assertEquals(listOf(Action.Upload("b1", local(roadTrip, syncId = "b1")), Action.ApplyRemote("b2", remote(content("c", title = "Gig"), syncId = "b2"))), withB)

        // account A signs in again
        val toA = PlaylistSync.switchAccount(
            localSyncIds = listOf("b1", "b2"),
            current = listOf(syncedState("b1", roadTrip), syncedState("b2", content("c", title = "Gig"))),
            returning = toB.saved,
            newId = ids("c2"),
        )
        // Road trip has its ID in A again, and the sync states it had with A
        assertEquals(mapOf("b1" to "a1", "b2" to "c2"), toA.renames)
        assertEquals(setOf(syncedState("a1", roadTrip), syncedState(favoritesId, favorites)), toA.syncStates.toSet())
        val withA = PlaylistSync.plan(
            local = listOf(local(roadTrip, syncId = "a1"), local(content("c", title = "Gig"), syncId = "c2"), local(favorites, syncId = favoritesId)),
            remote = listOf(remote(roadTrip, syncId = "a1"), remote(favorites, syncId = favoritesId)),
            lastSyncedHashes = toA.syncStates.associate { it.syncId to it.hash },
        )
        // only the playlist that arrived from B is uploaded; Road trip isn't downloaded again
        assertEquals(listOf(Action.Upload("c2", local(content("c", title = "Gig"), syncId = "c2"))), withA)

        // and switching to B again matches up both of B's playlists
        val backToB = PlaylistSync.switchAccount(listOf("a1", "c2"), toA.syncStates, toA.saved, newId = ids())
        assertEquals(mapOf("a1" to "b1", "c2" to "b2"), backToB.renames)
    }

    @Test
    fun anAccountsIdsAreFoundAfterSwitchingThroughSeveral() {
        val toB = PlaylistSync.switchAccount(listOf("a1"), emptyList(), emptyList(), newId = ids("b1"))
        val toC = PlaylistSync.switchAccount(listOf("b1"), emptyList(), emptyList(), newId = ids("c1"))
        // A's saved states follow the playlist as it's renamed
        val savedForA = toB.saved.map { state -> state.copy(localSyncId = state.localSyncId?.let { toC.renames[it] ?: it }) }
        val toA = PlaylistSync.switchAccount(listOf("c1"), emptyList(), savedForA, newId = ids())
        assertEquals(mapOf("c1" to "a1"), toA.renames)
    }

    @Test
    fun aFirstSignInGivesPlaylistsNewIdsAndNoSyncState() {
        val switch = PlaylistSync.switchAccount(listOf("old1", "old2"), emptyList(), emptyList(), newId = ids("new1", "new2"))
        assertEquals(mapOf("old1" to "new1", "old2" to "new2"), switch.renames)
        assertEquals(emptyList(), switch.syncStates)
    }

    @Test
    fun aPlaylistDeletedWhileAnotherAccountWasSignedInIsDownloadedAgain() {
        val roadTrip = content("a", title = "Road trip")
        val toB = PlaylistSync.switchAccount(listOf("a1"), listOf(syncedState("a1", roadTrip)), emptyList(), newId = ids("b1"))
        // deleted while B was signed in
        val toA = PlaylistSync.switchAccount(emptyList(), emptyList(), toB.saved, newId = ids())
        assertEquals(emptyList(), toA.syncStates)
        val actions = PlaylistSync.plan(emptyList(), listOf(remote(roadTrip, syncId = "a1")), lastSyncedHashes = emptyMap())
        assertEquals(listOf(Action.ApplyRemote("a1", remote(roadTrip, syncId = "a1"))), actions)
    }

    @Test
    fun aDeletionNotYetSentBeforeSwitchingIsSentOnReturning() {
        val roadTrip = content("a", title = "Road trip")
        // deleted here while A was signed in, but A hadn't got the tombstone yet
        val toB = PlaylistSync.switchAccount(emptyList(), listOf(syncedState("a1", roadTrip)), emptyList(), newId = ids())
        val toA = PlaylistSync.switchAccount(emptyList(), emptyList(), toB.saved, newId = ids())
        assertEquals(listOf(syncedState("a1", roadTrip)), toA.syncStates)
        val actions = PlaylistSync.plan(emptyList(), listOf(remote(roadTrip, syncId = "a1")), toA.syncStates.associate { it.syncId to it.hash })
        assertEquals(listOf(Action.UploadDeletion("a1")), actions)
    }

    //#endregion

    //#region planEntryChanges

    @Test
    fun entryChangesKeepIdsAndReorder() {
        val existing = listOf(ExistingEntry(1, "a", 0), ExistingEntry(2, "b", 0), ExistingEntry(3, "c", 0))
        val changes = PlaylistSync.planEntryChanges(existing, listOf(entry("c"), entry("a"), entry("b")))
        assertEquals(listOf(Slot.Keep(3), Slot.Keep(1), Slot.Keep(2)), changes.order)
        assertEquals(emptyMap<Int, Int>(), changes.transposeUpdates)
        assertEquals(emptyList<Int>(), changes.deleteEntryIds)
    }

    @Test
    fun entryChangesInsertDeleteAndTranspose() {
        val existing = listOf(ExistingEntry(1, "a", 0), ExistingEntry(2, "b", 0))
        val newEntry = entry("c", dateAdded = 42L)
        val changes = PlaylistSync.planEntryChanges(existing, listOf(entry("a", transpose = 3), newEntry))
        assertEquals(listOf(Slot.Keep(1), Slot.Insert(newEntry)), changes.order)
        assertEquals(mapOf(1 to 3), changes.transposeUpdates)
        assertEquals(listOf(2), changes.deleteEntryIds)
    }

    @Test
    fun entryChangesHandleDuplicateTabs() {
        val existing = listOf(ExistingEntry(1, "a", 0), ExistingEntry(2, "a", 5), ExistingEntry(3, "a", 0))
        val changes = PlaylistSync.planEntryChanges(existing, listOf(entry("a"), entry("a", transpose = 5)))
        assertEquals(listOf(Slot.Keep(1), Slot.Keep(2)), changes.order)
        assertEquals(emptyMap<Int, Int>(), changes.transposeUpdates)
        assertEquals(listOf(3), changes.deleteEntryIds)
    }

    @Test
    fun entryChangesToEmptyDeletesEverything() {
        val changes = PlaylistSync.planEntryChanges(listOf(ExistingEntry(1, "a", 0)), emptyList())
        assertEquals(emptyList<Slot>(), changes.order)
        assertEquals(listOf(1), changes.deleteEntryIds)
    }

    //#endregion
}
