package com.gbros.tabslite.platform

import android.content.Context
import com.gbros.tabslite.data.cast.PeerChannel
import com.gbros.tabslite.data.cast.PeerChannelFactory
import com.gbros.tabslite.data.cast.PeerChannelState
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
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/** Makes [WebRtcPeerChannel]s over the WebRTC library, which is only loaded when the first is made */
class WebRtcPeerChannelFactory(context: Context) : PeerChannelFactory {
    /** The application context, which outlives every screen */
    private val app = context.applicationContext

    /** Loading the native library takes a moment, so it waits for the first cast to a TV browser */
    private val factory: PeerConnectionFactory by lazy {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
        PeerConnectionFactory.builder().createPeerConnectionFactory()
    }

    override fun create(): PeerChannel = WebRtcPeerChannel(factory)
}

/** A [PeerChannel] over the WebRTC library; this side offers and opens the data channel */
class WebRtcPeerChannel(factory: PeerConnectionFactory) : PeerChannel {
    /** Backs [state] */
    private val _state = MutableStateFlow(PeerChannelState.CONNECTING)
    override val state: StateFlow<PeerChannelState> = _state.asStateFlow()

    /** Backs [incoming] */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    /** Completes once every ICE candidate is in the local description */
    private val gathered = CompletableDeferred<Unit>()

    /** Whether [close] has run, so the native objects are only freed once */
    private val closed = AtomicBoolean(false)

    /** Follows the connection: ICE gathering, and drops the network may recover from */
    private val observer = object : PeerConnection.Observer {
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
            if (state == PeerConnection.IceGatheringState.COMPLETE) gathered.complete(Unit)
        }

        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
            when (newState) {
                PeerConnection.PeerConnectionState.DISCONNECTED -> _state.update { if (it == PeerChannelState.OPEN) PeerChannelState.INTERRUPTED else it }
                PeerConnection.PeerConnectionState.CONNECTED -> _state.update { if (it == PeerChannelState.INTERRUPTED) PeerChannelState.OPEN else it }
                PeerConnection.PeerConnectionState.FAILED, PeerConnection.PeerConnectionState.CLOSED -> _state.value = PeerChannelState.CLOSED
                else -> Unit
            }
        }

        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceCandidate(candidate: IceCandidate) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
        override fun onAddStream(stream: MediaStream) = Unit
        override fun onRemoveStream(stream: MediaStream) = Unit
        override fun onDataChannel(channel: DataChannel) = Unit
        override fun onRenegotiationNeeded() = Unit
        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) = Unit
    }

    /** The connection; null only if the library refused to make one, which [createOffer] reports */
    private val connection: PeerConnection? = factory.createPeerConnection(
        PeerConnection.RTCConfiguration(listOf(PeerConnection.IceServer.builder(STUN_SERVER).createIceServer())).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        },
        observer,
    )

    /** The data channel the messages go on, made with the offer */
    @Volatile private var channel: DataChannel? = null

    override suspend fun createOffer(): String {
        val connection = connection ?: throw IllegalStateException("WebRTC couldn't make a peer connection")
        channel = connection.createDataChannel(CHANNEL_LABEL, DataChannel.Init().apply { ordered = true })?.also { it.registerObserver(channelObserver(it)) }
            ?: throw IllegalStateException("WebRTC couldn't make a data channel")
        val offer = sdp { connection.createOffer(it, MediaConstraints()) }
        sdpSet { connection.setLocalDescription(it, offer) }
        // the LAN's own candidates come at once; a STUN server that never answers mustn't hold up the TV
        if (withTimeoutOrNull(GATHERING_TIMEOUT_MS) { gathered.await() } == null) AppLog.w(TAG, "ICE gathering didn't finish; offering what was found")
        return connection.localDescription?.description ?: offer.description
    }

    override suspend fun acceptAnswer(sdp: String) {
        val connection = connection ?: return
        sdpSet { connection.setRemoteDescription(it, SessionDescription(SessionDescription.Type.ANSWER, sdp)) }
    }

    override fun send(text: String): Boolean {
        val channel = channel ?: return false
        if (_state.value != PeerChannelState.OPEN) return false
        return channel.send(DataChannel.Buffer(ByteBuffer.wrap(text.encodeToByteArray()), false))
    }

    /** Off WebRTC's own threads only: freeing the connection from one of its callbacks deadlocks */
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        _state.value = PeerChannelState.CLOSED
        channel?.let {
            it.unregisterObserver()
            it.close()
            it.dispose()
        }
        channel = null
        connection?.close()
        connection?.dispose()
    }

    /** Opens and closes [state] with [channel], and passes its text messages on */
    private fun channelObserver(channel: DataChannel) = object : DataChannel.Observer {
        override fun onStateChange() {
            when (channel.state()) {
                DataChannel.State.OPEN -> _state.update { if (it == PeerChannelState.CONNECTING) PeerChannelState.OPEN else it }
                DataChannel.State.CLOSED -> _state.value = PeerChannelState.CLOSED
                else -> Unit
            }
        }

        override fun onMessage(buffer: DataChannel.Buffer) {
            if (buffer.binary) return
            val bytes = ByteArray(buffer.data.remaining()).also { buffer.data.get(it) }
            _incoming.tryEmit(bytes.decodeToString())
        }

        override fun onBufferedAmountChange(previousAmount: Long) = Unit
    }

    private companion object {
        /** Google's public STUN server, for a TV on another network than the phone */
        const val STUN_SERVER = "stun:stun.l.google.com:19302"

        /** The data channel's label, which the TV page doesn't check */
        const val CHANNEL_LABEL = "tabslite"

        /** How long to wait for every ICE candidate before offering those found, in ms; Android rarely reports gathering complete, and the LAN's own candidates come first */
        const val GATHERING_TIMEOUT_MS = 2_000L

        /** The description [start] creates */
        suspend fun sdp(start: (SdpObserver) -> Unit): SessionDescription {
            val result = CompletableDeferred<SessionDescription>()
            start(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription) {
                    result.complete(description)
                }

                override fun onCreateFailure(error: String?) {
                    result.completeExceptionally(IllegalStateException("WebRTC couldn't create the offer: $error"))
                }

                override fun onSetSuccess() = Unit
                override fun onSetFailure(error: String?) = Unit
            })
            return result.await()
        }

        /** Returns once the description [start] sets is set */
        suspend fun sdpSet(start: (SdpObserver) -> Unit) {
            val result = CompletableDeferred<Unit>()
            start(object : SdpObserver {
                override fun onSetSuccess() {
                    result.complete(Unit)
                }

                override fun onSetFailure(error: String?) {
                    result.completeExceptionally(IllegalStateException("WebRTC couldn't set the description: $error"))
                }

                override fun onCreateSuccess(description: SessionDescription) = Unit
                override fun onCreateFailure(error: String?) = Unit
            })
            result.await()
        }
    }
}
