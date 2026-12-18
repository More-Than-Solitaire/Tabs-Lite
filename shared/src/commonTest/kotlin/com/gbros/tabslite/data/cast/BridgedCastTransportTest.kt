package com.gbros.tabslite.data.cast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [BridgedCastTransport] */
@OptIn(ExperimentalCoroutinesApi::class)
class BridgedCastTransportTest {
    /** A [CastBridge] that records what it's sent and whether it was disconnected */
    private class FakeBridge : CastBridge {
        /** The listener [start] was given */
        lateinit var listener: CastBridgeListener
        /** Each message sent, in order */
        val sent = mutableListOf<String>()
        /** Whether [disconnect] was called */
        var ended = false

        override fun start(listener: CastBridgeListener) {
            this.listener = listener
        }

        override fun send(message: String) {
            sent += message
        }

        override fun disconnect(stopTvApp: Boolean) {
            ended = true
            listener.onDisconnected()
        }
    }

    /** The fake bridge under [transport] */
    private val bridge = FakeBridge()
    /** The [BridgedCastTransport] under test */
    private val transport = BridgedCastTransport(bridge)

    @Test
    fun followsTheSession() {
        assertEquals(CastConnection.Disconnected, transport.connection.value)
        bridge.listener.onConnecting("Den TV")
        assertEquals(CastConnection.Connecting("Den TV"), transport.connection.value)
        bridge.listener.onConnected("Den TV")
        assertEquals(CastConnection.Connected("Den TV"), transport.connection.value)
        bridge.listener.onReconnecting("Den TV")
        assertEquals(CastConnection.Reconnecting("Den TV"), transport.connection.value)
        bridge.listener.onFailed("timeout")
        assertEquals(CastConnection.Failed("timeout"), transport.connection.value)
        transport.disconnect()
        assertEquals(CastConnection.Disconnected, transport.connection.value)
        assertEquals(true, bridge.ended)
    }

    @Test
    fun carriesMessagesBothWays() = runTest {
        val received = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { transport.incoming.toList(received) }
        bridge.listener.onMessage("from the TV")
        transport.send("from the phone")
        assertEquals(listOf("from the TV"), received)
        assertEquals(listOf("from the phone"), bridge.sent)
    }
}
