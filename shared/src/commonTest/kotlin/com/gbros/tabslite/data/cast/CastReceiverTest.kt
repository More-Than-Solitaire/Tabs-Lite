package com.gbros.tabslite.data.cast

import com.gbros.tabslite.testing.withRecordedReports
import com.gbros.tabslite.testing.FakeCastReceiverTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [CastReceiver] */
@OptIn(ExperimentalCoroutinesApi::class)
class CastReceiverTest {
    /** The fake transport [receiver] uses */
    private val transport = FakeCastReceiverTransport()

    /** A [CastReceiver] on [transport] in the test's background scope, sending scroll updates at most every 200 ms */
    private fun TestScope.receiver() =
        CastReceiver(transport, backgroundScope + UnconfinedTestDispatcher(testScheduler), stateIntervalMs = 200)

    @Test
    fun passesOnCommandsAndIgnoresUnknownOnes() = runTest {
        val receiver = receiver()
        val received = mutableListOf<CastCommand>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { receiver.commands.toList(received) }
        transport.phoneSends(CastCommand.OpenTab("5", transpose = 2))
        transport.phoneSendsRaw("""{"v":2,"message":{"type":"Levitate"}}""")
        transport.phoneSendsRaw("not json")
        transport.phoneSends(CastCommand.Stop)
        advanceUntilIdle()
        assertEquals(listOf(CastCommand.OpenTab("5", transpose = 2), CastCommand.Stop), received)
    }

    @Test
    fun publishedStateReachesThePhone() = runTest {
        val state = CastTvMessage.State(tabId = "5", title = "Song", progress = 0.1f)
        receiver().screenOpened().publish(state)
        advanceUntilIdle()
        assertEquals(listOf<CastTvMessage>(state), transport.messages)
    }

    @Test
    fun scrollingIsThrottledButOtherChangesAreNot() = runTest {
        val receiver = receiver().screenOpened()
        val first = CastTvMessage.State(tabId = "5", progress = 0f)
        receiver.publish(first)
        receiver.publish(first.copy(progress = 0.1f))
        receiver.publish(first.copy(progress = 0.2f))
        advanceTimeBy(50)
        // the second scroll waits for the interval, and only the newest is sent
        assertEquals(listOf(0f), transport.messages.map { (it as CastTvMessage.State).progress })
        advanceTimeBy(300)
        assertEquals(listOf(0f, 0.2f), transport.messages.map { (it as CastTvMessage.State).progress })
        // a change that isn't scrolling goes straight out
        receiver.publish(first.copy(progress = 0.2f, autoscroll = true))
        advanceUntilIdle()
        assertEquals(3, transport.messages.size)
        assertEquals(true, (transport.messages.last() as CastTvMessage.State).autoscroll)
    }

    @Test
    fun aPhoneThatConnectsGetsTheCurrentState() = runTest {
        val receiver = receiver()
        transport.phoneConnects()
        advanceUntilIdle()
        // nothing is open, which the phone is told so it doesn't wait to find out
        assertEquals(listOf<CastTvMessage>(CastTvMessage.State()), transport.messages)
        transport.sent.clear()
        val state = CastTvMessage.State(tabId = "5")
        receiver.screenOpened().publish(state)
        advanceUntilIdle()
        transport.phoneConnects()
        advanceUntilIdle()
        assertEquals(listOf<CastTvMessage>(state, state), transport.messages)
    }

    @Test
    fun aTabThatReplacesAnotherIsntClearedWhenTheOldOneCloses() = runTest {
        val receiver = receiver()
        val old = receiver.screenOpened()
        old.publish(CastTvMessage.State(tabId = "5"))
        advanceUntilIdle()
        val new = receiver.screenOpened()
        new.publish(CastTvMessage.State(tabId = "6"))
        advanceUntilIdle()
        // the old screen goes away after the new one is there, and may still change meanwhile
        old.publish(CastTvMessage.State(tabId = "5", progress = 0.5f))
        old.close()
        advanceUntilIdle()
        assertEquals(listOf<CastTvMessage>(CastTvMessage.State(tabId = "5"), CastTvMessage.State(tabId = "6")), transport.messages)
        new.close()
        advanceUntilIdle()
        assertEquals(CastTvMessage.State(), transport.messages.last())
    }

    @Test
    fun aPhoneAskingForTheTabThatsShownIsToldSo() = runTest {
        val receiver = receiver()
        val state = CastTvMessage.State(tabId = "5")
        receiver.screenOpened().publish(state)
        advanceUntilIdle()
        transport.sent.clear()
        transport.phoneSends(CastCommand.OpenTab("5"))
        transport.phoneSends(CastCommand.OpenTab("6"))
        advanceUntilIdle()
        assertEquals(listOf<CastTvMessage>(state), transport.messages)
    }

    @Test
    fun asksThePhoneForContent() = runTest {
        val receiver = receiver()
        receiver.requestContent("9")
        assertEquals(listOf<CastTvMessage>(CastTvMessage.NeedsContent("9")), transport.messages)
    }

    @Test
    fun anOpenedTabStaysPendingUntilItsScreenAppliesIt() = runTest {
        val receiver = receiver()
        val open = CastCommand.OpenTab("5", transpose = 2)
        transport.phoneSends(open)
        advanceUntilIdle()
        assertEquals(open, receiver.pendingOpen.value)
        receiver.openApplied(CastCommand.OpenTab("6"))
        assertEquals(open, receiver.pendingOpen.value)
        receiver.openApplied(open)
        assertEquals(null, receiver.pendingOpen.value)
        transport.phoneSends(open)
        transport.phoneSends(CastCommand.Stop)
        advanceUntilIdle()
        assertEquals(null, receiver.pendingOpen.value)
    }

    @Test
    fun theTvTagsItsReportsWithThePhonesSessionUntilItStops() = withRecordedReports { reports ->
        runTest {
            val receiver = receiver()
            // from a phone app that doesn't say
            transport.phoneSends(CastCommand.OpenTab("5"))
            advanceUntilIdle()
            assertNull(reports.tags[CastRepository.SESSION_TAG])

            transport.phoneSends(CastCommand.OpenTab("5", session = "abc"))
            advanceUntilIdle()
            assertEquals("abc", reports.tags[CastRepository.SESSION_TAG])
            assertEquals("abc", receiver.sessionId)

            // a new session replaces it
            transport.phoneSends(CastCommand.OpenTab("6", session = "def"))
            advanceUntilIdle()
            assertEquals("def", reports.tags[CastRepository.SESSION_TAG])

            transport.phoneSends(CastCommand.Stop)
            advanceUntilIdle()
            assertNull(reports.tags[CastRepository.SESSION_TAG])
            assertNull(receiver.sessionId)
        }
    }

    @Test
    fun aPhoneIsCastingWhileConnectedUntilItSaysStop() = runTest {
        val receiver = receiver()
        advanceUntilIdle()
        assertFalse(receiver.phoneConnected.value)
        transport.phoneConnects()
        advanceUntilIdle()
        assertTrue(receiver.phoneConnected.value)
        transport.phoneSends(CastCommand.Stop)
        advanceUntilIdle()
        assertFalse(receiver.phoneConnected.value)
        transport.phoneSends(CastCommand.OpenTab("5"))
        advanceUntilIdle()
        assertTrue(receiver.phoneConnected.value)
        // the phone went away without saying stop
        transport.phoneDisconnects()
        advanceUntilIdle()
        assertFalse(receiver.phoneConnected.value)
    }
}
