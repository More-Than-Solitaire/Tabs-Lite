package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TakenDownTabTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun aTakenDownTabSaysItMayHaveBeenTakenDown() = app.scenario {
        val tab = backend.addTab(songName = "Remember The Time", artistName = "Michael Jackson", version = 2)
        backend.takeDown(tab.tabId)
        newSearch("Remember The Time").state.shown()  // search still lists it

        val tabScreen = newTabScreen(tab.tabId)

        assertEquals(LoadingState.Error(R.string.message_tab_unavailable_for_legal_reasons), tabScreen.state.shown().loadingState)
        assertEquals("Remember The Time", tabScreen.state.shown().tab?.songName)
    }

    @Test
    fun aMissingTabsLiteTabStillAsksToBeReported() = app.scenario {
        val tabScreen = newTabScreen("someUserCreatedTabId")

        assertEquals(LoadingState.Error(R.string.message_tab_not_found), tabScreen.state.shown().loadingState)
    }

    @Test
    fun aTabMarkedAsTakenDownSaysItWasTakenDown() = app.scenario {
        val tab = backend.addTab(songName = "Remember The Time", artistName = "Michael Jackson", version = 2)
        backend.takeDownForLegalReasons(tab.tabId)

        val state = newTabScreen(tab.tabId).state.shown()

        assertEquals(LoadingState.Error(R.string.message_tab_taken_down), state.loadingState)
        assertEquals("Remember The Time", state.tab?.songName)
        assertTrue(state.tab!!.isTakenDown())
    }

    @Test
    fun aTabDownloadedBeforeItWasTakenDownIsStillShown() = app.scenario {
        val tab = backend.addTab(songName = "Remember The Time", artistName = "Michael Jackson", content = "[ch]Am[/ch] Do you remember")
        close(newTabScreen(tab.tabId).also { it.state.shown() })
        backend.takeDownForLegalReasons(tab.tabId)

        val tabScreen = newTabScreen(tab.tabId)
        tabScreen.reload()
        val state = tabScreen.state.shown()

        assertEquals(LoadingState.Success, state.loadingState)
        assertTrue(state.tab!!.isTakenDown())
        assertTrue(state.tab!!.content.contains("Do you remember"))
        assertTrue(state.content.isNotEmpty())
    }

    @Test
    fun takenDownVersionsAreListedAsRemovedAfterTheOthers() = app.scenario {
        val first = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 1, votes = 10)
        val removed = backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 2, votes = 50)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", version = 3, votes = 20)
        backend.takeDownForLegalReasons(removed.tabId)

        val versions = newSongVersions(first.songId).state.shown().versions
        assertEquals(listOf(3, 1, 2), versions.map { it.version })
        assertEquals(listOf(false, false, true), versions.map { it.isTakenDown() })

        val dropdown = newTabScreen(first.tabId).state.shown().songVersions
        assertEquals(removed.tabId, dropdown.last().tabId)
        assertTrue(dropdown.last().isTakenDown())
        assertFalse(dropdown.first().isTakenDown())
    }
}
