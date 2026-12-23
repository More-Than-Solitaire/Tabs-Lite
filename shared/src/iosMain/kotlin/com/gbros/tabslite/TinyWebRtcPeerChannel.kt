package com.gbros.tabslite

import com.gbros.tabslite.data.cast.PeerChannel
import com.gbros.tabslite.data.cast.PeerChannelFactory
import com.gbros.tabslite.data.cast.PeerChannelState
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import org.morethansolitaire.tinywebrtc.ChannelConfig
import org.morethansolitaire.tinywebrtc.IceServer
import org.morethansolitaire.tinywebrtc.Message
import org.morethansolitaire.tinywebrtc.PeerConfig
import org.morethansolitaire.tinywebrtc.PeerConnection
import org.morethansolitaire.tinywebrtc.PeerConnectionState
import org.morethansolitaire.tinywebrtc.TinyWebRtc

/** Makes [PeerChannel]s to TV browsers with the web view's WebRTC. The Android app's full flavor has the same one, as :shared's tvOS targets can't use the library. */
class TinyWebRtcPeerChannelFactory(private val webRtc: TinyWebRtc) : PeerChannelFactory {
    override fun create(): PeerChannel = TinyWebRtcPeerChannel(webRtc.connect(CONFIG))

    private companion object {
        /** The channel the TV page expects (`castConnection.ts`), and Google's public STUN server, for a TV on another network */
        val CONFIG = PeerConfig(iceServers = listOf(IceServer("stun:stun.l.google.com:19302")), channel = ChannelConfig(label = "tabslite"))
    }
}

/** [PeerChannel] over [peer] */
private class TinyWebRtcPeerChannel(private val peer: PeerConnection) : PeerChannel {
    override val state: Flow<PeerChannelState> = peer.state.map {
        when (it) {
            PeerConnectionState.CONNECTING -> PeerChannelState.CONNECTING
            PeerConnectionState.OPEN -> PeerChannelState.OPEN
            PeerConnectionState.INTERRUPTED -> PeerChannelState.INTERRUPTED
            PeerConnectionState.CLOSED -> {
                peer.failure?.let { failure -> AppLog.w(TAG, "The connection to the TV failed", failure) }
                PeerChannelState.CLOSED
            }
        }
    }

    override val incoming: Flow<String> = peer.incoming.filterIsInstance<Message.Text>().map { it.text }

    override suspend fun createOffer(): String = peer.createOffer()

    override suspend fun acceptAnswer(sdp: String) = peer.acceptAnswer(sdp)

    override fun send(text: String): Boolean = try {
        peer.send(text)
    } catch (ex: IllegalArgumentException) {
        AppLog.w(TAG, "The TV can't take a message this long", ex)
        false
    }

    override fun close() = peer.close()
}
