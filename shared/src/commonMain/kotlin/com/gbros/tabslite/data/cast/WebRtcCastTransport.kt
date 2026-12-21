package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.Volatile

/**
 * Casts to a TV browser showing tabslite.com/tv/cast, over a WebRTC data channel set up through [signaling] with the code
 * the TV shows. The TV page stays open after a session, so [disconnect] has no TV app to stop.
 */
class WebRtcCastTransport(
    /** Hands the offer to the TV and brings back its answer */
    private val signaling: CastSignaling,
    /** Makes the peer connections */
    private val peers: PeerChannelFactory,
    /** Where connecting and the channel's flows run */
    private val scope: CoroutineScope,
    /** How long the TV has to answer, and then to open the channel, in ms */
    private val timeoutMs: Long = 30_000,
) : CastTransport {
    /** Backs [connection] */
    private val _connection = MutableStateFlow<CastConnection>(CastConnection.Disconnected)
    override val connection: StateFlow<CastConnection> = _connection.asStateFlow()

    /** Backs [incoming] */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    override val connectsWithCode: Boolean = true

    /** The channel of the session, or null if there's none */
    @Volatile private var channel: PeerChannel? = null

    /** Connecting, then following the channel, for the session */
    @Volatile private var session: Job? = null

    /** Devices are listed by other transports; this one only connects with a code */
    override suspend fun connect(deviceId: String) = Unit

    override suspend fun connectWithCode(code: String) {
        end()
        val normalized = CastCode.normalize(code)
        if (normalized == null) {
            _connection.value = CastConnection.Failed("Not a code", CastFailure.CODE_NOT_FOUND, CastDeviceKind.TV_BROWSER)
            return
        }
        _connection.value = CastConnection.Connecting(TV_NAME)
        val peer = peers.create()
        channel = peer
        session = scope.launch {
            try {
                val offer = peer.createOffer()
                val answer = withTimeout(timeoutMs) { signaling.exchange(normalized, SessionDescription("offer", offer).encode()) }
                val description = SessionDescription.decode(answer)?.takeIf { it.type == "answer" }
                    ?: throw IllegalStateException("The TV's answer isn't a session description")
                peer.acceptAnswer(description.sdp)
                val opened = withTimeout(timeoutMs) { peer.state.first { it == PeerChannelState.OPEN || it == PeerChannelState.CLOSED } }
                if (opened == PeerChannelState.CLOSED) {
                    fail(peer, "The connection to the TV failed", CastFailure.OTHER)
                    return@launch
                }
                launch { peer.incoming.collect { _incoming.emit(it) } }
                follow(peer)
            } catch (ex: CastCodeNotFoundException) {
                AppLog.w(TAG, "No TV shows the code typed", ex)
                fail(peer, "No TV shows the code", CastFailure.CODE_NOT_FOUND)
            } catch (ex: TimeoutCancellationException) {
                AppLog.w(TAG, "The TV didn't answer in time", ex)
                fail(peer, "The TV didn't answer", CastFailure.TIMED_OUT)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (!ErrorReports.isExpected(ex)) ErrorReports.unexpected(TAG, "Couldn't connect to the TV page", ex, what = "cast.web_connect")
                fail(peer, ex.message ?: "Couldn't connect", CastFailure.OTHER)
            }
        }
    }

    /** Mirrors [peer]'s state into [connection] until it closes */
    private suspend fun follow(peer: PeerChannel) {
        peer.state.collect {
            if (channel !== peer) return@collect
            when (it) {
                PeerChannelState.OPEN -> _connection.value = CastConnection.Connected(TV_NAME, CastDeviceKind.TV_BROWSER)
                PeerChannelState.INTERRUPTED -> _connection.value = CastConnection.Reconnecting(TV_NAME)
                PeerChannelState.CLOSED -> {
                    channel = null
                    _connection.value = CastConnection.Disconnected
                    session?.cancel()
                }
                PeerChannelState.CONNECTING -> Unit
            }
        }
    }

    /** Closes [peer] and makes the connection Failed, unless a newer session replaced it */
    private fun fail(peer: PeerChannel, message: String, reason: CastFailure) {
        peer.close()
        if (channel !== peer) return
        channel = null
        _connection.value = CastConnection.Failed(message, reason, CastDeviceKind.TV_BROWSER)
    }

    /** Ends the current session, if there's one, without changing [connection] */
    private fun end() {
        val peer = channel
        channel = null
        session?.cancel()
        session = null
        peer?.close()
    }

    override suspend fun send(message: String) {
        val peer = channel ?: return
        if (!peer.send(message)) AppLog.w(TAG, "Cast message not sent: the channel isn't open")
    }

    override fun disconnect(stopTvApp: Boolean) {
        end()
        _connection.value = CastConnection.Disconnected
    }

    private companion object {
        /** What a TV browser is called; the page has no name of its own to give */
        const val TV_NAME = "TV"
    }
}
