package com.gbros.tabslite.testing

import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastConnection
import com.gbros.tabslite.data.cast.CastDevice
import com.gbros.tabslite.data.cast.CastProtocol
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.CastTvMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update

/**
 * A TV app on the other end of the Cast channel. [connect] succeeds at once with [tvName];
 * [sent] are the raw texts the phone sent, [commands] those decoded. Make the TV talk with
 * [tvSends] (or [tvSendsRaw] for text of another version), and drop the link with [tvDisconnects].
 */
class FakeCastTransport(private val tvName: String = "Living room TV") : CastTransport {
    private val _connection = MutableStateFlow<CastConnection>(CastConnection.Disconnected)
    override val connection: StateFlow<CastConnection> = _connection

    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    /** The TVs the picker lists; none unless a test adds some */
    val foundDevices = MutableStateFlow<List<CastDevice>>(emptyList())
    override val devices: StateFlow<List<CastDevice>> = foundDevices

    val sent = mutableListOf<String>()
    val commands: List<CastCommand> get() = sent.mapNotNull { CastProtocol.decodeCommand(it) }
    var connectedTo: String? = null
        private set

    /** Whether the SDK was started, which only Pro does */
    var started = false
        private set

    override fun start() {
        started = true
    }

    /** Make the next [connect] fail with [message] */
    var failNextConnectWith: String? = null

    /** Make the next [connect] stop at [CastConnection.Connecting], as while the TV app opens, until [tvAppOpens] */
    var holdNextConnect = false

    override suspend fun forget(deviceId: String) = foundDevices.update { devices -> devices.filter { it.id != deviceId } }

    override suspend fun connect(deviceId: String) {
        // a TV whose app only the user can open keeps the phone waiting, like holdNextConnect
        val needsOpening = foundDevices.value.any { it.id == deviceId && it.needsOpening }
        if (needsOpening) holdNextConnect = true
        _connection.value = CastConnection.Connecting(tvName, waitingForApp = needsOpening)
        val failure = failNextConnectWith
        failNextConnectWith = null
        if (holdNextConnect) {
            holdNextConnect = false
            connectedTo = deviceId
        } else if (failure != null) {
            _connection.value = CastConnection.Failed(failure)
        } else {
            connectedTo = deviceId
            _connection.value = CastConnection.Connected(tvName)
        }
    }

    /** The TV app opened, so a connection [holdNextConnect] held starts */
    fun tvAppOpens() {
        _connection.value = CastConnection.Connected(tvName)
    }

    override suspend fun send(message: String) {
        sent += message
    }

    /** Whether the phone closed the TV app when it last ended a session */
    var tvAppStopped = false
        private set

    override fun disconnect(stopTvApp: Boolean) {
        tvAppStopped = stopTvApp
        _connection.value = CastConnection.Disconnected
    }

    suspend fun tvSends(message: CastTvMessage) = _incoming.emit(CastProtocol.encode(message))

    suspend fun tvSendsRaw(text: String) = _incoming.emit(text)

    fun tvDisconnects() {
        _connection.value = CastConnection.Disconnected
    }

    /** The Wi-Fi goes away; get the session back with [linkReturns] */
    fun linkDrops() {
        _connection.value = CastConnection.Reconnecting(tvName)
    }

    fun linkReturns() {
        _connection.value = CastConnection.Connected(tvName)
    }
}
