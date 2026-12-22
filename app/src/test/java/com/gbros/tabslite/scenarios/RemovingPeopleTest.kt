package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestPlaylistScreen
import com.gbros.tabslite.ui.common.InviteLinksChoice
import com.gbros.tabslite.ui.common.JoinStatus
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Removing someone from a playlist or private tab shared with them: they lose what they reached
 * through it, and invite links that still work can't bring them back unless the owner keeps them.
 */
@RunWith(RobolectricTestRunner::class)
class RemovingPeopleTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /**
     * Alice (with Pro) makes a playlist holding her private tab [privateTab] and invites Bob, who
     * joins and opens it; returns the playlist and its invite link.
     */
    private fun TestApp.bobJoinsAlicesPlaylist(privateTab: Tab): Pair<Playlist, String> {
        signInWithPro("alice")
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }
        newTabScreen(privateTab.tabId).addToPlaylist(playlist)
        settle()
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.invite()
        val link = screen.state.shown().inviteLink!!

        signIn("bob")
        assertEquals(JoinStatus.Joined, join(link, "Bobby"))
        newSharedPlaylist(playlist.syncId).state.shown()
        assertTrue("bob" in backend.tab(privateTab.tabId)!!.readers)
        return playlist to link
    }

    /** Joins through [link] as the signed-in account, typing [name] if given; returns the join status. */
    private fun TestApp.join(link: String, name: String? = null): JoinStatus {
        val sheet = newJoin(link)
        sheet.state.shown()
        if (name != null) sheet.typeName(name)
        sheet.join()
        return sheet.state.shown().status
    }

    /**
     * Alice opens the playlist's share dialog, with its people loaded
     */
    private fun TestApp.alicesShareDialog(playlist: Playlist): TestPlaylistScreen {
        signInWithPro("alice")
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.loadPeople()
        screen.state.shown()
        return screen
    }

    @Test
    fun removingSomeoneAsksAboutInviteLinksThatStillWork() = app.scenario {
        val (playlist, _) = bobJoinsAlicesPlaylist(backend.addPrivateTab(songName = "Secret Song", author = "alice"))
        val screen = alicesShareDialog(playlist)

        screen.tapRemoveMember("Bobby")

        val asking = screen.state.shown().confirmingRemoval
        assertNotNull(asking)
        assertEquals("Bobby", asking!!.person.name)
        assertEquals(true, asking.hasLiveInvites)
        assertTrue(asking.canMakeNewLink)
        // nothing changes until they pick
        assertEquals(listOf("bob"), remotePlaylists.membersOf(playlist.syncId))
    }

    @Test
    fun cancellingTheLinksKeepsSomeoneRemovedFromComingBack() = app.scenario {
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = bobJoinsAlicesPlaylist(privateTab)
        val screen = alicesShareDialog(playlist)

        screen.tapRemoveMember("Bobby")
        screen.state.shown()
        screen.confirmRemoval(InviteLinksChoice.Cancel)
        assertNull(screen.state.shown().confirmingRemoval)
        assertEquals(0, screen.state.shown().memberCount)

        signIn("bob")
        assertEquals(JoinStatus.Failed(Message.InviteNotWorking), join(link, "Bobby"))
        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(playlist.syncId).state.shown().status)
    }

    @Test
    fun keepingTheLinksLeavesThemWorking() = app.scenario {
        val (playlist, link) = bobJoinsAlicesPlaylist(backend.addPrivateTab(songName = "Secret Song", author = "alice"))
        val screen = alicesShareDialog(playlist)

        screen.tapRemoveMember("Bobby")
        screen.state.shown()
        screen.confirmRemoval(InviteLinksChoice.Keep)
        assertEquals(0, screen.state.shown().memberCount)

        signIn("carol")
        assertEquals(JoinStatus.Joined, join(link, "Carol"))
    }

    @Test
    fun replacingTheLinksMakesANewOneToSend() = app.scenario {
        val (playlist, oldLink) = bobJoinsAlicesPlaylist(backend.addPrivateTab(songName = "Secret Song", author = "alice"))
        val screen = alicesShareDialog(playlist)

        screen.tapRemoveMember("Bobby")
        screen.state.shown()
        screen.confirmRemoval(InviteLinksChoice.Replace)
        val newLink = screen.state.shown().inviteLink
        assertNotNull(newLink)
        assertNotEquals(oldLink, newLink)
        assertEquals(newLink, screen.state.shown().linkToSend)

        signIn("bob")
        assertEquals(JoinStatus.Failed(Message.InviteNotWorking), join(oldLink, "Bobby"))
        signIn("carol")
        assertEquals(JoinStatus.Joined, join(newLink!!, "Carol"))
    }

    @Test
    fun someoneRemovedOfflineIsShownRemovedAndIsOnceBackOnline() = app.scenario {
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = bobJoinsAlicesPlaylist(privateTab)
        val screen = alicesShareDialog(playlist)

        // Firestore keeps the writes until it's back online, and they can't be taken back
        remotePlaylists.online.value = false
        screen.tapRemoveMember("Bobby")
        screen.state.shown()
        screen.confirmRemoval(InviteLinksChoice.Cancel)
        val shown = screen.state.shown()
        assertEquals(Message.SharingQueued, shown.userMessage?.message)
        assertFalse(shown.userMessage!!.isError)
        assertEquals(emptyList<String>(), shown.people?.map { it.name })
        assertEquals(0, shown.memberCount)
        assertEquals(listOf("bob"), remotePlaylists.membersOf(playlist.syncId))

        remotePlaylists.online.value = true
        settle()

        assertEquals(emptyList<String>(), remotePlaylists.membersOf(playlist.syncId))
        assertEquals(0, screen.state.shown().memberCount)
        signIn("bob")
        assertEquals(JoinStatus.Failed(Message.InviteNotWorking), join(link, "Bobby"))
    }

    @Test
    fun someoneWhoseRemovalFailedIsStillListedToTryAgain() = app.scenario {
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, _) = bobJoinsAlicesPlaylist(privateTab)
        val screen = alicesShareDialog(playlist)

        // taking them off the private tab fails
        backend.failure = FakeTabsBackend.Failure.Offline
        screen.removeMember("Bobby")
        val failed = screen.state.shown()
        assertEquals(Message.SharingNoInternet, failed.userMessage?.message)
        // still on the playlist and listed, so removing them can be tried again
        assertEquals(listOf("Bobby"), failed.people?.map { it.name })
        assertEquals(1, failed.memberCount)

        backend.failure = null
        screen.removeMember("Bobby")
        assertEquals(0, screen.state.shown().memberCount)
        assertFalse("bob" in backend.tab(privateTab.tabId)!!.readers)
    }

    @Test
    fun aListOfPeopleThatDidntLoadCanBeTriedAgain() = app.scenario {
        signInWithPro("alice")
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice", readers = listOf("bob"))
        newTabScreen(tab.tabId).state.shown()
        val share = newTabShareDialog(tab.tabId)
        share.state.shown()

        backend.failure = FakeTabsBackend.Failure.Offline
        share.loadPeople()
        val failed = share.state.shown()
        assertEquals(Message.SharingNoInternet, failed.peopleError)
        assertFalse(failed.isLoadingPeople)
        assertNull(failed.people)

        backend.failure = null
        share.loadPeople()
        assertNull(share.state.shown().peopleError)
        assertEquals(1, share.state.shown().people?.size)
    }

    @Test
    fun removingSomeoneTakesThemOffATabWaitingForReview() = app.scenario {
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, _) = bobJoinsAlicesPlaylist(privateTab)
        // submitted for review, it keeps its readers for when the review is cancelled
        signInWithPro("alice")
        newTabScreen(privateTab.tabId).also { it.state.shown() }.submitForReview()
        settle()
        assertEquals(Tab.STATUS_PENDING, backend.tab(privateTab.tabId)!!.status)
        assertTrue("bob" in backend.tab(privateTab.tabId)!!.readers)

        alicesShareDialog(playlist).removeMember("Bobby")
        settle()

        assertFalse("bob" in backend.tab(privateTab.tabId)!!.readers)
    }

    @Test
    fun removingSomeoneTakesThemOffATabTakenOutOfThePlaylist() = app.scenario {
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, _) = bobJoinsAlicesPlaylist(privateTab)
        // out of the playlist, but still shared through it
        signInWithPro("alice")
        newPlaylistScreen(playlist.playlistId).also { it.state.shown() }.remove(0)
        settle()
        assertTrue(playlist.syncId in backend.tab(privateTab.tabId)!!.sharedVia)

        alicesShareDialog(playlist).removeMember("Bobby")
        settle()

        assertFalse("bob" in backend.tab(privateTab.tabId)!!.readers)
        signIn("bob")
        assertTrue(newTabScreen(privateTab.tabId).state.shown().content.isEmpty())
    }

    @Test
    fun removingSomeoneFromATabCanCancelItsLinks() = app.scenario {
        signInWithPro("alice")
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        newTabScreen(tab.tabId).state.shown()
        val share = newTabShareDialog(tab.tabId)
        share.createInvite()
        val link = share.state.shown().inviteLink!!
        signIn("bob")
        assertEquals(JoinStatus.Joined, join(link, "Bobby"))

        signInWithPro("alice")
        share.loadPeople()
        share.state.shown()
        share.tapRemove("Bobby")
        assertEquals(true, share.state.shown().confirmingRemoval?.hasLiveInvites)
        share.confirmRemoval(InviteLinksChoice.Cancel)
        assertEquals(emptyList<String>(), share.state.shown().people?.map { it.name })

        signIn("bob")
        assertEquals(JoinStatus.Failed(Message.InviteNotWorking), join(link, "Bobby"))
    }

    @Test
    fun removingSomeoneFromATabCancelsTheLinksTheyMade() = app.scenario {
        signInWithPro("alice")
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        newTabScreen(tab.tabId).state.shown()
        val aliceShare = newTabShareDialog(tab.tabId)
        aliceShare.createInvite()
        val link = aliceShare.state.shown().inviteLink!!
        // Bob joins, and with Pro makes a link of his own
        signInWithPro("bob")
        assertEquals(JoinStatus.Joined, join(link, "Bobby"))
        newTabScreen(tab.tabId).state.shown()
        val bobShare = newTabShareDialog(tab.tabId)
        bobShare.createInvite()
        val bobsLink = bobShare.state.shown().inviteLink!!

        signInWithPro("alice")
        aliceShare.loadPeople()
        aliceShare.state.shown()
        aliceShare.remove("Bobby")
        settle()

        signIn("bob")
        assertEquals(JoinStatus.Failed(Message.InviteNotWorking), join(bobsLink, "Bobby"))
    }
}
