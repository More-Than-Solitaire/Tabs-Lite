package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.testing.listedVersions
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import com.gbros.tabslite.ui.common.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Admins, whose tabs and fixes are published without review, and who can open everyone's private and taken-down tabs */
@RunWith(RobolectricTestRunner::class)
class AdminTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Write a tab of [songId] for everyone, ready to be submitted */
    private fun TestApp.writePublicTab(songId: String): TestCreateTabScreen {
        val screen = newCreateTab(songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.keepPrivateUpdated(false)
        return screen
    }

    @Test
    fun anAdminsTabIsPublishedAtOnce() = app.scenario {
        signInAsAdmin("mod")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = writePublicTab(wonderwall.songId)
        assertTrue(screen.state.shown().publishes)

        screen.submitTab()
        val submitted = screen.state.shown()
        assertEquals(LoadingState.Success, submitted.submissionStatus)
        assertTrue(submitted.wasPublished)
        assertEquals(Tab.STATUS_APPROVED, backend.tab(submitted.createdTabId!!)?.status)
        // search has it, so it needn't be kept in Favorites
        assertTrue(newHome().state.shown().favorites.songs.isEmpty())
        assertFalse(newTabScreen(submitted.createdTabId!!).state.shown().canEditOwn)
    }

    @Test
    fun anAdminsFixIsInTheTabAtOnce() = app.scenario {
        signInAsAdmin("mod")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today is gona be the day", difficulty = "novice", author = "alice")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("{ch:Em7}Today is gonna be the day")
        assertTrue(screen.state.shown().publishes)
        screen.submitTab()

        assertTrue(screen.state.shown().wasPublished)
        assertEquals("{ch:Em7}Today is gonna be the day", backend.tab(wonderwall.tabId)?.content)
        val tab = newTabScreen(wonderwall.tabId).state.shown()
        assertEquals("{ch:Em7}Today is gonna be the day", tab.tab?.content)
        assertNull("it isn't shown as waiting for review", tab.ownFix)
    }

    @Test
    fun aFixToATabThatWaitsForReviewWaitsWithIt() = app.scenario {
        signInAsAdmin("mod")
        val pending = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today is gona be the day", difficulty = "novice", status = "pending", author = "alice")
        val screen = newSuggestFix(pending.songId, pending.tabId)
        screen.typeContent("{ch:Em7}Today is gonna be the day")
        screen.submitTab()

        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertFalse(screen.state.shown().wasPublished)
        assertTrue("mod" in backend.editsOf(pending.tabId))
    }

    @Test
    fun aPrivateTabStaysPrivateUntilItsPublished() = app.scenario {
        signInAsAdmin("mod")
        val mine = backend.addPrivateTab(songName = "Wonderwall", author = "mod")
        val editor = newEditOwnTab(mine.songId, mine.tabId)
        editor.typeContent("{ch:Em7}Today is gonna be the day")
        assertFalse(editor.state.shown().publishes)
        editor.submitTab()
        assertEquals(Tab.STATUS_PRIVATE, backend.tab(mine.tabId)?.status)

        val screen = newTabScreen(mine.tabId)
        assertTrue(screen.state.shown().isAdmin)
        screen.onPublish()
        assertEquals(Tab.STATUS_APPROVED, screen.state.shown().tab?.status)
        assertEquals(Tab.STATUS_APPROVED, backend.tab(mine.tabId)?.status)
    }

    @Test
    fun changingADeclinedTabPublishesIt() = app.scenario {
        signInAsAdmin("mod")
        val mine = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "{ch:Em7}Today", difficulty = "novice", status = "rejected", author = "mod")
        val editor = newEditOwnTab(mine.songId, mine.tabId)
        editor.typeContent("{ch:Em7}Today is gonna be the day")
        assertTrue(editor.state.shown().publishes)
        editor.submitTab()
        assertEquals(LoadingState.Success, editor.state.shown().submissionStatus)
        assertEquals(Tab.STATUS_APPROVED, backend.tab(mine.tabId)?.status)
    }

    @Test
    fun whatCantBePublishedWaitsForReview() = app.scenario {
        signInAsAdmin("mod")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.admins.clear()  // revoked, which the app hasn't heard yet

        val screen = writePublicTab(wonderwall.songId)
        screen.submitTab()
        val submitted = screen.state.shown()
        assertEquals(LoadingState.Success, submitted.submissionStatus)
        assertFalse(submitted.wasPublished)
        assertEquals(Tab.STATUS_PENDING, backend.tab(submitted.createdTabId!!)?.status)
        assertEquals(listOf(submitted.createdTabId), newHome().state.shown().favorites.songs.map { it.tab.tabId })

        val tab = newTabScreen(submitted.createdTabId!!)
        tab.onPublish()
        assertEquals(Message.TabNotPublished, tab.state.shown().userMessage?.message)
        assertEquals(Tab.STATUS_PENDING, tab.state.shown().tab?.status)

        // once it's granted again, trying again works
        backend.admins += "mod"
        tab.onPublish()
        assertEquals(Tab.STATUS_APPROVED, tab.state.shown().tab?.status)
    }

    @Test
    fun onlyTheAdminsOwnAccountPublishes() = app.scenario {
        signInAsAdmin("mod")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = writePublicTab(wonderwall.songId)
        assertTrue(screen.state.shown().publishes)

        signIn("alice")
        assertFalse(screen.state.shown().publishes)
        screen.submitTab()
        assertEquals(Tab.STATUS_PENDING, backend.tab(screen.state.shown().createdTabId!!)?.status)
    }

    @Test
    fun anAdminOpensAnyonesPrivateTabButCantShareOrChangeIt() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice", readers = listOf("bob"))
        signInAsAdmin("mod")

        val state = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Success, state.loadingState)
        assertTrue(state.content.isNotEmpty())
        assertTrue(state.isSeenAsAdmin)
        assertFalse(state.sharesPrivateTab)
        assertFalse(state.canEditOwn)
    }

    @Test
    fun anAdminSharesTheirOwnPrivateTabsAndOnesSharedWithThem() = app.scenario {
        signInAsAdmin("mod")
        for (author in listOf("mod", "alice")) {
            val tab = backend.addPrivateTab(songName = "Song by $author", author = author, readers = listOf("mod"))
            assertTrue(newTabScreen(tab.tabId).state.shown().sharesPrivateTab)
        }
    }

    @Test
    fun anAdminOpensATakenDownTabUntilTheyArentOneAnyMore() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        backend.takeDownPrivateTab(tab.tabId)
        signInAsAdmin("mod")
        assertEquals(LoadingState.Success, newTabScreen(tab.tabId).state.shown().loadingState)

        // the saved copy goes too
        backend.admins.clear()
        val state = newTabScreen(tab.tabId).state.shown()
        assertEquals(LoadingState.Error(Message.TabAccessLost), state.loadingState)
        assertTrue(state.content.isEmpty())
    }

    @Test
    fun aSavedPrivateTabIsForgottenWhenTheAdminSignsOut() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        signInAsAdmin("mod")
        newTabScreen(tab.tabId).state.shown()

        signIn("bob")
        val state = newTabScreen(tab.tabId).state.shown()
        assertEquals(LoadingState.Error(Message.TabAccessLost), state.loadingState)
        assertTrue(state.content.isEmpty())
    }

    @Test
    fun adminModeIsOffUntilAnAdminTurnsItOn() = app.scenario {
        val privateTab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        signInAsAdmin("mod", adminMode = false)
        assertTrue(newAdvancedSettings().state.shown().showAdminMode)
        assertFalse(newAdvancedSettings().state.shown().adminMode)

        // like anyone's account
        assertTrue(newTabScreen(privateTab.tabId).state.shown().loadingState is LoadingState.Error)
        val writing = writePublicTab(wonderwall.songId)
        assertFalse(writing.state.shown().publishes)
        writing.submitTab()
        assertEquals(Tab.STATUS_PENDING, backend.tab(writing.state.shown().createdTabId!!)?.status)

        newAdvancedSettings().setAdminMode(true)
        assertTrue(newAdvancedSettings().state.shown().adminMode)
        assertEquals(LoadingState.Success, newTabScreen(privateTab.tabId).state.shown().loadingState)
        assertTrue(writePublicTab(wonderwall.songId).state.shown().publishes)
    }

    @Test
    fun theVersionPickerListsHiddenVersionsWhileAdminModeIsOn() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val hidden = backend.addPrivateTab(songName = "Wonderwall", artistName = "Oasis", author = "alice")
        signInAsAdmin("mod", adminMode = false)
        val screen = newTabScreen(wonderwall.tabId)
        assertEquals(wonderwall.songId, hidden.songId)
        assertEquals(listOf(wonderwall.tabId), screen.state.shown().listedVersions().map { it.tabId })

        // without leaving the tab
        newAdvancedSettings().setAdminMode(true)
        assertEquals(setOf(wonderwall.tabId, hidden.tabId), screen.state.shown().listedVersions().map { it.tabId }.toSet())

        newAdvancedSettings().setAdminMode(false)
        assertEquals(listOf(wonderwall.tabId), screen.state.shown().listedVersions().map { it.tabId })
    }

    @Test
    fun turningAdminModeOffForgetsOthersPrivateTabs() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        signInAsAdmin("mod")
        assertEquals(LoadingState.Success, newTabScreen(tab.tabId).state.shown().loadingState)

        newAdvancedSettings().setAdminMode(false)

        val state = newTabScreen(tab.tabId).state.shown()
        assertEquals(LoadingState.Error(Message.TabAccessLost), state.loadingState)
        assertTrue(state.content.isEmpty())
    }

    @Test
    fun onlyAdminsGetAdminMode() = app.scenario {
        // left on by an admin who used this phone before
        signInAsAdmin("mod")
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        signIn("bob")

        val settings = newAdvancedSettings()
        settings.setAdminMode(true)
        assertFalse(settings.state.shown().showAdminMode)
        assertFalse(settings.state.shown().adminMode)
        assertFalse(account.isAdmin.value)
        assertTrue(newTabScreen(tab.tabId).state.shown().loadingState is LoadingState.Error)
    }

    @Test
    fun anAdminJoinsATabTheyreInvitedToLikeAnyone() = app.scenario {
        val tab = backend.addPrivateTab(songName = "Secret Song", author = "alice")
        signInWithPro("alice")
        newTabScreen(tab.tabId).state.shown()
        val share = newTabShareDialog(tab.tabId)
        share.createInvite()
        signInAsAdmin("mod")

        val sheet = newJoin(share.state.shown().inviteLink!!)
        sheet.typeName("Mod")
        sheet.join()
        sheet.state.shown()

        assertEquals(listOf("alice", "mod"), backend.tab(tab.tabId)?.readers)
        assertTrue(newTabScreen(tab.tabId).state.shown().sharesPrivateTab)
    }

    @Test
    fun anAdminHasNoProUntilTheyGetSome() = app.scenario {
        signInAsAdmin("mod")
        assertFalse(account.isPlus.value)
        accountServer.grantPro("mod")
        settle()
        assertTrue(account.isPlus.value)
        assertTrue(account.isAdmin.value)
    }
}
