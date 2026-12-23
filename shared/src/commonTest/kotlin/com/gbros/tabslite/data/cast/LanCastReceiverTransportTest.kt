package com.gbros.tabslite.data.cast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of [LanCastReceiverTransport], with phones faked */
@OptIn(ExperimentalCoroutinesApi::class)
class LanCastReceiverTransportTest {
    /** The phones connecting */
    private val phones = MutableSharedFlow<LineConnection>(extraBufferCapacity = 4)

    /** A phone's connection, which it ends by closing [says] */
    private class FakePhone : LineConnection {
        /** Lines from the phone */
        val says = Channel<String>(Channel.UNLIMITED)

        /** What the TV sent */
        val heard = mutableListOf<String>()

        /** Whether the TV closed it */
        var closed = false
        override val lines: Flow<String> = says.receiveAsFlow()
        override suspend fun send(line: String): Boolean {
            heard += line
            return !closed
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun passesLinesBothWaysAndSaysItsThere() = runTest {
        val scope = backgroundScope + UnconfinedTestDispatcher(testScheduler)
        val transport = LanCastReceiverTransport({ phones }, scope)
        val commands = mutableListOf<String>()
        var connected = 0
        scope.launch { transport.incomingCommands.collect { commands += it } }
        scope.launch { transport.senderConnected.collect { connected++ } }
        transport.send("nobody hears this")

        val phone = FakePhone()
        phones.emit(phone)
        assertEquals(1, connected)
        assertTrue(transport.anySenderConnected.first())
        phone.says.send("open")
        transport.send("state")
        assertEquals(listOf("open"), commands)
        assertEquals(listOf("state"), phone.heard)
        advanceTimeBy(6_500)
        assertEquals(listOf("state", "", ""), phone.heard)

        phone.says.close()
        assertFalse(transport.anySenderConnected.first())
        assertTrue(phone.closed)
        advanceTimeBy(6_500)
        assertEquals(3, phone.heard.size)
    }

    @Test
    fun aPhoneThatConnectsWhileTheAppStartsIsHeard() = runTest {
        val scope = backgroundScope + UnconfinedTestDispatcher(testScheduler)
        // a phone waits at the server until it's taken
        val waiting = Channel<LineConnection>(Channel.UNLIMITED)
        val transport = LanCastReceiverTransport({ waiting.receiveAsFlow() }, scope)
        val phone = FakePhone()
        phone.says.send(CastProtocol.encode(CastCommand.OpenTab("song")))
        waiting.send(phone)
        assertFalse(transport.anySenderConnected.first())

        // the app's screens are there
        val receiver = CastReceiver(transport, scope)
        assertEquals("song", receiver.pendingOpen.value?.tabId)
        assertEquals(listOf(CastProtocol.encode(CastTvMessage.State())), phone.heard)
    }

    @Test
    fun theLatestPhoneWins() = runTest {
        val scope = backgroundScope + UnconfinedTestDispatcher(testScheduler)
        val transport = LanCastReceiverTransport({ phones }, scope)
        CastReceiver(transport, scope)
        val first = FakePhone()
        val second = FakePhone()
        phones.emit(first)
        phones.emit(second)
        assertTrue(first.closed)
        assertTrue(transport.anySenderConnected.first())
        transport.send("state")
        assertEquals("state", second.heard.last())
        assertFalse("state" in first.heard)
    }
}
