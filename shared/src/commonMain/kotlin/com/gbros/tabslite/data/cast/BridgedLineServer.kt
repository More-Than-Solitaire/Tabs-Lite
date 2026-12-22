package com.gbros.tabslite.data.cast

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/** What happens on a [LineBridge]'s connection; called on any thread */
interface LineBridgeListener {
    /** The other side sent [line], given without its line break */
    fun onLine(line: String)

    /** Either side ended the connection, or it broke */
    fun onClosed()
}

/** One phone's connection to the Apple TV app (`ios/TabsLiteTV/BonjourLineServer.swift`) */
interface LineBridge {
    /** Report to [listener] from now on, until [close] */
    fun start(listener: LineBridgeListener)

    /** Sends [line], which has no line breaks; false if the connection is gone */
    fun send(line: String): Boolean

    /** Ends the connection; does nothing the second time */
    fun close()
}

/** Gets a [LineServerBridge]'s connections; called on any thread */
interface LineServerBridgeListener {
    /** A phone connected */
    fun onConnection(line: LineBridge)
}

/** The Apple TV app's server, which advertises itself with Bonjour while the app is on screen */
interface LineServerBridge {
    /** Gives [listener] the connections phones make from now on, until [stop] */
    fun start(listener: LineServerBridgeListener)

    /** Stops taking connections */
    fun stop()
}

/** [LineServer] over a [LineServerBridge] */
class BridgedLineServer(private val bridge: LineServerBridge) : LineServer {
    override fun connections(): Flow<LineConnection> = callbackFlow {
        bridge.start(
            object : LineServerBridgeListener {
                override fun onConnection(line: LineBridge) {
                    trySend(BridgedLineConnection(line))
                }
            },
        )
        awaitClose { bridge.stop() }
    }
}

/** [LineConnection] over a [LineBridge] */
private class BridgedLineConnection(private val bridge: LineBridge) : LineConnection {
    // unlimited: a full buffer would drop commands
    override val lines: Flow<String> = callbackFlow {
        bridge.start(
            object : LineBridgeListener {
                override fun onLine(line: String) {
                    trySend(line)
                }

                override fun onClosed() {
                    channel.close()
                }
            },
        )
        awaitClose { bridge.close() }
    }.buffer(Channel.UNLIMITED)

    override suspend fun send(line: String): Boolean = bridge.send(line)

    override fun close() = bridge.close()
}
