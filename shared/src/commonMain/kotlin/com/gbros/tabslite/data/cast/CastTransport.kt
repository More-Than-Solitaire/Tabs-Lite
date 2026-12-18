package com.gbros.tabslite.data.cast

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Where the link to the TV stands, as the platform's transport sees it */
sealed interface CastConnection {
    data object Disconnected : CastConnection
    /** A session is starting: the TV app is being launched on [tvName], which can take a few seconds */
    data class Connecting(val tvName: String) : CastConnection
    data class Connected(val tvName: String) : CastConnection

    /** The link to the TV dropped (Wi-Fi went away), and the platform is trying to get it back */
    data class Reconnecting(val tvName: String) : CastConnection
    data class Failed(val message: String) : CastConnection
}

/**
 * The channel to a TV app: Google Cast Connect on the full edition (`app/src/full`), nothing in the
 * foss edition. It carries the JSON of [CastProtocol] as text, and knows nothing about it.
 * Discovery is the platform's (the Cast dialog), so a session can also start or end outside
 * [connect] and [disconnect]; [connection] says where it stands.
 */
interface CastTransport {
    /** Whether this device can cast at all (the Cast SDK works here); false hides the feature */
    val available: Boolean get() = true

    val connection: StateFlow<CastConnection>

    /**
     * Start looking for TVs, and pick up a session that outlived the app's process. Called once the user
     * has Tabs Lite Pro, so nobody else pays for starting the Cast SDK.
     */
    fun start() = Unit

    /** Text the TV sent; only while connected */
    val incoming: Flow<String>

    /** Start a session with the TV [deviceId], and launch the TV app on it */
    suspend fun connect(deviceId: String)

    suspend fun send(message: String)

    /**
     * End the session
     *
     * @param stopTvApp Whether to close the TV app too; false to leave it to whoever is using the TV
     */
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
