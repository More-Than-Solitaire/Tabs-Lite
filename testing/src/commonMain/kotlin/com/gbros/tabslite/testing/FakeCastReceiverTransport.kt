package com.gbros.tabslite.testing

import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastProtocol
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTvMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * A phone on the other end of the Cast channel, for the TV side. Make it talk with [phoneSends]
 * (or [phoneSendsRaw] for text of another version), and connect with [phoneConnects]; [sent] are
 * the raw texts the TV sent, [messages] those decoded.
 */
class FakeCastReceiverTransport : CastReceiverTransport {
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incomingCommands: Flow<String> = _incoming.asSharedFlow()

    private val _senderConnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val senderConnected: Flow<Unit> = _senderConnected.asSharedFlow()

    val sent = mutableListOf<String>()
    val messages: List<CastTvMessage> get() = sent.mapNotNull { CastProtocol.decodeTvMessage(it) }

    override suspend fun send(message: String) {
        sent += message
    }

    suspend fun phoneSends(command: CastCommand) = _incoming.emit(CastProtocol.encode(command))

    suspend fun phoneSendsRaw(text: String) = _incoming.emit(text)

    suspend fun phoneConnects() = _senderConnected.emit(Unit)
}
