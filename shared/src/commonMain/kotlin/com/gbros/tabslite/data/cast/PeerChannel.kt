package com.gbros.tabslite.data.cast

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Where a [PeerChannel]'s link stands */
enum class PeerChannelState {
    /** Offered or answered, and not open yet */
    CONNECTING,

    /** Messages can be sent */
    OPEN,

    /** The network dropped, and WebRTC is trying to get the link back by itself */
    INTERRUPTED,

    /** Closed by either side, or failed for good */
    CLOSED,
}

/**
 * One WebRTC peer connection with one data channel, which carries [CastProtocol]'s messages as text. The platform
 * implements it (Android's WebRTC library, or [BridgedPeerChannel] on iOS); signaling is [CastSignaling]'s.
 */
interface PeerChannel {
    /** Where the link stands */
    val state: StateFlow<PeerChannelState>

    /** The text messages the other side sent */
    val incoming: Flow<String>

    /**
     * Creates the data channel and an offer, and returns its SDP once every ICE candidate is in it, since
     * signaling writes it once rather than trickling candidates (each would be a billed Firestore write)
     */
    suspend fun createOffer(): String

    /**
     * Answers the other side's offer [sdp] and returns the answer's SDP once every ICE candidate is in it. The
     * data channel is the other side's; [state] opens or closes after it has the answer.
     */
    suspend fun answer(sdp: String): String

    /** Applies the other side's answer [sdp], after which [state] opens or closes */
    suspend fun acceptAnswer(sdp: String)

    /** @return false if the channel isn't open */
    fun send(text: String): Boolean

    /** Closes the channel and the connection; [state] becomes [PeerChannelState.CLOSED] */
    fun close()
}

/** Makes [PeerChannel]s */
fun interface PeerChannelFactory {
    /** A new peer connection that hasn't offered or answered anything yet */
    fun create(): PeerChannel
}
