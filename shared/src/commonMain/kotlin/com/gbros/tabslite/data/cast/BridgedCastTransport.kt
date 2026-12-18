package com.gbros.tabslite.data.cast

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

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
}

/** For the iOS app (`ios/TabsLite/Platform/GoogleCast.swift`). The SDK's own button lists the TVs and starts the session. */
interface CastBridge {
    /** Report to [listener] from now on, for as long as the app runs */
    fun start(listener: CastBridgeListener)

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
            },
        )
    }

    /** The SDK's button connects, so there's nothing to do here */
    override suspend fun connect(deviceId: String) = Unit

    override suspend fun send(message: String) = bridge.send(message)

    override fun disconnect(stopTvApp: Boolean) = bridge.disconnect(stopTvApp)
}
