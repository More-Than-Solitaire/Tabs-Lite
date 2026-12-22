package com.gbros.tabslite.data.cast

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What happens to the platform's Cast session, for [BridgedCastTransport] */
interface CastBridgeListener {
    /** A session with [tvName] is starting */
    fun onConnecting(tvName: String)

    /** A session started, or one whose link dropped has it back */
    fun onConnected(tvName: String)

    /** The session with [tvName] was suspended and may come back */
    fun onReconnecting(tvName: String)

    /** A session failed to start; [message] describes the error */
    fun onFailed(message: String)

    /** The session ended */
    fun onDisconnected()

    /** On [CastProtocol.NAMESPACE] */
    fun onMessage(text: String)

    /** The TVs found are now [devices], all of them */
    fun onDevices(devices: List<CastDevice>)
}

/** The Cast SDK of the iOS app (`ios/TabsLite/Platform/GoogleCast.swift`) */
interface CastBridge {
    /** Report to [listener] from now on, for as long as the app runs */
    fun start(listener: CastBridgeListener)

    /** Searches the Wi-Fi for TVs while [on]; the first time, iOS asks the user for access to the local network */
    fun discover(on: Boolean)

    /** Starts a session with the TV [deviceId], ending any other; one that can't start is reported as failed */
    fun connect(deviceId: String)

    /** On [CastProtocol.NAMESPACE] */
    fun send(message: String)

    /** Ends the session, and closes the TV app if [stopTvApp] */
    fun disconnect(stopTvApp: Boolean)
}

/** [CastTransport] over a [CastBridge] */
class BridgedCastTransport(private val bridge: CastBridge) : CastTransport {
    /** Backs [connection], set from the bridge's listener */
    private val _connection = MutableStateFlow<CastConnection>(CastConnection.Disconnected)
    override val connection: StateFlow<CastConnection> = _connection.asStateFlow()

    /** Backs [incoming] */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    /** Backs [devices] */
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    override val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    init {
        bridge.start(
            object : CastBridgeListener {
                override fun onConnecting(tvName: String) {
                    _connection.value = CastConnection.Connecting(tvName)
                }

                override fun onConnected(tvName: String) {
                    _connection.value = CastConnection.Connected(tvName)
                }

                override fun onReconnecting(tvName: String) {
                    _connection.value = CastConnection.Reconnecting(tvName)
                }

                override fun onFailed(message: String) {
                    _connection.value = CastConnection.Failed(message)
                }

                override fun onDisconnected() {
                    _connection.value = CastConnection.Disconnected
                }

                override fun onMessage(text: String) {
                    _incoming.tryEmit(text)
                }

                override fun onDevices(devices: List<CastDevice>) {
                    _devices.value = devices
                }
            },
        )
    }

    override fun discover(on: Boolean) = bridge.discover(on)

    override suspend fun connect(deviceId: String) {
        // the SDK only says it's starting a moment later
        devices.value.firstOrNull { it.id == deviceId }?.let { _connection.value = CastConnection.Connecting(it.name) }
        bridge.connect(deviceId)
    }

    override suspend fun send(message: String) = bridge.send(message)

    override fun disconnect(stopTvApp: Boolean) {
        bridge.disconnect(stopTvApp)
        // a start that failed, or never got as far as a session, has none to end, and would show again after another transport's session
        _connection.update { if (it is CastConnection.Failed || it is CastConnection.Connecting) CastConnection.Disconnected else it }
    }
}
