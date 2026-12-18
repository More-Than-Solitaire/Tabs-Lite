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

    /** The link dropped, and the SDK is trying to get it back */
    fun onReconnecting(tvName: String)

    fun onFailed(message: String)

    fun onDisconnected()

    /** Text from the TV, on [CastProtocol.NAMESPACE] */
    fun onMessage(text: String)
}

/**
 * Google Cast through the platform's SDK, for the iOS app (`ios/TabsLite/Platform/GoogleCast.swift`).
 * The SDK's own button lists the TVs and starts the session.
 */
interface CastBridge {
    /** Report to [listener] from now on, for as long as the app runs */
    fun start(listener: CastBridgeListener)

    /** Send [message] to the TV on [CastProtocol.NAMESPACE] */
    fun send(message: String)

    /** End the session, and close the TV app if [stopTvApp] */
    fun disconnect(stopTvApp: Boolean)
}

/**
 * [CastTransport] over a [CastBridge], as Android's `GoogleCastTransport` is over the Android SDK
 */
class BridgedCastTransport(private val bridge: CastBridge) : CastTransport {
    private val _connection = MutableStateFlow<CastConnection>(CastConnection.Disconnected)
    override val connection: StateFlow<CastConnection> = _connection.asStateFlow()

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
