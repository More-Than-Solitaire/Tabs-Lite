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
    /** A session with [tvName] is running, over [kind] */
    data class Connected(val tvName: String, val kind: CastDeviceKind = CastDeviceKind.GOOGLE_CAST) : CastConnection

    /** The link dropped (Wi-Fi went away), and the platform is trying to get it back */
    data class Reconnecting(val tvName: String) : CastConnection
    /** A session over [kind] failed to start or resume; [message] describes the error for logs, [reason] for the user */
    data class Failed(
        val message: String,
        val reason: CastFailure = CastFailure.OTHER,
        val kind: CastDeviceKind = CastDeviceKind.GOOGLE_CAST,
    ) : CastConnection
}

/** Why a session failed, for what the picker tells the user */
enum class CastFailure {
    /** No TV is showing the code typed (wrong, or it expired) */
    CODE_NOT_FOUND,

    /** The TV didn't answer in time */
    TIMED_OUT,

    /** Anything else */
    OTHER,
}

/** What kind of link a [CastDevice] needs, which decides the transport that connects to it */
enum class CastDeviceKind {
    /** A Google Cast device (Android TV, Google TV, Chromecast) */
    GOOGLE_CAST,

    /** A TV's web browser showing tabslite.com/tv/cast, reached with its code over WebRTC; never listed as a device */
    TV_BROWSER,

    /** A Fire TV with the Tabs Lite app, found and launched with DIAL and talked to over WebRTC */
    DIAL,

    /** A Roku with the Tabs Lite app, found and launched with DIAL and talked to over a plain connection */
    ROKU,
    ;

    /** The name metrics give it */
    val metricName: String get() = name.lowercase()
}

/** A TV the picker lists; [id] is what [CastTransport.connect] takes */
data class CastDevice(val id: String, val name: String, val kind: CastDeviceKind)

/**
 * Discovery may be the platform's (the Cast dialog on iOS), so a session can also start or end outside
 * [connect] and [disconnect]; [connection] says where it stands.
 */
interface CastTransport {
    /** False hides the feature */
    val available: Boolean get() = true

    /** Where the link to the TV stands */
    val connection: StateFlow<CastConnection>

    /** The TVs found on the network, for the picker; empty where the platform's own dialog lists them */
    val devices: StateFlow<List<CastDevice>> get() = NO_DEVICES

    /** Whether [connectWithCode] can connect to a TV browser showing a code */
    val connectsWithCode: Boolean get() = false

    /** Called once the user has Tabs Lite Pro, so nobody else pays for starting the Cast SDK. */
    fun start() = Unit

    /** Searches the network for TVs while [on] (the picker is open), which costs battery, so [devices] is current */
    fun discover(on: Boolean) = Unit

    /** Only while connected */
    val incoming: Flow<String>

    /** Also launches the TV app */
    suspend fun connect(deviceId: String)

    /** Connects to the TV page showing [code]; does nothing unless [connectsWithCode] */
    suspend fun connectWithCode(code: String) = Unit

    /** Sends [message] to the TV app */
    suspend fun send(message: String)

    /** [stopTvApp] false leaves the TV app to whoever is using the TV */
    fun disconnect(stopTvApp: Boolean = true)
}

/** No TVs found */
private val NO_DEVICES: StateFlow<List<CastDevice>> = MutableStateFlow(emptyList())

/** For builds without casting: never connects */
object NoCastTransport : CastTransport {
    override val available: Boolean = false
    override val connection: StateFlow<CastConnection> = MutableStateFlow(CastConnection.Disconnected)
    override val incoming: Flow<String> = emptyFlow()
    override suspend fun connect(deviceId: String) = Unit
    override suspend fun send(message: String) = Unit
    override fun disconnect(stopTvApp: Boolean) = Unit
}
