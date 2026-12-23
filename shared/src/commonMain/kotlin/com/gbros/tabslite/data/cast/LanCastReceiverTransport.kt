package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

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

    /** Backs [anySenderConnected] */
    private val _anySenderConnected = MutableStateFlow(false)
    override val anySenderConnected: Flow<Boolean> = _anySenderConnected.asStateFlow()

    /** The connection to the phone, or null while there's none */
    @Volatile private var phone: LineConnection? = null

    init {
        scope.launch {
            // a phone that opened the app connects while it starts and sends at once, which nobody would hear yet
            combine(_incoming.subscriptionCount, _senderConnected.subscriptionCount) { incoming, connected -> incoming > 0 && connected > 0 }.first { it }
            server.connections().collectLatest { serve(it) }
        }
    }

    /** Passes on what the phone on [line] sends until it leaves or another one connects */
    private suspend fun serve(line: LineConnection) {
        try {
            phone = line
            _anySenderConnected.value = true
            _senderConnected.emit(Unit)
            coroutineScope {
                val heartbeat = launch {
                    while (true) {
                        delay(heartbeatMs)
                        line.send("")
                    }
                }
                line.lines.collect { if (it.isNotBlank()) _incoming.emit(it) }
                heartbeat.cancel()
            }
        } finally {
            phone = null
            _anySenderConnected.value = false
            line.close()
        }
    }

    override suspend fun send(message: String) {
        val line = phone ?: return
        if (!line.send(message)) AppLog.w(TAG, "Cast message not sent: the phone is gone")
    }
}
