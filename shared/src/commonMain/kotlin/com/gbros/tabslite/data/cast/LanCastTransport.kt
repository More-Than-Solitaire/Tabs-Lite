package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile

/** A connection to a device on the network that sends lines of text both ways */
interface LineConnection {
    /** The lines the other side sends, without their line breaks; ends when the connection does, and never throws. Collected once. */
    val lines: Flow<String>

    /** Sends [line], which has no line breaks; false if the connection is gone */
    suspend fun send(line: String): Boolean

    /** Ends the connection */
    fun close()
}

/** Opens connections over the Wi-Fi, which needs the platform's sockets */
fun interface LineConnector {
    /** A connection to [port] on [host], or null if nothing answers there */
    suspend fun connect(host: String, port: Int): LineConnection?
}

/**
 * Casts to the Tabs Lite app on a Roku, which has no WebRTC: [tvs] finds the Roku and launches the app with DIAL, and the
 * app then takes a plain connection on [PORT], on which each message is a line. Anyone on the network could do the same, as
 * with Google Cast, and what's sent isn't encrypted.
 */
class LanCastTransport(
    /** Finds the TVs, shared with [WebRtcCastTransport], which does the searching */
    private val tvs: DialTvs,
    /** Opens the connection to the app */
    private val connector: LineConnector,
    /** Where connecting and the connection's flows run */
    private val scope: CoroutineScope,
    /** How long the TV has to start the app, in ms */
    private val launchTimeoutMs: Long = 45_000,
    /** How long to try to get a dropped connection back, in ms */
    private val reconnectTimeoutMs: Long = 15_000,
) : CastTransport {
    /** Backs [connection] */
    private val _connection = MutableStateFlow<CastConnection>(CastConnection.Disconnected)
    override val connection: StateFlow<CastConnection> = _connection.asStateFlow()

    /** Backs [incoming] */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    override val devices: StateFlow<List<CastDevice>> = tvs.devices
        .map { found -> found.filter { it.kind == CastDeviceKind.ROKU } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The session's connection, or null while there's none */
    @Volatile private var line: LineConnection? = null

    /** Connecting, then following the connection, for the session */
    @Volatile private var session: Job? = null

    /** The TV the session is with, if it launched the app there, so ending the session closes it */
    @Volatile private var launchedOn: String? = null

    override suspend fun connect(deviceId: String) {
        end()
        val device = devices.value.firstOrNull { it.id == deviceId }
        if (device == null) {
            _connection.value = CastConnection.Failed("TV not found", kind = CastDeviceKind.ROKU)
            return
        }
        _connection.value = CastConnection.Connecting(device.name)
        val host = Url(deviceId).host
        session = scope.launch {
            try {
                // already open, perhaps from the TV's own remote: launching it again could restart it
                var opened = connector.connect(host, PORT)
                if (opened == null) {
                    tvs.launch(deviceId, LAUNCH_PAYLOAD)
                    launchedOn = deviceId
                    opened = connectWithin(host, launchTimeoutMs)
                }
                if (opened == null) {
                    fail("The TV didn't start the app", CastFailure.TIMED_OUT)
                    return@launch
                }
                follow(device.name, host, opened)
            } catch (ex: DialException) {
                AppLog.w(TAG, "The TV didn't launch the app", ex)
                fail(ex.message ?: "The TV didn't launch the app", CastFailure.OTHER)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (!ErrorReports.isExpected(ex)) ErrorReports.unexpected(TAG, "Couldn't connect to the TV", ex, what = "cast.lan_connect")
                fail(ex.message ?: "Couldn't connect", CastFailure.OTHER)
            }
        }
    }

    /** Passes on what the TV sends until the session ends, getting the connection back when it drops */
    private suspend fun follow(name: String, host: String, first: LineConnection) {
        var current: LineConnection? = first
        while (current != null) {
            line = current
            _connection.value = CastConnection.Connected(name, CastDeviceKind.ROKU)
            // the TV sends empty lines to say it's still there
            current.lines.collect { if (it.isNotBlank()) _incoming.emit(it) }
            line = null
            current.close()
            _connection.value = CastConnection.Reconnecting(name)
            current = connectWithin(host, reconnectTimeoutMs)
        }
        launchedOn = null
        _connection.value = CastConnection.Disconnected
    }

    /** Tries to connect to [host] until it answers; null after [timeoutMs] */
    private suspend fun connectWithin(host: String, timeoutMs: Long): LineConnection? = withTimeoutOrNull(timeoutMs) {
        var opened = connector.connect(host, PORT)
        while (opened == null) {
            delay(RETRY_MS)
            opened = connector.connect(host, PORT)
        }
        opened
    }

    /** Makes the connection Failed because of [message], after a session that didn't start */
    private fun fail(message: String, reason: CastFailure) {
        launchedOn = null
        _connection.value = CastConnection.Failed(message, reason, CastDeviceKind.ROKU)
    }

    /** Ends the current session, if there's one, without changing [connection] */
    private fun end() {
        session?.cancel()
        session = null
        line?.close()
        line = null
        launchedOn = null
    }

    override suspend fun send(message: String) {
        val current = line ?: return
        if (!current.send(escapeNonAscii(message))) AppLog.w(TAG, "Cast message not sent: the connection is gone")
    }

    override fun disconnect(stopTvApp: Boolean) {
        launchedOn?.takeIf { stopTvApp }?.let { tv -> scope.launch { tvs.stop(tv) } }
        end()
        _connection.value = CastConnection.Disconnected
    }

    companion object {
        /** The port the Roku app takes connections on (`CastPort` in `roku/src/source/lib/Cast.brs`) */
        const val PORT = 8791

        /** What the app is launched with; it takes phones however it was started, so this only says why */
        internal const val LAUNCH_PAYLOAD = "source=cast"

        /** How long to wait before trying to connect again, in ms */
        private const val RETRY_MS = 500L

        /** [json] with every letter outside ASCII written as an escape, as a Roku could cut one in half between two packets */
        internal fun escapeNonAscii(json: String): String = buildString(json.length) {
            for (c in json) if (c.code < 0x80) append(c) else append("\\u").append(c.code.toString(16).padStart(4, '0'))
        }
    }
}
