package com.gbros.tabslite.scenarios

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * When the device is low on storage, tabs that were downloaded but aren't in a playlist are forgotten
 */
@RunWith(RobolectricTestRunner::class)
class LowStorageTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun aViewedTabIsForgottenAndDownloadedAgain() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[ch]Em7[/ch] Today is gonna be the day")
        close(newTabScreen(tab.tabId))

        foregroundWithLowStorage()
        disconnect()

        val offline = newTabScreen(tab.tabId)
        assertEquals(LoadingState.Error(Message.TabLoadNoInternet), offline.state.shown().loadingState)
        assertEquals("", offline.state.shown().tab?.content)
        assertEquals("Wonderwall", offline.state.shown().tab?.songName)  // what search shows is kept

        reconnect()
        offline.reload()
        assertEquals("[ch]Em7[/ch] Today is gonna be the day", offline.state.shown().tab?.content)
    }

    @Test
    fun aFavoriteIsKept() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[ch]Em7[/ch] Today is gonna be the day")
        val screen = newTabScreen(tab.tabId)
        screen.tapFavorite()
        settle()
        close(screen)

        foregroundWithLowStorage()
        disconnect()

        val offline = newTabScreen(tab.tabId)
        assertEquals(LoadingState.Success, offline.state.shown().loadingState)
        assertEquals("[ch]Em7[/ch] Today is gonna be the day", offline.state.shown().tab?.content)
    }

    @Test
    fun theOpenTabIsKept() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[ch]Em7[/ch] Today is gonna be the day")
        val screen = newTabScreen(tab.tabId)

        foregroundWithLowStorage()

        assertEquals("[ch]Em7[/ch] Today is gonna be the day", screen.state.shown().tab?.content)

        // and it's forgotten once closed
        close(screen)
        passHours(24)
        foregroundWithLowStorage()
        disconnect()
        assertEquals("", newTabScreen(tab.tabId).state.shown().tab?.content)
    }

    @Test
    fun itClearsAtMostOnceADay() = app.scenario {
        foregroundWithLowStorage()
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[ch]Em7[/ch] Today is gonna be the day")
        close(newTabScreen(tab.tabId))

        passHours(23)
        foregroundWithLowStorage()
        disconnect()
        assertEquals("[ch]Em7[/ch] Today is gonna be the day", newTabScreen(tab.tabId).state.shown().tab?.content)
    }

    @Test
    fun nothingIsClearedWithEnoughStorage() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[ch]Em7[/ch] Today is gonna be the day")
        close(newTabScreen(tab.tabId))

        foregroundWithLowStorage(low = false)
        disconnect()
        assertEquals("[ch]Em7[/ch] Today is gonna be the day", newTabScreen(tab.tabId).state.shown().tab?.content)
    }
}
