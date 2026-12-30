package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the tab screen says for a tab that was taken down or can't be found. */
@RunWith(RobolectricTestRunner::class)
class TakenDownTabTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun aTakenDownTabSaysItMayHaveBeenTakenDown() = app.scenario {
        val tab = backend.addTab(songName = "Remember The Time", artistName = "Michael Jackson", version = 2)
        backend.takeDown(tab.tabId)
        newSearch("Remember The Time").state.shown()  // search still lists it

        val tabScreen = newTabScreen(tab.tabId)

        assertEquals(LoadingState.Error(Message.TabUnavailableForLegalReasons), tabScreen.state.shown().loadingState)
        assertEquals("Remember The Time", tabScreen.state.shown().tab?.songName)
    }

    @Test
    fun aSavedTabKeepsItsContentWhenTheServersIsBlank() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", content = "[ch]Em7[/ch] Today is gonna be the day")
        val tabScreen = newTabScreen(tab.tabId)
        backend.replaceContent(tab.tabId, "")

        tabScreen.onReload()

        assertEquals("[ch]Em7[/ch] Today is gonna be the day", tabScreen.state.shown().tab?.content)
    }

    @Test
    fun aMissingTabsLiteTabStillAsksToBeReported() = app.scenario {
        val tabScreen = newTabScreen("someUserCreatedTabId")

        assertEquals(LoadingState.Error(Message.TabNotFound), tabScreen.state.shown().loadingState)
    }
}
