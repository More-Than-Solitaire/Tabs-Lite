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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.Volatile

/** What [WebRtcCastTransport] needs to cast to the TV app on Fire TVs */
class DialSessions(
    /** Finds the TVs and launches the app on them */
    val tvs: DialTvs,
    /** Hands the offer to the launched app and brings back its answer */
    val signaling: CastLaunchSignaling,
    /** How long the TV has to launch the app and answer, in ms; a cold start on a Fire TV Stick takes a while */
    val timeoutMs: Long = 60_000,
)

/**
 * Casts over a WebRTC data channel to a TV browser showing tabslite.com/tv/cast, set up through [signaling] with the code
 * the TV shows, or to the TV app on a Fire TV, which [dial] finds and launches. A TV page stays open after a session, so
 * [disconnect] only has a TV app to stop.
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
    /** Finds and launches the TV app, or null to only connect with codes */
    private val dial: DialSessions? = null,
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

    override val devices: StateFlow<List<CastDevice>> = dial?.tvs?.devices
        ?.map { found -> found.filter { it.kind == CastDeviceKind.DIAL } }
        ?.stateIn(scope, SharingStarted.Eagerly, emptyList())
        ?: MutableStateFlow(emptyList())

    override fun discover(on: Boolean) {
        dial?.tvs?.discover(on)
    }

    /** The TV whose app the session launched, or null if it's with a TV page or there's none */
    @Volatile private var launchedOn: String? = null

    override suspend fun connect(deviceId: String) {
        val dial = dial
        val device = devices.value.firstOrNull { it.id == deviceId }
        if (dial == null || device == null) {
            _connection.value = CastConnection.Failed("TV not found", kind = CastDeviceKind.DIAL)
            return
        }
        start(Tv(device.name, CastDeviceKind.DIAL), dial.timeoutMs) { offer ->
            dial.signaling.offer(offer) { launchId ->
                dial.tvs.launch(deviceId, launchId)
                launchedOn = deviceId
            }
        }
    }

    override suspend fun connectWithCode(code: String) {
        end()
        val normalized = CastCode.normalize(code)
        if (normalized == null) {
            _connection.value = CastConnection.Failed("Not a code", CastFailure.CODE_NOT_FOUND, CastDeviceKind.TV_BROWSER)
            return
        }
        start(TV_PAGE, timeoutMs) { offer -> signaling.exchange(normalized, offer) }
    }

    /** Starts a session with [tv], which gets the offer and gives its answer through [exchange] within [answerTimeoutMs] */
    private fun start(tv: Tv, answerTimeoutMs: Long, exchange: suspend (offer: String) -> String) {
        end()
        _connection.value = CastConnection.Connecting(tv.name)
        val peer = peers.create()
        channel = peer
        session = scope.launch {
            try {
                val offer = peer.createOffer()
                val answer = withTimeout(answerTimeoutMs) { exchange(SessionDescription("offer", offer).encode()) }
                val description = SessionDescription.decode(answer)?.takeIf { it.type == "answer" }
                    ?: throw IllegalStateException("The TV's answer isn't a session description")
                peer.acceptAnswer(description.sdp)
                val opened = withTimeout(timeoutMs) { peer.state.first { it == PeerChannelState.OPEN || it == PeerChannelState.CLOSED } }
                if (opened == PeerChannelState.CLOSED) {
                    fail(tv, peer, "The connection to the TV failed", CastFailure.OTHER)
                    return@launch
                }
                launch { peer.incoming.collect { _incoming.emit(it) } }
                follow(tv, peer)
            } catch (ex: CastCodeNotFoundException) {
                AppLog.w(TAG, "The TV's code or offer is gone", ex)
                fail(tv, peer, "No TV shows the code", CastFailure.CODE_NOT_FOUND)
            } catch (ex: TimeoutCancellationException) {
                AppLog.w(TAG, "The TV didn't answer in time", ex)
                fail(tv, peer, "The TV didn't answer", CastFailure.TIMED_OUT)
            } catch (ex: DialException) {
                AppLog.w(TAG, "The TV didn't launch the app", ex)
                fail(tv, peer, ex.message ?: "The TV didn't launch the app", CastFailure.OTHER)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (!ErrorReports.isExpected(ex)) ErrorReports.unexpected(TAG, "Couldn't connect to the TV", ex, what = if (tv.kind == CastDeviceKind.DIAL) "cast.dial_connect" else "cast.web_connect")
                fail(tv, peer, ex.message ?: "Couldn't connect", CastFailure.OTHER)
            }
        }
    }

    /** Mirrors the state of [peer], [tv]'s, into [connection] until it closes */
    private suspend fun follow(tv: Tv, peer: PeerChannel) {
        peer.state.collect {
            if (channel !== peer) return@collect
            when (it) {
                PeerChannelState.OPEN -> _connection.value = CastConnection.Connected(tv.name, tv.kind)
                PeerChannelState.INTERRUPTED -> _connection.value = CastConnection.Reconnecting(tv.name)
                PeerChannelState.CLOSED -> {
                    channel = null
                    launchedOn = null
                    // the TV ending it doesn't free this side's connection
                    peer.close()
                    _connection.value = CastConnection.Disconnected
                    session?.cancel()
                }
                PeerChannelState.CONNECTING -> Unit
            }
        }
    }

    /** Closes [peer] and makes the connection Failed, unless a newer session replaced it */
    private fun fail(tv: Tv, peer: PeerChannel, message: String, reason: CastFailure) {
        peer.close()
        if (channel !== peer) return
        channel = null
        launchedOn = null
        _connection.value = CastConnection.Failed(message, reason, tv.kind)
    }

    /** Ends the current session, if there's one, without changing [connection] */
    private fun end() {
        val peer = channel
        channel = null
        launchedOn = null
        session?.cancel()
        session = null
        peer?.close()
    }

    override suspend fun send(message: String) {
        val peer = channel ?: return
        if (!peer.send(message)) AppLog.w(TAG, "Cast message not sent: the channel isn't open")
    }

    override fun disconnect(stopTvApp: Boolean) {
        launchedOn?.takeIf { stopTvApp }?.let { tv -> scope.launch { dial?.tvs?.stop(tv) } }
        end()
        _connection.value = CastConnection.Disconnected
    }

    /** The TV a session is with: its [name], and the [kind] of link */
    private data class Tv(val name: String, val kind: CastDeviceKind)

    private companion object {
        /** A TV browser; the page has no name of its own to give */
        val TV_PAGE = Tv("TV", CastDeviceKind.TV_BROWSER)
    }
}
