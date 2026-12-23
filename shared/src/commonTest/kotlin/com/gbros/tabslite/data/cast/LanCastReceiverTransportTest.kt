package com.gbros.tabslite.data.cast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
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
import kotlin.test.assertIs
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
        val commands = mutableListOf<String>()
        scope.launch { transport.incomingCommands.collect { commands += it } }
        phones.emit(first)
        phones.emit(second)
        assertEquals(CastProtocol.encode(CastTvMessage.Replaced), first.heard.last())
        assertTrue(transport.anySenderConnected.first())
        first.says.send("late")
        second.says.send("open")
        assertEquals(listOf("open"), commands)
        transport.send("state")
        assertEquals("state", second.heard.last())
        assertFalse("state" in first.heard)

        // a phone that doesn't hang up, as an older app or one that's gone, is cut off
        assertFalse(first.closed)
        advanceTimeBy(3_000)
        assertTrue(first.closed)
        assertFalse(second.closed)
        assertTrue(transport.anySenderConnected.first())
    }

    /** One end of a connection, which the other end sees closing */
    private class Pipe(private val reads: Channel<String>, private val writes: Channel<String>) : LineConnection {
        override val lines: Flow<String> = reads.receiveAsFlow()
        override suspend fun send(line: String): Boolean = writes.trySend(line).isSuccess
        override fun close() {
            reads.close()
            writes.close()
        }
    }

    /** One TV, whose app is always open */
    private object OneTv : LanTvs {
        override val kind = CastDeviceKind.ROKU
        override val devices = MutableStateFlow(listOf(CastDevice("tv", "Den", CastDeviceKind.ROKU)))
        override val findTimeoutMs = 0L
        override val openTimeoutMs = 1_000L
        override fun discover(on: Boolean) = Unit
        override suspend fun <T> whileSearching(block: suspend () -> T): T = block()
        override fun address(deviceId: String) = LanAddress("tv", 8791)
        override suspend fun open(deviceId: String) = true
        override suspend fun close(deviceId: String) = Unit
    }

    @Test
    fun twoPhonesDoNotTakeTheTvFromEachOtherForever() = runTest {
        val scope = backgroundScope + UnconfinedTestDispatcher(testScheduler)
        CastReceiver(LanCastReceiverTransport({ phones }, scope), scope)
        var connections = 0
        fun phone() = LanCastTransport(OneTv, { _, _ ->
            delay(5)
            connections++
            val toTv = Channel<String>(Channel.UNLIMITED)
            val toPhone = Channel<String>(Channel.UNLIMITED)
            phones.emit(Pipe(reads = toTv, writes = toPhone))
            Pipe(reads = toPhone, writes = toTv)
        }, scope)
        val first = phone()
        val second = phone()
        first.connect("tv")
        advanceTimeBy(1_000)
        assertIs<CastConnection.Connected>(first.connection.value)
        second.connect("tv")
        advanceTimeBy(30_000)
        assertEquals(CastConnection.Disconnected, first.connection.value)
        assertIs<CastConnection.Connected>(second.connection.value)
        assertEquals(2, connections)

        // and the first can take it back when its user asks
        first.connect("tv")
        advanceTimeBy(30_000)
        assertIs<CastConnection.Connected>(first.connection.value)
        assertEquals(CastConnection.Disconnected, second.connection.value)
        assertEquals(3, connections)
    }
}
