package com.gbros.tabslite.platform

import com.gbros.tabslite.data.cast.CastProtocol
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.cast.LanCastReceiverTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/** The Fire TV app's end of casting, [LanCastReceiverTransport] on a [SocketLineServer], with phones on real sockets */
@RunWith(RobolectricTestRunner::class)
class SocketLineServerTest {
    /** A port nothing listens on */
    private val port = ServerSocket(0).use { it.localPort }

    /** Whether the TV app is on screen */
    private val onScreen = MutableStateFlow(true)

    /** Where the TV app runs */
    private val scope = CoroutineScope(Dispatchers.Default)

    /** The TV app's end */
    private val tv = LanCastReceiverTransport(SocketLineServer(onScreen, port), scope, heartbeatMs = 50)

    @Before
    fun listen() {
        // as the app does once it has started; phones are only taken then
        scope.launch { tv.senderConnected.collect() }
        scope.launch { tv.incomingCommands.collect() }
    }

    @After
    fun stop() = scope.cancel()

    /** A phone's connection, retrying while the server starts */
    private suspend fun phone(): Socket = withTimeout(5_000) {
        var socket: Socket? = null
        while (socket == null) {
            socket = try {
                Socket(InetAddress.getLoopbackAddress(), port).apply { soTimeout = 5_000 }
            } catch (_: IOException) {
                delay(20)
                null
            }
        }
        socket
    }

    /** Whether the server's port takes a connection now */
    private fun takesConnections(): Boolean = try {
        Socket(InetAddress.getLoopbackAddress(), port).close()
        true
    } catch (_: IOException) {
        false
    }

    /** Sends [text] as a phone, and returns what the TV app got */
    private suspend fun Socket.sendAndHear(text: String): String = withTimeout(5_000) {
        val heard = scope.async(start = CoroutineStart.UNDISPATCHED) { tv.incomingCommands.first() }
        getOutputStream().write((text + "\n").toByteArray())
        heard.await()
    }

    /** The next line from the TV that isn't a heartbeat, or null if it ended the connection */
    private fun Socket.nextMessage(): String? = try {
        getInputStream().bufferedReader().lineSequence().firstOrNull { it.isNotEmpty() }
    } catch (_: java.net.SocketException) {
        null
    }

    @Test
    fun carriesMessagesBothWays() = runBlocking {
        phone().use { phone ->
            assertEquals("open", phone.sendAndHear("open"))
            tv.send("state")
            assertEquals("state", phone.nextMessage())
        }
    }

    @Test
    fun theLatestPhoneReplacesTheOneBefore() = runBlocking {
        phone().use { first ->
            assertEquals("one", first.sendAndHear("one"))
            phone().use { second ->
                assertEquals("two", second.sendAndHear("two"))
                // the first phone is told, and cut off though it doesn't hang up
                assertEquals(CastProtocol.encode(CastTvMessage.Replaced), first.nextMessage())
                assertNull(first.nextMessage())
            }
        }
    }

    @Test
    fun endsAConnectionWhoseLineNeverEnds() = runBlocking {
        phone().use { phone ->
            assertEquals("open", phone.sendAndHear("open"))
            try {
                phone.getOutputStream().write(ByteArray(500_000) { 'x'.code.toByte() })
            } catch (_: IOException) {
                // the TV hung up before it was all sent
            }
            assertNull(phone.nextMessage())
        }
    }

    @Test
    fun onlyTakesPhonesWhileOnScreen() = runBlocking {
        phone().use { phone ->
            assertEquals("open", phone.sendAndHear("open"))
            onScreen.value = false
            assertNull(phone.nextMessage())
            withTimeout(5_000) { tv.anySenderConnected.first { !it } }
        }
        // the thread waiting for phones may hold the port for a moment after the server is closed
        withTimeout(5_000) { while (takesConnections()) delay(20) }
        onScreen.value = true
        phone().use { assertEquals("again", it.sendAndHear("again")) }
    }
}
