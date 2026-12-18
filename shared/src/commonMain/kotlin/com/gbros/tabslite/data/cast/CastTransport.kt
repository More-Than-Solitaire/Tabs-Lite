package com.gbros.tabslite.data.cast

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Where the link to the TV stands, as the platform's transport sees it */
sealed interface CastConnection {
    /** No session */
    data object Disconnected : CastConnection
    /** The TV app is being launched, which can take a few seconds */
    data class Connecting(val tvName: String) : CastConnection
    /** A session with [tvName] is running */
    data class Connected(val tvName: String) : CastConnection

    /** The link dropped (Wi-Fi went away), and the platform is trying to get it back */
    data class Reconnecting(val tvName: String) : CastConnection
    /** A session failed to start or resume; [message] describes the error */
    data class Failed(val message: String) : CastConnection
}

/**
 * Discovery is the platform's (the Cast dialog), so a session can also start or end outside
 * [connect] and [disconnect]; [connection] says where it stands.
 */
interface CastTransport {
    /** False hides the feature */
    val available: Boolean get() = true

    /** Where the link to the TV stands */
    val connection: StateFlow<CastConnection>

    /** Called once the user has Tabs Lite Pro, so nobody else pays for starting the Cast SDK. */
    fun start() = Unit

    /** Only while connected */
    val incoming: Flow<String>

    /** Also launches the TV app */
    suspend fun connect(deviceId: String)

    /** Sends [message] to the TV app */
    suspend fun send(message: String)

    /** [stopTvApp] false leaves the TV app to whoever is using the TV */
    fun disconnect(stopTvApp: Boolean = true)
}

/** For builds without casting: never connects */
object NoCastTransport : CastTransport {
    override val available: Boolean = false
    override val connection: StateFlow<CastConnection> = MutableStateFlow(CastConnection.Disconnected)
    override val incoming: Flow<String> = emptyFlow()
    override suspend fun connect(deviceId: String) = Unit
    override suspend fun send(message: String) = Unit
    override fun disconnect(stopTvApp: Boolean) = Unit
}
