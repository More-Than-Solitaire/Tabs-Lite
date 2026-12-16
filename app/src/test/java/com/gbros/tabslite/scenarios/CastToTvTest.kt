package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.testing.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CastToTvTest {
    @get:Rule
    val app = TestApp()

    private fun TestApp.connectToTv() {
        runBlocking { cast.connect("tv-1") }
        settle()
    }

    private fun TestApp.tvSays(message: CastTvMessage) {
        runBlocking { castTransport.tvSends(message) }
        settle()
    }

    @Test
    fun theCastButtonIsForProOnly() = app.scenario {
        val tab = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signIn("free-user")
        assertFalse(newTabScreen(tab).state.shown().cast.available)

        signInWithPro("pro-user")
        assertTrue(newTabScreen(tab).state.shown().cast.available)
    }

    @Test
    fun anEditionWithoutCastingHasNoButton() {
        val foss = TestApp(Edition.FOSS)
        // the foss edition has no accounts, so no Pro either; the transport is what hides it
        assertFalse(foss.cast.available)
    }

    @Test
    fun connectingShowsTheTabOnTheTvAndTurnsTheScreenIntoARemote() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        assertNull(tab.state.shown().cast.remote)

        connectToTv()

        // asked to open the tab, until the TV says it has
        val open = castTransport.commands.filterIsInstance<CastCommand.OpenTab>().first()
        assertEquals(tabId, open.tabId)
        assertEquals(0, open.transpose)
        assertEquals("Living room TV", tab.state.shown().cast.remote?.tvName)
        assertNull(tab.state.shown().cast.remote?.tv)

        tvSays(CastTvMessage.State(tabId = tabId, title = "Creep", progress = 0.25f, transpose = 0))
        assertEquals(0.25f, tab.state.shown().cast.remote?.tv?.progress)
    }

    @Test
    fun theRemoteSendsWhatYouDoToTheTv() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, transpose = 11, fontSizeSp = 20f))
        castTransport.sent.clear()

        tab.remoteTranspose(1)
        tab.remotePlayPause(true)
        tab.remotePage(forward = true)
        settle()

        // the TV's own transposition is the one that's changed, wrapping around the octave
        assertEquals(
            listOf(CastCommand.Transpose(0), CastCommand.Autoscroll(running = true), CastCommand.ScrollBy(pages = 0.9f)),
            castTransport.commands,
        )
    }

    @Test
    fun stoppingGivesTheTabBackToThePhone() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId))

        tab.stopCasting()
        settle()

        assertEquals(CastCommand.Stop, castTransport.commands.last())
        assertNull(tab.state.shown().cast.remote)
    }

    @Test
    fun theTvEndingTheSessionGivesTheTabBackToo() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        castTransport.tvDisconnects()
        settle()
        assertNull(tab.state.shown().cast.remote)
    }
}
