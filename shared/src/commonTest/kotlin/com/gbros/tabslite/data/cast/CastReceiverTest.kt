package com.gbros.tabslite.data.cast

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

@OptIn(ExperimentalCoroutinesApi::class)
class CastReceiverTest {
    private val transport = FakeCastReceiverTransport()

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
        val receiver = receiver()
        val state = CastTvMessage.State(tabId = "5", title = "Song", progress = 0.1f)
        receiver.publish(state)
        advanceUntilIdle()
        assertEquals(listOf<CastTvMessage>(state), transport.messages)
    }

    @Test
    fun scrollingIsThrottledButOtherChangesAreNot() = runTest {
        val receiver = receiver()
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
        assertEquals(emptyList(), transport.messages)
        val state = CastTvMessage.State(tabId = "5")
        receiver.publish(state)
        advanceUntilIdle()
        transport.phoneConnects()
        advanceUntilIdle()
        assertEquals(listOf<CastTvMessage>(state, state), transport.messages)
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
}
