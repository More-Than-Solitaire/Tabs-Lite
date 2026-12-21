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
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.Volatile

/**
 * The TV app's end of a WebRTC session with the phone that launched it over DIAL ([WebRtcCastTransport]): it answers the
 * phone's offer, and the phone opens the data channel. One phone at a time; the latest to launch the app wins.
 */
class WebRtcCastReceiverTransport(
    /** Reads the phone's offer and gives it the answer */
    private val signaling: CastAnswerSignaling,
    /** Makes the peer connections */
    private val peers: PeerChannelFactory,
    /** Where answering and the channel's flows run */
    private val scope: CoroutineScope,
    /** How long signaling, and then opening the channel, may take, in ms */
    private val timeoutMs: Long = 30_000,
) : CastReceiverTransport {
    /** The phone's messages, as they arrive */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incomingCommands: Flow<String> = _incoming.asSharedFlow()

    /** Emits each time a phone connects */
    private val _senderConnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val senderConnected: Flow<Unit> = _senderConnected.asSharedFlow()

    /** Backs [anySenderConnected] */
    private val _anySenderConnected = MutableStateFlow(false)
    override val anySenderConnected: Flow<Boolean> = _anySenderConnected.asStateFlow()

    /** The channel to the phone, or null if there's none */
    @Volatile private var channel: PeerChannel? = null

    /** Answering, then following the channel, for the session */
    @Volatile private var session: Job? = null

    /** [payload] is the ID the phone's offer is stored under; anything else is ignored */
    override fun launchedWith(payload: String) {
        if (!CastLaunchId.isValid(payload)) {
            AppLog.w(TAG, "The app was launched with something that isn't an offer's ID")
            return
        }
        close()
        val peer = peers.create()
        channel = peer
        session = scope.launch {
            try {
                withTimeout(timeoutMs) {
                    val offer = SessionDescription.decode(signaling.offer(payload))?.takeIf { it.type == "offer" }
                        ?: throw IllegalStateException("The phone's offer isn't a session description")
                    signaling.answer(payload, SessionDescription("answer", peer.answer(offer.sdp)).encode())
                }
                // before the channel opens: the phone may send at once
                launch { peer.incoming.collect { _incoming.emit(it) } }
                val opened = withTimeout(timeoutMs) { peer.state.first { it == PeerChannelState.OPEN || it == PeerChannelState.CLOSED } }
                if (opened == PeerChannelState.OPEN) {
                    _anySenderConnected.value = true
                    _senderConnected.emit(Unit)
                    peer.state.first { it == PeerChannelState.CLOSED }
                }
                forget(peer)
            } catch (ex: CastCodeNotFoundException) {
                AppLog.w(TAG, "The phone's offer is gone", ex)
                forget(peer)
            } catch (ex: TimeoutCancellationException) {
                AppLog.w(TAG, "The phone didn't connect in time", ex)
                forget(peer)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't answer the phone", ex, what = "cast.dial_answer")
                forget(peer)
            }
        }
    }

    /** Closes [peer] and ends its session, unless a newer one replaced it */
    private fun forget(peer: PeerChannel) {
        peer.close()
        if (channel !== peer) return
        channel = null
        _anySenderConnected.value = false
        session?.cancel()
    }

    /** Ends the session, if there's one: the app left the screen, or another phone launched it */
    fun close() {
        val peer = channel
        channel = null
        session?.cancel()
        session = null
        _anySenderConnected.value = false
        peer?.close()
    }

    override suspend fun send(message: String) {
        channel?.send(message)
    }
}
