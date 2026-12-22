package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Syncing playlists with a Tabs Lite Pro account, and sharing them with a link
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistSyncTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun aPlaylistCreatedHereReachesTheAccountsOtherDevices() = app.scenario {
        signInWithPro("pro-user")

        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(setOf("Road trip"), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun aPlaylistCreatedOnAnotherDeviceShowsUpHere() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signInWithPro("pro-user")

        remotePlaylists.createOnAnotherDevice("pro-user", "Campfire", listOf(tab.tabId))

        assertEquals(listOf("Campfire"), newHome().state.shown().playlists.map { it.title })
    }

    @Test
    fun syncResumesAfterTheFirestoreListenerFails() = app.scenario {
        remotePlaylists.failingListeners = 2

        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(setOf("Road trip"), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun playlistsMadeBeforeSigningInAreSyncedOnceProStarts() = app.scenario {
        newHome().createPlaylist("Practice")
        settle()

        signInWithPro("pro-user")

        assertEquals(setOf("Practice"), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun switchingToAnotherAccountAndBackDoesntDuplicatePlaylists() = app.scenario {
        signInWithPro("first")
        newHome().createPlaylist("Road trip")
        settle()

        signInWithPro("second")
        signInWithPro("first")
        settle()

        assertEquals(listOf("Road trip"), newHome().state.shown().playlists.map { it.title })
        assertEquals(listOf("Road trip"), remotePlaylists.playlistTitleList("first"))
        assertEquals(listOf("Road trip"), remotePlaylists.playlistTitleList("second"))
    }

    @Test
    fun aPlaylistDeletedOnAnotherDeviceIsDeletedHere() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        settle()
        remotePlaylists.reads.clear()

        remotePlaylists.deleteOnAnotherDevice("pro-user", "Road trip")

        assertEquals(emptyList<String>(), newHome().state.shown().playlists.map { it.title })
        // the listener only has live playlists: the deleted one is read by itself, and not uploaded again
        assertEquals(1, remotePlaylists.reads.size)
        assertEquals(emptySet<String>(), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun aPlaylistMissingFromTheAccountIsUploadedAgain() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        settle()

        // gone from the account without a tombstone: taken as not uploaded yet, rather than deleted
        remotePlaylists.loseDocument("pro-user", "Road trip")
        newHome().createPlaylist("Practice")  // a local change, so it syncs again
        settle()

        assertEquals(setOf("Road trip", "Practice"), newHome().state.shown().playlists.map { it.title }.toSet())
        assertEquals(setOf("Road trip", "Practice"), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun aPlaylistDeletedWhileTheAccountRefusesItIsntDownloadedAgain() = app.scenario {
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Road trip", emptyList())
        val roadTrip = newHome().state.shown().playlists.single()

        // Pro ended on the server, but the app doesn't know yet
        remotePlaylists.refuseWrites = true
        newPlaylistScreen(roadTrip.playlistId).apply {
            state.shown()
            delete()
        }
        settle()
        // and then something else syncs
        remotePlaylists.createOnAnotherDevice("pro-user", "Campfire", emptyList())
        settle()

        assertEquals(listOf("Campfire"), newHome().state.shown().playlists.map { it.title })
        // and the deletion isn't sent again until something changes
        assertEquals(1, remotePlaylists.refusedWrites)
    }

    @Test
    fun aSnapshotFromBeforeAnUploadDoesntUndoItHere() = app.scenario {
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        for (tab in listOf(creep, wonderwall)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId))
        val gig = newHome().state.shown().playlists.single()

        // the account accepts this device's writes, but the listener hasn't been sent them yet
        remotePlaylists.holdSnapshots()
        val screen = newPlaylistScreen(gig.playlistId)
        screen.state.shown()
        screen.remove(1)  // Wonderwall
        settle()
        assertEquals(listOf(creep.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
        // something else changes here, so the sync plans again from the listener's last snapshot
        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(listOf("Creep"), screen.state.shown().songs.map { it.tab.songName })
        remotePlaylists.releaseSnapshots()
        settle()
        assertEquals(listOf("Creep"), screen.state.shown().songs.map { it.tab.songName })
        assertEquals(listOf(creep.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
        assertEquals(setOf("Gig", "Road trip"), remotePlaylists.playlistTitles("pro-user"))
        assertEquals(0, remotePlaylists.conflicts)
    }

    @Test
    fun aSongRemovedWhileTheAccountRefusedItStaysRemovedWhenMerged() = app.scenario {
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val hallelujah = backend.addTab(songName = "Hallelujah", artistName = "Jeff Buckley")
        for (tab in listOf(creep, wonderwall, hallelujah)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId))
        val gig = newHome().state.shown().playlists.single()

        remotePlaylists.refuseWrites = true
        val screen = newPlaylistScreen(gig.playlistId)
        screen.state.shown()
        screen.remove(1)  // Wonderwall
        settle()
        remotePlaylists.refuseWrites = false
        remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId, hallelujah.tabId))
        settle()

        assertEquals(listOf("Creep", "Hallelujah"), screen.state.shown().songs.map { it.tab.songName })
        assertEquals(listOf(creep.tabId, hallelujah.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
    }

    @Test
    fun twoEditsTheAccountRefusedAreBothKeptWhenMerged() = app.scenario {
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val hallelujah = backend.addTab(songName = "Hallelujah", artistName = "Jeff Buckley")
        val yesterday = backend.addTab(songName = "Yesterday", artistName = "The Beatles")
        for (tab in listOf(creep, wonderwall, hallelujah, yesterday)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId, hallelujah.tabId))
        val gig = newHome().state.shown().playlists.single()

        // Pro ended on the server; two edits are refused
        remotePlaylists.refuseWrites = true
        val screen = newPlaylistScreen(gig.playlistId)
        screen.state.shown()
        screen.remove(2)  // Hallelujah
        settle()
        screen.remove(1)  // Wonderwall
        settle()
        remotePlaylists.refuseWrites = false
        remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId, hallelujah.tabId, yesterday.tabId))
        settle()

        assertEquals(listOf("Creep", "Yesterday"), screen.state.shown().songs.map { it.tab.songName })
        assertEquals(listOf(creep.tabId, yesterday.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
    }

    @Test
    fun anEditMadeOfflineIsMergedWithOneMadeElsewhereMeanwhile() = app.scenario {
        val (creep, wonderwall, hallelujah, yesterday) = listOf("Creep", "Wonderwall", "Hallelujah", "Yesterday").map { backend.addTab(songName = it, artistName = "Artist") }
        for (tab in listOf(creep, wonderwall, hallelujah, yesterday)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId))
        val gig = newHome().state.shown().playlists.single()

        // this phone loses signal and a song is added here, while another device changes the playlist
        remotePlaylists.online.value = false
        settle()
        newTabScreen(hallelujah.tabId).addToPlaylist(gig)
        settle()
        remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, yesterday.tabId))
        remotePlaylists.online.value = true
        settle()

        assertEquals(listOf("Creep", "Yesterday", "Hallelujah"), newPlaylistScreen(gig.playlistId).state.shown().songs.map { it.tab.songName })
        assertEquals(listOf(creep.tabId, yesterday.tabId, hallelujah.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
    }

    @Test
    fun anEditMadeOfflineIsSentOnceTheServerIsBack() = app.scenario {
        signInWithPro("pro-user")

        remotePlaylists.online.value = false
        settle()
        newHome().createPlaylist("Road trip")
        settle()
        assertEquals(emptySet<String>(), remotePlaylists.playlistTitles("pro-user"))
        remotePlaylists.online.value = true
        settle()

        assertEquals(setOf("Road trip"), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun aPlaylistMadeWhileTheConnectionDropsForAMomentIsStillSent() = app.scenario {
        signInWithPro("pro-user")

        remotePlaylists.unreachableReads = 1
        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(0, remotePlaylists.unreachableReads)
        assertEquals(setOf("Road trip"), remotePlaylists.playlistTitles("pro-user"))
    }

    @Test
    fun aPlaylistDeletedOfflineIsKeptIfEditedElsewhereMeanwhile() = app.scenario {
        val (creep, wonderwall) = listOf("Creep", "Wonderwall").map { backend.addTab(songName = it, artistName = "Artist") }
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId))
        val gig = newHome().state.shown().playlists.single()

        remotePlaylists.online.value = false
        settle()
        newPlaylistScreen(gig.playlistId).apply {
            state.shown()
            delete()
        }
        settle()
        remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId))
        remotePlaylists.online.value = true
        settle()

        // the other device's edit wins over the deletion, as when both are online
        assertEquals(setOf("Gig"), remotePlaylists.playlistTitles("pro-user"))
        assertEquals(listOf(creep.tabId, wonderwall.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
        assertEquals(listOf("Gig"), newHome().state.shown().playlists.map { it.title })
    }

    @Test
    fun aPlaylistChangedElsewhereWhileItsWrittenIsMerged() = app.scenario {
        val (creep, wonderwall, hallelujah) = listOf("Creep", "Wonderwall", "Hallelujah").map { backend.addTab(songName = it, artistName = "Artist") }
        for (tab in listOf(creep, wonderwall, hallelujah)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId))
        val gig = newHome().state.shown().playlists.single()

        // another device adds a song after this one planned its write, but before the server has it
        remotePlaylists.beforeNextWrite = { remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, hallelujah.tabId)) }
        newTabScreen(wonderwall.tabId).addToPlaylist(gig)
        settle()

        assertEquals(1, remotePlaylists.conflicts)
        assertEquals(listOf("Creep", "Hallelujah", "Wonderwall"), newPlaylistScreen(gig.playlistId).state.shown().songs.map { it.tab.songName })
        assertEquals(listOf(creep.tabId, hallelujah.tabId, wonderwall.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
    }

    @Test
    fun aWriteThatDidntReachTheServerIsTriedAgain() = app.scenario {
        signInWithPro("pro-user")

        // the connection drops for a moment, too briefly for the listener to notice
        remotePlaylists.unreachableWrites = 1
        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(setOf("Road trip"), remotePlaylists.playlistTitles("pro-user"))
        assertTrue(metrics.named("playlist.sync").none { it.attributes["outcome"] == "error" })
    }

    @Test
    fun aPlaylistEditedWhileItsMergeIsWrittenKeepsTheEdit() = app.scenario {
        val (creep, wonderwall, hallelujah, yesterday) = listOf("Creep", "Wonderwall", "Hallelujah", "Yesterday").map { backend.addTab(songName = it, artistName = "Artist") }
        for (tab in listOf(creep, wonderwall, hallelujah, yesterday)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId))
        val gig = newHome().state.shown().playlists.single()
        val screen = newPlaylistScreen(gig.playlistId)
        screen.state.shown()

        // both sides changed while offline, so reconnecting merges them
        remotePlaylists.online.value = false
        settle()
        newTabScreen(hallelujah.tabId).addToPlaylist(gig)
        settle()
        remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId, yesterday.tabId))
        remotePlaylists.holdWrites = true
        remotePlaylists.online.value = true
        settleFor(1_000)  // the merge is sent, and waits for the server
        screen.remove(0)  // Creep, meanwhile
        settleFor(2_000)
        remotePlaylists.holdWrites = false
        remotePlaylists.answerHeldWrites()
        settle()

        assertEquals(listOf("Wonderwall", "Yesterday", "Hallelujah"), screen.state.shown().songs.map { it.tab.songName })
        assertEquals(listOf(wonderwall.tabId, yesterday.tabId, hallelujah.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
    }

    @Test
    fun aFreeAccountDoesntSyncPlaylists() = app.scenario {
        signIn("free-user")

        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(emptySet<String>(), remotePlaylists.playlistTitles("free-user"))
    }

    @Test
    fun aSharedPlaylistOpensFromItsLink() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", mapOf(tab.tabId to ("Creep" to "Radiohead")))

        val status = newSharedPlaylist(shareId).state.shown().status

        val playlist = (status as SharedPlaylistUiState.Status.Loaded).playlist
        assertEquals("Gig set", playlist.title)
        assertEquals(listOf("Creep"), playlist.entries.map { it.songName })
    }

    @Test
    fun aPlaylistThatsNoLongerSharedIsNotFound() = app.scenario {
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", emptyMap())
        remotePlaylists.stopSharingFromAnotherAccount(shareId)

        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(shareId).state.shown().status)
    }

    @Test
    fun savingACopyOfASharedPlaylistAddsItToMyPlaylists() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", mapOf(tab.tabId to ("Creep" to "Radiohead")))

        val screen = newSharedPlaylist(shareId).apply {
            state.shown()
            saveCopy()
        }
        settle()

        val saved = newHome().state.shown().playlists.single()
        assertEquals("Gig set", saved.title)
        // the screen opens the copy once
        assertEquals(saved.playlistId, screen.state.shown().savedCopyPlaylistId)
        screen.openedSavedCopy()
        assertEquals(null, screen.state.shown().savedCopyPlaylistId)
    }

    @Test
    fun returningToASharedPlaylistDoesNotLoadItAgain() = app.scenario {
        val tab = backend.addTab(songName = "Creep", artistName = "Radiohead")
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", mapOf(tab.tabId to ("Creep" to "Radiohead")))
        val screen = newSharedPlaylist(shareId)
        assertTrue(screen.state.shown().status is SharedPlaylistUiState.Status.Loaded)

        // what the user opened stays, even if it changed meanwhile (or the phone went offline)
        remotePlaylists.stopSharingFromAnotherAccount(shareId)
        leaveAndReturn(screen)

        assertTrue(screen.state.shown().status is SharedPlaylistUiState.Status.Loaded)
    }

    @Test
    fun sharingAPlaylistGivesALinkOthersCanOpen() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }

        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.share()
        val link = screen.state.shown().shareLink
        assertEquals(SharedPlaylist.link(playlist.syncId), link)
        assertTrue(playlist.syncId in newHome().state.shown().sharedPlaylistSyncIds)

        signIn("someone-else")
        val opened = newSharedPlaylist(playlist.syncId).state.shown().status
        assertEquals("Road trip", (opened as SharedPlaylistUiState.Status.Loaded).playlist.title)
    }

    @Test
    fun aPlaylistStopsBeingSharedWhenAsked() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.share()
        settle()

        screen.stopSharing()

        assertNull(screen.state.shown().shareLink)
        signIn("someone-else")
        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(playlist.syncId).state.shown().status)
    }

    @Test
    fun unsharingOfflineSaysItFinishesOnceBackOnlineAndDoes() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.share()
        settle()

        // Firestore keeps the write until it's back online, and it can't be taken back
        remotePlaylists.online.value = false
        screen.stopSharing()
        val shown = screen.state.shown()
        assertNull(shown.shareError)
        assertEquals(Message.SharingQueued, shown.userMessage?.message)
        assertNull(shown.shareLink)

        remotePlaylists.online.value = true
        settle()

        assertNull(screen.state.shown().shareLink)
        signIn("someone-else")
        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(playlist.syncId).state.shown().status)
    }

    @Test
    fun sharingOfflineFailsBeforeAnythingIsSent() = app.scenario {
        signInWithPro("pro-user")
        newHome().createPlaylist("Road trip")
        val playlist = newHome().state.shown().playlists.single { it.title == "Road trip" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()

        remotePlaylists.online.value = false
        screen.share()

        assertEquals(Message.PlaylistShareFailed, screen.state.shown().shareError)
        assertNull(screen.state.shown().shareLink)
        remotePlaylists.online.value = true
        settle()
        assertNull(screen.state.shown().shareLink)
    }

    @Test
    fun anEditTheServerHadntAnsweredWhenTheAppClosedIsSentAgain() = app.scenario {
        val (creep, wonderwall, hallelujah) = listOf("Creep", "Wonderwall", "Hallelujah").map { backend.addTab(songName = it, artistName = "Artist") }
        for (tab in listOf(creep, wonderwall, hallelujah)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId))
        val gig = newHome().state.shown().playlists.single()

        remotePlaylists.holdWrites = true
        newPlaylistScreen(gig.playlistId).apply {
            state.shown()
            remove(1)  // Wonderwall
        }
        settleFor(3_000)  // sent, and waiting for the server
        restartPlaylistSync(whileClosed = {
            remotePlaylists.answerHeldWritesWhileClosed(accepted = false)
            remotePlaylists.holdWrites = false
            remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId, wonderwall.tabId, hallelujah.tabId))
        })

        assertEquals(listOf("Creep", "Hallelujah"), newPlaylistScreen(gig.playlistId).state.shown().songs.map { it.tab.songName })
        assertEquals(listOf(creep.tabId, hallelujah.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
    }

    @Test
    fun anEditAcceptedJustBeforeTheAppClosedIsntUndoneOrBroughtBack() = app.scenario {
        val (creep, wonderwall) = listOf("Creep", "Wonderwall").map { backend.addTab(songName = it, artistName = "Artist") }
        for (tab in listOf(creep, wonderwall)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId))
        val gig = newHome().state.shown().playlists.single()

        remotePlaylists.holdWrites = true
        newTabScreen(wonderwall.tabId).addToPlaylist(gig)
        settleFor(3_000)  // sent, and waiting for the server
        // the server saves it, but the app is closed before it hears so
        restartPlaylistSync(whileClosed = {
            remotePlaylists.answerHeldWritesWhileClosed(accepted = true)
            remotePlaylists.holdWrites = false
        })
        assertEquals(listOf("Creep", "Wonderwall"), newPlaylistScreen(gig.playlistId).state.shown().songs.map { it.tab.songName })

        // and when the other device takes the song out again, it stays out
        remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId))
        settle()

        assertEquals(listOf("Creep"), newPlaylistScreen(gig.playlistId).state.shown().songs.map { it.tab.songName })
        assertEquals(listOf(creep.tabId), remotePlaylists.tabIdsIn("pro-user", "Gig"))
    }

    @Test
    fun anEditTheAccountAcceptedStaysInSyncAfterARestart() = app.scenario {
        val (creep, wonderwall) = listOf("Creep", "Wonderwall").map { backend.addTab(songName = it, artistName = "Artist") }
        for (tab in listOf(creep, wonderwall)) newTabScreen(tab.tabId).state.shown()  // downloaded here
        signInWithPro("pro-user")
        remotePlaylists.createOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId))
        val gig = newHome().state.shown().playlists.single()
        newTabScreen(wonderwall.tabId).addToPlaylist(gig)
        settle()

        // the other device takes out the song added here, which isn't an edit to undo
        restartPlaylistSync(whileClosed = { remotePlaylists.editOnAnotherDevice("pro-user", "Gig", listOf(creep.tabId)) })

        assertEquals(listOf("Creep"), newPlaylistScreen(gig.playlistId).state.shown().songs.map { it.tab.songName })
    }

    @Test
    fun leavingWhileACopyIsSavedStillSavesAllOfIt() = app.scenario {
        val songs = (1..5).map { backend.addTab(songName = "Song $it", artistName = "Artist") }
        for (song in songs) newTabScreen(song.tabId).state.shown()  // downloaded here
        val shareId = remotePlaylists.shareFromAnotherAccount("friend", "Gig set", songs.associate { it.tabId to (it.songName to it.artistName) })
        val screen = newSharedPlaylist(shareId)
        screen.state.shown()

        screen.saveCopy()
        close(screen)
        settle()

        val saved = newHome().state.shown().playlists.single()
        assertEquals(songs.map { it.songName }, newPlaylistScreen(saved.playlistId).state.shown().songs.map { it.tab.songName })
    }
}
