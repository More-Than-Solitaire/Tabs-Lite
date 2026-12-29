package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastReceiver
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.testing.FakeCastReceiverTransport
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Android TV app's tab screen as a phone controls it ([rememberTvRemote]), on a list of blocks 100 px tall */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h500dp-land-mdpi")
class TvRemoteEffectsTest {
    /** The app on the TV */
    private val app = TestApp(Edition.FULL)

    /** Shows the list */
    private val compose = createComposeRule()

    /** Closes the screen before the app */
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(app).around(compose)

    /** The phone casting to it */
    private val phone = FakeCastReceiverTransport()

    /** How far the tab is scrolled */
    private val scrollState = LazyListState()

    /** The last state the TV told the phone */
    private fun lastState() = phone.messages.filterIsInstance<CastTvMessage.State>().last()

    /** How far down the list is, in px */
    private fun scrolledPx() = scrollState.firstVisibleItemIndex * 100 + scrollState.firstVisibleItemScrollOffset

    /** Lets the screen and the app finish what they're doing */
    private fun settleScreen() = repeat(3) {
        compose.waitForIdle()
        app.settle()
    }

    /** The phone sends each of [commands] before the screen gets to any of them */
    private fun send(vararg commands: CastCommand) {
        runBlocking { commands.forEach { phone.phoneSends(it) } }
        settleScreen()
    }

    @Test
    fun scrollsAsThePhoneAsksAndSaysWhereItIs() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        val receiver = CastReceiver(phone, TestScope(dispatcher))
        settle()
        runBlocking { phone.phoneConnects() }
        // before the screen has opened
        runBlocking { phone.phoneSends(CastCommand.OpenTab(tabId, transpose = 2)) }
        settle()
        val tab = newTabScreen(tabId, from = TabSource.REMOTE)
        var open by mutableStateOf(true)
        compose.setContent {
            if (open) {
                val remote = rememberTvRemote(receiver, tabId, tab.viewModel, scrollState)
                TvRemoteEffects(remote, scrollState, lineHeightPx = 20f, firstBlockItemIndex = 1)
                LazyColumn(state = scrollState) { items(40) { Box(Modifier.height(100.dp)) } }
            }
        }
        settleScreen()
        assertEquals(tabId to 2, lastState().tabId to lastState().transpose)
        assertEquals(-1f, lastState().position)

        // pages asked for while one is still scrolling add to it
        send(CastCommand.ScrollBy(pages = 0.5f), CastCommand.ScrollBy(pages = 1f), CastCommand.ScrollBy(lines = 1))
        assertEquals(770, scrolledPx())
        assertEquals(6.7f, lastState().position!!, 0.001f)

        // to a block that isn't on the screen, the newest seek winning
        send(CastCommand.SeekTo(0.1f, 2f), CastCommand.SeekTo(0.5f, 20.5f))
        assertEquals(2150, scrolledPx())
        assertEquals(20.5f, lastState().position!!, 0.001f)

        compose.runOnIdle { open = false }
        settleScreen()
        assertNull(lastState().tabId)
    }
}
