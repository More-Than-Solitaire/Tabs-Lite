package com.gbros.tabslite.scenarios

import com.gbros.tabslite.testing.join
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.JoinStatus
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Sharing private tabs and playlists with specific people through invite links: one device that
 * the tab's author and the people they share with take turns signing in to
 */
@RunWith(RobolectricTestRunner::class)
class SharingTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Alice (with Pro) opens a private tab of hers and makes an invite link to it; returns the tab and the link. */
    private fun TestApp.alicesInviteToAPrivateTab(): Pair<Tab, String> {
        signInWithPro("alice")
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        newTabScreen(tab.tabId).state.shown()
        val share = newTabShareDialog(tab.tabId)
        share.createInvite()
        val link = share.state.shown().inviteLink
        assertNotNull(link)
        return tab to link!!
    }

    /**
     * Alice (with Pro) makes a playlist holding her private tab [privateTab] and a public tab, and an
     * invite link to it; returns the playlist and the link.
     */
    private fun TestApp.alicesInviteToAPlaylist(privateTab: Tab): Pair<Playlist, String> {
        signInWithPro("alice")
        val public = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }
        newTabScreen(privateTab.tabId).addToPlaylist(playlist)
        newTabScreen(public.tabId).addToPlaylist(playlist)
        settle()

        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.invite()
        val link = screen.state.shown().inviteLink
        assertNotNull(link)
        return playlist to link!!
    }

    @Test
    fun aPrivateTabIsSharedWithAnInviteLink() = app.scenario {
        val (tab, link) = alicesInviteToAPrivateTab()
        assertEquals(SharingRules.InviteLink(SharingRules.Target.Tab, tab.tabId, SharingRules.parseInviteLink(link)!!.secret), SharingRules.parseInviteLink(link))

        signIn("bob")
        assertTrue(newTabScreen(tab.tabId).state.shown().content.isEmpty())  // not shared with Bob yet
        val sheet = newJoin(link)
        assertEquals("Bob", sheet.state.shown().name)  // the account's name, to start with
        sheet.typeName("Bobby")
        sheet.join()
        assertEquals(JoinStatus.Joined, sheet.state.shown().status)

        val opened = newTabScreen(tab.tabId).state.shown()
        assertEquals(LoadingState.Success, opened.loadingState)
        assertTrue(opened.content.isNotEmpty())

        signIn("alice")
        val share = newTabShareDialog(tab.tabId)
        share.loadPeople()
        assertEquals(listOf("Bobby"), share.state.shown().people?.map { it.name })
    }

    @Test
    fun openingAnInviteToATabTheUserCanAlreadyReadNeedsNoJoining() = app.scenario {
        val (_, link) = alicesInviteToAPrivateTab()

        // the author opens her own link
        assertEquals(JoinStatus.Joined, newJoin(link).state.shown().status)
    }

    @Test
    fun anExpiredInviteSaysSo() = app.scenario {
        val (tab, link) = alicesInviteToAPrivateTab()

        passHours(8 * 24)
        signIn("bob")

        assertEquals(JoinStatus.Failed(Message.InviteExpired), join(link))
        assertTrue(newTabScreen(tab.tabId).state.shown().content.isEmpty())
        assertFalse("bob" in backend.tab(tab.tabId)!!.readers)
    }

    @Test
    fun joiningNeedsAnAccount() = app.scenario {
        val (_, link) = alicesInviteToAPrivateTab()
        signIn(null)

        val sheet = newJoin(link)
        assertFalse(sheet.state.shown().isSignedIn)
        assertFalse(sheet.state.shown().canJoin)
    }

    @Test
    fun joiningNeedsAName() = app.scenario {
        val (_, link) = alicesInviteToAPrivateTab()
        signIn("bob")

        val sheet = newJoin(link)
        sheet.typeName("  ")
        assertFalse(sheet.state.shown().canJoin)
        sheet.typeName("Bobby")
        assertTrue(sheet.state.shown().canJoin)
    }

    @Test
    fun aMemberOfAPlaylistCanOpenItsPrivateTabs() = app.scenario {
        signInWithPro("alice")
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = alicesInviteToAPlaylist(privateTab)
        // the playlist's members can join the private tab through it
        assertEquals(listOf(playlist.syncId), backend.tab(privateTab.tabId)!!.sharedVia)

        signIn("bob")
        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(playlist.syncId).state.shown().status)
        assertEquals(JoinStatus.Joined, join(link, "Bobby"))

        val shared = newSharedPlaylist(playlist.syncId).state.shown().status as SharedPlaylistUiState.Status.Loaded
        assertTrue(shared.playlist.isMember)
        assertEquals(listOf("Secret Song", "Wonderwall"), shared.playlist.entries.map { it.songName })
        assertEquals(emptySet<String>(), shared.lockedTabIds)
        assertTrue(newTabScreen(privateTab.tabId).state.shown().content.isNotEmpty())

        signIn("alice")
        val screen = newPlaylistScreen(playlist.playlistId)
        assertEquals(1, screen.state.shown().memberCount)
        screen.loadPeople()
        assertEquals(listOf("Bobby"), screen.state.shown().people?.map { it.name })
        assertTrue(playlist.syncId in newHome().state.shown().playlistsSharedWithPeople)
    }

    @Test
    fun sharingStopsShowingWhenProEndsAndComesBackWithIt() = app.scenario {
        signInWithPro("alice")
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (withPeople, invite) = alicesInviteToAPlaylist(privateTab)
        signIn("bob")
        join(invite)
        signIn("alice")
        newHome().createPlaylist("Campfire")
        val withLink = newHome().state.shown().playlists.single { it.title == "Campfire" }
        settle()
        newPlaylistScreen(withLink.playlistId).apply { state.shown() }.share()
        settle()
        val link = newPlaylistScreen(withLink.playlistId).state.shown().shareLink
        assertNotNull(link)

        accountServer.endPro("alice")
        settle()
        assertNull(newPlaylistScreen(withLink.playlistId).state.shown().shareLink)
        assertEquals(0, newPlaylistScreen(withPeople.playlistId).state.shown().memberCount)
        assertEquals(emptySet<String>(), newHome().state.shown().sharedPlaylistSyncIds)
        assertEquals(emptySet<String>(), newHome().state.shown().playlistsSharedWithPeople)
        assertFalse(newTabShareDialog(privateTab.tabId).state.shown().showsPeople)

        accountServer.grantPro("alice")
        settle()
        assertEquals(link, newPlaylistScreen(withLink.playlistId).state.shown().shareLink)
        assertEquals(1, newPlaylistScreen(withPeople.playlistId).state.shown().memberCount)
        assertTrue(newTabShareDialog(privateTab.tabId).state.shown().showsPeople)
    }

    @Test
    fun aPrivateTabAddedToASharedPlaylistLaterBecomesReadable() = app.scenario {
        signInWithPro("alice")
        val first = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = alicesInviteToAPlaylist(first)
        signIn("bob")
        join(link)
        newSharedPlaylist(playlist.syncId).state.shown()

        signInWithPro("alice")
        val later = backend.addPrivateTab(songName = "Another Secret", author = "alice")
        newTabScreen(later.tabId).addToPlaylist(playlist)
        settle()
        assertTrue(playlist.syncId in backend.tab(later.tabId)!!.sharedVia)

        signIn("bob")
        val shared = newSharedPlaylist(playlist.syncId).state.shown().status as SharedPlaylistUiState.Status.Loaded
        assertTrue(later.tabId in shared.playlist.entries.map { it.tabId })
        assertEquals(emptySet<String>(), shared.lockedTabIds)
        assertTrue(newTabScreen(later.tabId).state.shown().content.isNotEmpty())
    }

    @Test
    fun aTabNotSharedThroughThePlaylistStaysLocked() = app.scenario {
        signInWithPro("alice")
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = alicesInviteToAPlaylist(privateTab)
        // someone else's private tab in Alice's playlist isn't hers to share
        val carols = backend.addPrivateTab(songName = "Carol's Song", author = "carol", readers = listOf("alice"))
        newTabScreen(carols.tabId).addToPlaylist(playlist)
        settle()

        signIn("bob")
        join(link)
        val shared = newSharedPlaylist(playlist.syncId).state.shown().status as SharedPlaylistUiState.Status.Loaded

        assertEquals(setOf(carols.tabId), shared.lockedTabIds)
    }

    @Test
    fun removingAMemberLocksThemOut() = app.scenario {
        signInWithPro("alice")
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = alicesInviteToAPlaylist(privateTab)
        signIn("bob")
        join(link, "Bobby")
        newSharedPlaylist(playlist.syncId).state.shown()
        assertTrue("bob" in backend.tab(privateTab.tabId)!!.readers)

        signInWithPro("alice")
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.loadPeople()
        screen.state.shown()
        screen.removeMember("Bobby")
        assertEquals(0, screen.state.shown().memberCount)
        assertEquals(emptyList<SharingRules.Access>(), screen.state.shown().people)
        // and off the private tab Bob joined through the playlist
        assertFalse("bob" in backend.tab(privateTab.tabId)!!.readers)

        signIn("bob")
        assertEquals(SharedPlaylistUiState.Status.NotFound, newSharedPlaylist(playlist.syncId).state.shown().status)
        val reopened = newTabScreen(privateTab.tabId).state.shown()
        assertEquals(LoadingState.Error(Message.TabAccessLost), reopened.loadingState)
    }

    @Test
    fun theAuthorRemovesSomeoneFromATab() = app.scenario {
        val (tab, link) = alicesInviteToAPrivateTab()
        signIn("bob")
        join(link, "Bobby")

        signIn("alice")
        val share = newTabShareDialog(tab.tabId)
        share.loadPeople()
        share.state.shown()
        share.remove("Bobby")
        assertEquals(emptyList<SharingRules.Access>(), share.state.shown().people)

        signIn("bob")
        assertEquals(LoadingState.Error(Message.TabAccessLost), newTabScreen(tab.tabId).state.shown().loadingState)
    }

    @Test
    fun someoneATabIsSharedWithCanLeaveIt() = app.scenario {
        val (tab, link) = alicesInviteToAPrivateTab()
        signIn("bob")
        join(link)
        newTabScreen(tab.tabId).state.shown()

        val share = newTabShareDialog(tab.tabId)
        assertTrue(share.state.shown().showsLeave)
        share.leave()

        assertTrue(share.state.shown().hasLeft)
        assertEquals(listOf("alice"), backend.tab(tab.tabId)!!.readers)
        assertEquals(LoadingState.Error(Message.TabAccessLost), newTabScreen(tab.tabId).state.shown().loadingState)
    }

    @Test
    fun reSharingATabNeedsPro() = app.scenario {
        val (tab, link) = alicesInviteToAPrivateTab()
        signIn("bob")
        join(link)
        newTabScreen(tab.tabId).state.shown()

        val share = newTabShareDialog(tab.tabId)
        assertFalse(share.state.shown().isPro)
        share.createInvite()
        assertEquals(Message.InviteProNeeded, share.state.shown().message?.message)
        assertNull(share.state.shown().inviteLink)

        // with Pro, Bob can pass it on
        signInWithPro("bob")
        share.createInvite()
        val bobsLink = share.state.shown().inviteLink
        assertNotNull(bobsLink)
        signIn("carol")
        assertEquals(JoinStatus.Joined, join(bobsLink!!))
        assertTrue(newTabScreen(tab.tabId).state.shown().content.isNotEmpty())
    }

    @Test
    fun aTakenDownTabIsntShared() = app.scenario {
        val (tab, link) = alicesInviteToAPrivateTab()
        backend.takeDownPrivateTab(tab.tabId)

        // no new invites
        val share = newTabShareDialog(tab.tabId)
        share.createInvite()
        assertEquals(Message.InviteNotShareable, share.state.shown().message?.message)

        // and the old ones don't work
        signIn("bob")
        assertEquals(JoinStatus.Failed(Message.InviteNotWorking), join(link))
        assertTrue(newTabScreen(tab.tabId).state.shown().content.isEmpty())
    }

    @Test
    fun aPlaylistSharedWithPeopleIsntAlsoSharedWithALink() = app.scenario {
        signInWithPro("alice")
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.invite()
        val link = screen.state.shown().inviteLink!!
        signIn("bob")
        join(link)

        signInWithPro("alice")
        val reopened = newPlaylistScreen(playlist.playlistId)
        reopened.state.shown()
        reopened.share()

        assertNull(reopened.state.shown().shareLink)
        assertEquals(Message.PlaylistSharedWithPeople, reopened.state.shown().userMessage?.message)
    }

    @Test
    fun aPlaylistSharedWithALinkIsntAlsoSharedWithPeople() = app.scenario {
        signInWithPro("alice")
        newHome().createPlaylist("Gig")
        val playlist = newHome().state.shown().playlists.single { it.title == "Gig" }
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.share()
        assertNotNull(screen.state.shown().shareLink)

        screen.invite()

        assertNull(screen.state.shown().inviteLink)
        assertEquals(Message.PlaylistSharedWithLink, screen.state.shown().userMessage?.message)
    }

    /** Asserts that the tab with [tabId] still shows its content, though the server's copy is blank */
    private fun TestApp.assertContentKept(tabId: String) {
        assertEquals("", backend.tab(tabId)!!.content)
        assertTrue(newTabScreen(tabId).state.shown().content.isNotEmpty())
    }

    @Test
    fun seeingWhoATabIsSharedWithKeepsTheLastCopyOfIt() = app.scenario {
        val (tab, _) = alicesInviteToAPrivateTab()
        backend.replaceContent(tab.tabId, "")

        val share = newTabShareDialog(tab.tabId)
        share.loadPeople()
        share.state.shown()

        assertContentKept(tab.tabId)
    }

    @Test
    fun joiningATabThroughAPlaylistKeepsTheLastCopyOfIt() = app.scenario {
        signInWithPro("alice")
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = alicesInviteToAPlaylist(privateTab)
        backend.replaceContent(privateTab.tabId, "")

        signIn("bob")
        join(link, "Bobby")
        newSharedPlaylist(playlist.syncId).state.shown()

        assertTrue("bob" in backend.tab(privateTab.tabId)!!.readers)
        assertContentKept(privateTab.tabId)
    }

    @Test
    fun openingASharedPlaylistKeepsTheLastCopyOfItsTabs() = app.scenario {
        signInWithPro("alice")
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = alicesInviteToAPlaylist(privateTab)
        // public now, though the copy here is from when Bob couldn't read it, so it's downloaded again
        backend.review(privateTab.tabId, Tab.STATUS_APPROVED)
        backend.replaceContent(privateTab.tabId, "")

        signIn("bob")
        join(link, "Bobby")
        newSharedPlaylist(playlist.syncId).state.shown()

        assertContentKept(privateTab.tabId)
    }

    @Test
    fun removingAMemberKeepsTheLastCopyOfTheTabsTheyJoined() = app.scenario {
        signInWithPro("alice")
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val (playlist, link) = alicesInviteToAPlaylist(privateTab)
        signIn("bob")
        join(link, "Bobby")
        newSharedPlaylist(playlist.syncId).state.shown()

        signInWithPro("alice")
        backend.replaceContent(privateTab.tabId, "")
        val screen = newPlaylistScreen(playlist.playlistId)
        screen.state.shown()
        screen.loadPeople()
        screen.state.shown()
        screen.removeMember("Bobby")
        screen.state.shown()

        assertFalse("bob" in backend.tab(privateTab.tabId)!!.readers)
        assertContentKept(privateTab.tabId)
    }
}
