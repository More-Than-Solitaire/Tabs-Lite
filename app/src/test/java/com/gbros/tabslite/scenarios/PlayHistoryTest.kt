package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.history.Recent
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestTabScreen
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which tabs the app remembers were opened and played, and turning that off. */
@RunWith(RobolectricTestRunner::class)
class PlayHistoryTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** The IDs of the tabs opened, newest first */
    private fun TestApp.opened(): List<String> = recent(Recent.Opened)

    /** The IDs of the tabs played, newest first */
    private fun TestApp.played(): List<String> = recent(Recent.Played)

    /** The IDs of the [recent] tabs, newest first */
    private fun TestApp.recent(recent: Recent): List<String> {
        settle()
        return runBlocking { playHistory.recentTabs(recent).first().map { it.tabId } }
    }

    /** Adds a tab of a song named [name] to the backend, and returns its ID */
    private fun TestApp.addSong(name: String): String = backend.addTab(songName = name, artistName = "Oasis").tabId

    /** Opens the tab [tabId], and leaves it after [minutes] */
    private fun TestApp.openFor(tabId: String, minutes: Int): TestTabScreen = newTabScreen(tabId).also {
        if (minutes > 0) passMinutesWhileOpen(minutes)
        close(it)
    }

    @Test
    fun aTabCountsAsPlayedOnceItHasBeenOpenForAMinute() = app.scenario {
        val wonderwall = addSong("Wonderwall")
        val supersonic = addSong("Supersonic")

        openFor(wonderwall, minutes = 1)
        openFor(supersonic, minutes = 0)

        assertEquals(setOf(wonderwall, supersonic), opened().toSet())
        assertEquals(listOf(wonderwall), played())
    }

    @Test
    fun startingAutoscrollCountsAsPlaying() = app.scenario {
        val wonderwall = addSong("Wonderwall")
        val tab = newTabScreen(wonderwall)
        assertEquals(emptyList<String>(), played())

        tab.onAutoscrollButtonClick()

        assertEquals(listOf(wonderwall), played())
    }

    @Test
    fun timeInTheBackgroundDoesNotCount() = app.scenario {
        val wonderwall = addSong("Wonderwall")
        val tab = newTabScreen(wonderwall)

        tab.leaveApp()
        settle()
        passMinutesWhileOpen(60)
        assertEquals(emptyList<String>(), played())

        tab.comeToFront()
        settle()
        passMinutesWhileOpen(1)
        assertEquals(listOf(wonderwall), played())
    }

    @Test
    fun theLastTabOpenedIsFirstAndEachIsListedOnce() = app.scenario {
        val wonderwall = addSong("Wonderwall")
        val supersonic = addSong("Supersonic")

        openFor(wonderwall, minutes = 1)
        openFor(supersonic, minutes = 1)
        assertEquals(listOf(supersonic, wonderwall), played())
        passHours(24)
        openFor(wonderwall, minutes = 1)

        assertEquals(listOf(wonderwall, supersonic), opened())
        assertEquals(listOf(wonderwall, supersonic), played())
    }

    @Test
    fun aTabThatCouldNotBeLoadedIsNotRemembered() = app.scenario {
        newTabScreen("no-such-tab")

        assertEquals(emptyList<String>(), opened())
    }

    @Test
    fun aTabAPhoneShowsOnATvIsOnlyInThePhonesHistory() = app.scenario {
        newTabScreen(addSong("Wonderwall"), from = TabSource.REMOTE)
        passMinutesWhileOpen(1)

        assertEquals(emptyList<String>(), opened())
    }

    @Test
    fun turnedOffNothingMoreIsRememberedAndWhatWasStays() = app.scenario {
        val wonderwall = addSong("Wonderwall")
        val supersonic = addSong("Supersonic")
        openFor(wonderwall, minutes = 1)

        val settings = newAdvancedSettings()
        assertTrue(settings.state.shown().keepPlayHistory)
        settings.setKeepPlayHistory(false)
        openFor(supersonic, minutes = 1)
        assertFalse(settings.state.shown().keepPlayHistory)
        assertEquals(listOf(wonderwall), opened())

        settings.setKeepPlayHistory(true)
        openFor(supersonic, minutes = 1)
        assertEquals(listOf(supersonic, wonderwall), played())
    }

    @Test
    fun turnedOffWhileATabIsOpenItIsNotCountedAsPlayed() = app.scenario {
        val tab = newTabScreen(addSong("Wonderwall"))
        newAdvancedSettings().setKeepPlayHistory(false)
        settle()

        tab.onAutoscrollButtonClick()

        assertEquals(emptyList<String>(), played())
    }

    @Test
    fun clearingForgetsEveryTab() = app.scenario {
        val settings = newAdvancedSettings()
        assertFalse(settings.state.shown().hasPlayHistory)
        openFor(addSong("Wonderwall"), minutes = 1)
        assertTrue(settings.state.shown().hasPlayHistory)

        settings.clearPlayHistory()

        assertFalse(settings.state.shown().hasPlayHistory)
        assertEquals(emptyList<String>(), opened())
    }

    @Test
    fun aYearLaterATabIsForgotten() = app.scenario {
        val wonderwall = addSong("Wonderwall")
        val supersonic = addSong("Supersonic")
        openFor(wonderwall, minutes = 1)
        passHours(24 * 200)
        openFor(supersonic, minutes = 1)

        passHours(24 * 200)
        playHistory.start()

        assertEquals(listOf(supersonic), opened())
    }
}
