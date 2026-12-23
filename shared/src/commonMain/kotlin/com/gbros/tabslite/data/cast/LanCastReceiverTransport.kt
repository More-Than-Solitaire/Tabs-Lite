package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Takes the connections phones make over the Wi-Fi, which needs the platform's sockets */
fun interface LineServer {
    /** The connections, as phones make them; listens for as long as it's collected */
    fun connections(): Flow<LineConnection>
}

/** The TV app's end of a [LanCastTransport] session, once a [CastReceiver] listens. One phone at a time; the latest to connect wins. */
class LanCastReceiverTransport(
    /** Takes the phones' connections */
    server: LineServer,
    scope: CoroutineScope,
    /** How often to send an empty line, in ms: a phone takes a TV that's silent for 12 seconds for gone */
    private val heartbeatMs: Long = 3_000,
) : CastReceiverTransport {
    /** Backs [incomingCommands] */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incomingCommands: Flow<String> = _incoming.asSharedFlow()

    /** Backs [senderConnected] */
    private val _senderConnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val senderConnected: Flow<Unit> = _senderConnected.asSharedFlow()

    /** The connection to the phone, or null while there's none */
    private val phone = MutableStateFlow<LineConnection?>(null)
    override val anySenderConnected: Flow<Boolean> = phone.map { it != null }.distinctUntilChanged()

    init {
        scope.launch {
            // a phone that opened the app connects while it starts and sends at once, which nobody would hear yet
            combine(_incoming.subscriptionCount, _senderConnected.subscriptionCount) { incoming, connected -> incoming > 0 && connected > 0 }.first { it }
            var last: Pair<LineConnection, Job>? = null
            server.connections().collect { line ->
                val replaced = last
                // at once, so the new phone never waits for the last one, which may be gone
                phone.value = line
                last = line to launch { serve(line) }
                if (replaced != null) launch { dismiss(replaced.first, replaced.second) }
            }
        }
    }

    /** Tells the phone on [line] that another one took over, or it would connect again and take the TV back, and ends [serving] it */
    private suspend fun dismiss(line: LineConnection, serving: Job) {
        if (!serving.isActive) return
        // the phone hangs up once it has read this; doing it here could lose the message
        withTimeoutOrNull(HANG_UP_TIMEOUT_MS) {
            line.send(CastProtocol.encode(CastTvMessage.Replaced))
            serving.join()
        }
        serving.cancel()
    }

    /** Passes on what the phone on [line] sends until it leaves; nothing once another one has connected */
    private suspend fun serve(line: LineConnection) {
        try {
            _senderConnected.emit(Unit)
            coroutineScope {
                val heartbeat = launch {
                    while (true) {
                        delay(heartbeatMs)
                        line.send("")
                    }
                }
                line.lines.collect { if (it.isNotBlank() && phone.value === line) _incoming.emit(it) }
                heartbeat.cancel()
            }
        } finally {
            phone.compareAndSet(line, null)
            line.close()
        }
    }

    override suspend fun send(message: String) {
        val line = phone.value ?: return
        if (!line.send(message)) AppLog.w(TAG, "Cast message not sent: the phone is gone")
    }

    private companion object {
        /** How long a phone that was replaced has to hang up, in ms, before its connection is closed */
        const val HANG_UP_TIMEOUT_MS = 2_000L
    }
}
