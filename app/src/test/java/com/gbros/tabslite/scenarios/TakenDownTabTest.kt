package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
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
}
