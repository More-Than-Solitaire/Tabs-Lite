package com.gbros.tabslite.data.cast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn

/**
 * Several kinds of casting behind one [CastTransport]: the picker lists every transport's devices, and the one picked (or
 * the code typed) decides which transport connects. Only one has a session at a time.
 */
class CompositeCastTransport(
    /** The kinds of casting, in the order their devices are listed */
    private val transports: List<CastTransport>,
    /** Where the combined flows are collected */
    scope: CoroutineScope,
) : CastTransport {
    override val available: Boolean get() = transports.any { it.available }

    /** The connection of whichever transport has a session; a running session outranks a failed start */
    override val connection: StateFlow<CastConnection> = combine(transports.map { it.connection }) { connections ->
        connections.maxByOrNull { rank(it) } ?: CastConnection.Disconnected
    }.stateIn(scope, SharingStarted.Eagerly, CastConnection.Disconnected)

    override val devices: StateFlow<List<CastDevice>> = combine(transports.map { it.devices }) { lists -> lists.flatMap { it } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val connectsWithCode: Boolean get() = transports.any { it.connectsWithCode }

    /** Only a connected transport sends anything */
    override val incoming: Flow<String> = transports.map { it.incoming }.merge()

    override fun start() = transports.forEach { it.start() }

    override fun discover(on: Boolean) = transports.forEach { it.discover(on) }

    /** A device no transport lists (gone from the list a moment ago) goes to the first, which looks it up itself */
    override suspend fun connect(deviceId: String) {
        val transport = transports.firstOrNull { t -> t.devices.value.any { it.id == deviceId } } ?: transports.firstOrNull() ?: return
        endOthers(transport)
        transport.connect(deviceId)
    }

    override suspend fun connectWithCode(code: String) {
        val transport = transports.firstOrNull { it.connectsWithCode } ?: return
        endOthers(transport)
        transport.connectWithCode(code)
    }

    override suspend fun forget(deviceId: String) = transports.forEach { it.forget(deviceId) }

    override suspend fun send(message: String) {
        transports.firstOrNull { it.connection.value is CastConnection.Connected }?.send(message)
    }

    override fun disconnect(stopTvApp: Boolean) {
        transports.filter { it.connection.value != CastConnection.Disconnected }.forEach { it.disconnect(stopTvApp) }
    }

    /** Ends the sessions of every transport but [keep], so only one casts, and so an older failure isn't shown after this one */
    private fun endOthers(keep: CastTransport) {
        transports.filter { it !== keep && it.connection.value != CastConnection.Disconnected }.forEach { it.disconnect() }
    }

    private companion object {
        /** Which connection [connection] shows when transports disagree: the higher, the more it says */
        fun rank(connection: CastConnection): Int = when (connection) {
            is CastConnection.Connected -> 4
            is CastConnection.Reconnecting -> 3
            is CastConnection.Connecting -> 2
            is CastConnection.Failed -> 1
            CastConnection.Disconnected -> 0
        }
    }
}
