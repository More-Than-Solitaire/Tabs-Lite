package com.gbros.tabslite.scenarios

import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastReceiver
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.testing.FakeCastReceiverTransport
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.tab.TvTabRemote
import com.gbros.tabslite.ui.tab.TvTabScroller
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Apple TV app's tab screen as a phone controls it, in the edition the TV app is */
@RunWith(RobolectricTestRunner::class)
class TvTabRemoteTest {
    /** The app on the TV */
    @get:Rule
    val app = TestApp(Edition.FOSS)

    /** The phone casting to it */
    private val phone = FakeCastReceiverTransport()

    /** What the screen was asked to scroll, in order */
    private val scrolls = mutableListOf<String>()

    /** The screen's scrolling */
    private val scroller = object : TvTabScroller {
        override fun scrollBy(pages: Float, lines: Int) {
            scrolls += "by $pages $lines"
        }

        override fun seekTo(percent: Float, position: Float?) {
            scrolls += "to $percent $position"
        }
    }

    /** The last state the TV told the phone */
    private fun lastState() = phone.messages.filterIsInstance<CastTvMessage.State>().last()

    @Test
    fun showsWhatThePhoneAsksForAndSaysSo() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        val receiver = CastReceiver(phone, TestScope(dispatcher))
        settle()
        runBlocking { phone.phoneConnects() }
        // before the screen has opened
        runBlocking { phone.phoneSends(CastCommand.OpenTab(tabId, transpose = 2)) }
        settle()
        val tab = newTabScreen(tabId, from = TabSource.REMOTE)
        val remote = TvTabRemote(receiver, tabId, tab.viewModel, scroller, TestScope(dispatcher))
        settle()
        assertEquals(2, tab.state.shown().transpose)
        assertEquals(tabId to 2, lastState().tabId to lastState().transpose)

        runBlocking { phone.phoneSends(CastCommand.ScrollBy(pages = 0.5f)) }
        runBlocking { phone.phoneSends(CastCommand.SeekTo(0.25f, 3.5f)) }
        runBlocking { phone.phoneSends(CastCommand.Transpose(4)) }
        remote.onScrolled(0.25f, 3.5f)
        settle()
        assertEquals(listOf("by 0.5 0", "to 0.25 3.5"), scrolls)
        assertEquals(4, lastState().transpose)
        assertEquals(3.5f, lastState().position)

        remote.close()
        settle()
        assertNull(lastState().tabId)
    }

    @Test
    fun asksThePhoneForATabItCantLoad() = app.scenario {
        val receiver = CastReceiver(phone, TestScope(dispatcher))
        settle()
        runBlocking { phone.phoneConnects() }
        runBlocking { phone.phoneSends(CastCommand.OpenTab("private-tab")) }
        settle()
        val tab = newTabScreen("private-tab", from = TabSource.REMOTE)
        TvTabRemote(receiver, "private-tab", tab.viewModel, scroller, TestScope(dispatcher))
        settle()
        assertEquals(CastTvMessage.NeedsContent("private-tab"), phone.messages.last { it is CastTvMessage.NeedsContent })

        runBlocking { phone.phoneSends(CastCommand.ContentFallback("private-tab", markup = "{ch:G}Mine", songName = "My song")) }
        settle()
        assertEquals("My song", tab.state.shown().tab?.songName)
        assertEquals("private-tab", lastState().tabId)
    }
}
