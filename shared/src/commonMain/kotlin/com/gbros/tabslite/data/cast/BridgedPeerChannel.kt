package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** What happens to a [PeerConnectionBridge]'s connection, for [BridgedPeerChannel]; called on any thread */
interface PeerConnectionListener {
    /** Every ICE candidate is in [PeerConnectionBridge.localSdp] */
    fun onGathered()

    /** The data channel opened, so messages can be sent */
    fun onChannelOpen()

    /** The network dropped, and WebRTC is trying to get the link back */
    fun onInterrupted()

    /** The link is up, for the first time or again after [onInterrupted] */
    fun onLinkUp()

    /** Either side closed the channel, or the connection failed for good */
    fun onClosed()

    /** The other side sent [text] */
    fun onMessage(text: String)
}

/** The outcome of one step of setting up a [PeerConnectionBridge]; one of the two is called, once */
interface PeerConnectionCallback {
    /** The step is done */
    fun onDone()

    /** The step failed; [message] describes the error for logs */
    fun onError(message: String)
}

/** One WebRTC connection of the iOS app, whose side offers (`ios/TabsLite/Platform/WebRtcPeerConnection.swift`) */
interface PeerConnectionBridge {
    /** Report to [listener] from now on, until [close] */
    fun start(listener: PeerConnectionListener)

    /** Creates the data channel and an offer, and makes the offer this side's description */
    fun createOffer(callback: PeerConnectionCallback)

    /** This side's SDP with the ICE candidates found so far, or null before [createOffer] is done */
    fun localSdp(): String?

    /** Applies the other side's answer [sdp] */
    fun acceptAnswer(sdp: String, callback: PeerConnectionCallback)

    /** Sends [text] on the data channel; false if it couldn't be */
    fun send(text: String): Boolean

    /** Closes the channel and the connection and stops reporting; does nothing the second time */
    fun close()
}

/** Makes [PeerConnectionBridge]s */
interface PeerConnectionBridgeFactory {
    /** A new connection that hasn't offered anything yet */
    fun create(): PeerConnectionBridge
}

/** [PeerChannelFactory] over a [PeerConnectionBridgeFactory] */
class BridgedPeerChannelFactory(private val bridges: PeerConnectionBridgeFactory) : PeerChannelFactory {
    override fun create(): PeerChannel = BridgedPeerChannel(bridges.create())
}

/** [PeerChannel] over a [PeerConnectionBridge], for the side that offers (a phone) */
class BridgedPeerChannel(private val bridge: PeerConnectionBridge) : PeerChannel {
    /** Backs [state] */
    private val _state = MutableStateFlow(PeerChannelState.CONNECTING)
    override val state: StateFlow<PeerChannelState> = _state.asStateFlow()

    /** Backs [incoming] */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    /** Completes once every ICE candidate is in the local description */
    private val gathered = CompletableDeferred<Unit>()

    init {
        bridge.start(
            object : PeerConnectionListener {
                override fun onGathered() {
                    gathered.complete(Unit)
                }

                override fun onChannelOpen() = change(from = PeerChannelState.CONNECTING, to = PeerChannelState.OPEN)
                override fun onInterrupted() = change(from = PeerChannelState.OPEN, to = PeerChannelState.INTERRUPTED)

                // the link comes up before the channel opens, which is what CONNECTING waits for
                override fun onLinkUp() = change(from = PeerChannelState.INTERRUPTED, to = PeerChannelState.OPEN)

                override fun onClosed() {
                    _state.value = PeerChannelState.CLOSED
                }

                override fun onMessage(text: String) {
                    _incoming.tryEmit(text)
                }
            },
        )
    }

    /** Makes [state] [to] if it's [from] */
    private fun change(from: PeerChannelState, to: PeerChannelState) = _state.update { if (it == from) to else it }

    override suspend fun createOffer(): String {
        step(bridge::createOffer)
        // the LAN's own candidates come at once; a STUN server that never answers mustn't hold up the TV
        if (withTimeoutOrNull(GATHERING_TIMEOUT_MS) { gathered.await() } == null) AppLog.w(TAG, "ICE gathering didn't finish; sending what was found")
        return bridge.localSdp() ?: throw IllegalStateException("WebRTC has no local description")
    }

    /** Not supported: only a TV app answers, and there's none for Apple TV */
    override suspend fun answer(sdp: String): String = throw UnsupportedOperationException("This side only offers")

    override suspend fun acceptAnswer(sdp: String) = step { bridge.acceptAnswer(sdp, it) }

    override fun send(text: String): Boolean = _state.value == PeerChannelState.OPEN && bridge.send(text)

    override fun close() {
        _state.value = PeerChannelState.CLOSED
        bridge.close()
    }

    private companion object {
        /** How long to wait for every ICE candidate before sending those found, in ms */
        const val GATHERING_TIMEOUT_MS = 2_000L

        /** Returns once the step [start] starts is done; throws [IllegalStateException] if it fails */
        suspend fun step(start: (PeerConnectionCallback) -> Unit) {
            val result = CompletableDeferred<Unit>()
            start(object : PeerConnectionCallback {
                override fun onDone() {
                    result.complete(Unit)
                }

                override fun onError(message: String) {
                    result.completeExceptionally(IllegalStateException("WebRTC: $message"))
                }
            })
            result.await()
        }
    }
}
