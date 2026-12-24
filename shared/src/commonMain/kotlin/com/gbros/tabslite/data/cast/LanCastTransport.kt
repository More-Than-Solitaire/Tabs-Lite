package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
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
 * Casts to a TV app on the same Wi-Fi (Roku, Fire TV, Apple TV): the app takes a plain connection, on which each message is a line, once
 * [tvs] has found it and it's open. Anyone on the network could do the same, as with Google Cast, and what's sent isn't encrypted.
 */
class LanCastTransport(
    /** Finds the TVs, and opens the app where that can be done from here */
    private val tvs: LanTvs,
    /** Opens the connection to the app */
    private val connector: LineConnector,
    /** Where connecting and the connection's flows run */
    private val scope: CoroutineScope,
    /** How long to try to get a dropped connection back, in ms */
    private val reconnectTimeoutMs: Long = 15_000,
) : CastTransport {
    /** Backs [connection] */
    private val _connection = MutableStateFlow<CastConnection>(CastConnection.Disconnected)
    override val connection: StateFlow<CastConnection> = _connection.asStateFlow()

    /** Backs [incoming] */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    override val devices: StateFlow<List<CastDevice>> get() = tvs.devices

    override fun discover(on: Boolean) = tvs.discover(on)

    override suspend fun forget(deviceId: String) = tvs.forget(deviceId)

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
            _connection.value = CastConnection.Failed("TV not found", kind = tvs.kind)
            return
        }
        _connection.value = CastConnection.Connecting(device.name)
        // started once it's in session, which publish() checks
        val job = scope.launch(start = CoroutineStart.LAZY) {
            var opened: LineConnection? = null
            try {
                // already open, perhaps from the TV's own remote: launching it again could restart it
                opened = connectOnce(deviceId) ?: connectWithin(deviceId, tvs.findTimeoutMs)
                if (opened == null) {
                    if (tvs.open(deviceId)) launchedOn = deviceId else publish(CastConnection.Connecting(device.name, waitingForApp = true))
                    opened = connectWithin(deviceId, tvs.openTimeoutMs)
                }
                if (opened == null) {
                    fail("The app didn't open on the TV", CastFailure.TIMED_OUT)
                    return@launch
                }
                tvs.connected(device)
                follow(device, opened)
            } catch (ex: DialException) {
                AppLog.w(TAG, "The TV didn't launch the app", ex)
                fail(ex.message ?: "The TV didn't launch the app", CastFailure.OTHER)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (!ErrorReports.isExpected(ex)) ErrorReports.unexpected(TAG, "Couldn't connect to the TV", ex, what = "cast.lan_connect")
                fail(ex.message ?: "Couldn't connect", CastFailure.OTHER)
            } finally {
                // a session cancelled before it followed the connection
                opened?.close()
            }
        }
        session = job
        job.start()
    }

    /** Sets [connection] to [value] from the session's own job, unless that session has ended; returns whether it hasn't */
    private suspend fun publish(value: CastConnection): Boolean {
        val job = currentCoroutineContext().job
        // checked inside the update, which runs again if a session ending changed the connection meanwhile
        _connection.update { if (session === job) value else it }
        return session === job
    }

    /** Passes on what the TV sends until the session ends or another phone takes over, getting the connection back when it drops */
    private suspend fun follow(device: CastDevice, first: LineConnection) {
        var current: LineConnection? = first
        while (current != null) {
            var replaced = false
            try {
                line = current
                if (!publish(CastConnection.Connected(device.name, device.kind))) return
                // the TV sends empty lines to say it's still there
                current.lines.takeWhile { !isReplaced(it).also { ends -> replaced = ends } }.collect { if (it.isNotBlank()) _incoming.emit(it) }
            } finally {
                if (line === current) line = null
                current.close()
            }
            // connecting again would take the TV back from the other phone, which would do the same
            if (replaced) break
            if (!publish(CastConnection.Reconnecting(device.name))) return
            current = connectWithin(device.id, reconnectTimeoutMs)
        }
        if (publish(CastConnection.Disconnected)) launchedOn = null
    }

    /** Whether [line] says that another phone took over */
    private fun isReplaced(line: String): Boolean =
        // most lines are the TV's state, which needn't be read twice
        "Replaced" in line && CastProtocol.decodeTvMessage(line) == CastTvMessage.Replaced

    /** A connection to the app on [deviceId], or null if it isn't open or found */
    private suspend fun connectOnce(deviceId: String): LineConnection? = tvs.address(deviceId)?.let { connector.connect(it.host, it.port) }

    /** Tries to connect to the app on [deviceId] until it answers; null after [timeoutMs] */
    private suspend fun connectWithin(deviceId: String, timeoutMs: Long): LineConnection? = tvs.whileSearching {
        withTimeoutOrNull(timeoutMs) {
            var opened = connectOnce(deviceId)
            while (opened == null) {
                delay(RETRY_MS)
                opened = connectOnce(deviceId)
            }
            opened
        }
    }

    /** Makes the connection Failed because of [message], after a session that didn't start */
    private suspend fun fail(message: String, reason: CastFailure) {
        if (publish(CastConnection.Failed(message, reason, tvs.kind))) launchedOn = null
    }

    /** Ends the current session, if there's one, without changing [connection] */
    private fun end() {
        val ending = session
        // before cancelling, so nothing the session still does shows
        session = null
        ending?.cancel()
        line?.close()
        line = null
        launchedOn = null
    }

    override suspend fun send(message: String) {
        val current = line ?: return
        if (!current.send(escapeNonAscii(message))) AppLog.w(TAG, "Cast message not sent: the connection is gone")
    }

    override fun disconnect(stopTvApp: Boolean) {
        launchedOn?.takeIf { stopTvApp }?.let { tv -> scope.launch { tvs.close(tv) } }
        end()
        _connection.value = CastConnection.Disconnected
    }

    companion object {
        /** How long to wait before trying to connect again, in ms */
        private const val RETRY_MS = 500L

        /** [json] with every letter outside ASCII written as an escape, as a Roku could cut one in half between two packets */
        internal fun escapeNonAscii(json: String): String = buildString(json.length) {
            for (c in json) if (c.code < 0x80) append(c) else append("\\u").append(c.code.toString(16).padStart(4, '0'))
        }
    }
}
