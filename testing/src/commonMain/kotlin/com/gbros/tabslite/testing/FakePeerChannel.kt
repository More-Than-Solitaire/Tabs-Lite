package com.gbros.tabslite.testing

import com.gbros.tabslite.data.cast.CastCodeNotFoundException
import com.gbros.tabslite.data.cast.CastSignaling
import com.gbros.tabslite.data.cast.PeerChannel
import com.gbros.tabslite.data.cast.PeerChannelFactory
import com.gbros.tabslite.data.cast.PeerChannelState
import com.gbros.tabslite.data.cast.SessionDescription
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * A WebRTC connection to a TV page. The offer is "offer-N", and accepting an answer opens it at once unless
 * [openOnAnswer] is false. The TV talks with [tvSends], and the network with [interrupt], [resume] and [tvCloses].
 */
class FakePeerChannel(private val number: Int, private val openOnAnswer: Boolean = true) : PeerChannel {
    private val _state = MutableStateFlow(PeerChannelState.CONNECTING)
    override val state: StateFlow<PeerChannelState> = _state

    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    /** What the phone sent while open */
    val sent = mutableListOf<String>()

    /** The answer SDP accepted, or null */
    var answer: String? = null
        private set

    override suspend fun createOffer(): String = "offer-$number"

    /** The offer SDP answered, or null */
    var answeredOffer: String? = null
        private set

    override suspend fun answer(sdp: String): String {
        answeredOffer = sdp
        return "answer-$number"
    }

    override suspend fun acceptAnswer(sdp: String) {
        answer = sdp
        if (openOnAnswer) _state.value = PeerChannelState.OPEN
    }

    override fun send(text: String): Boolean {
        if (_state.value != PeerChannelState.OPEN) return false
        sent += text
        return true
    }

    /** Whether this side closed it, which is what frees the real one */
    var closedHere = false
        private set

    override fun close() {
        closedHere = true
        _state.value = PeerChannelState.CLOSED
    }

    suspend fun tvSends(text: String) = _incoming.emit(text)

    fun interrupt() {
        _state.value = PeerChannelState.INTERRUPTED
    }

    fun resume() {
        _state.value = PeerChannelState.OPEN
    }

    /** The other side got the answer and opened the data channel */
    fun opens() {
        _state.value = PeerChannelState.OPEN
    }

    fun tvCloses() {
        _state.value = PeerChannelState.CLOSED
    }
}

/** Makes [FakePeerChannel]s, numbered from 1, and keeps them in [made] */
class FakePeerChannelFactory(private val openOnAnswer: Boolean = true) : PeerChannelFactory {
    val made = mutableListOf<FakePeerChannel>()

    override fun create(): PeerChannel = FakePeerChannel(made.size + 1, openOnAnswer).also { made += it }
}

/**
 * TV pages showing [codes], which answer "answer-to-<offer SDP>" at once, or when [answerHeld] completes if
 * [holdAnswers]. [offers] are the offers each code got.
 */
class FakeCastSignaling(vararg codes: String) : CastSignaling {
    val codes = codes.toMutableSet()
    val offers = mutableMapOf<String, SessionDescription>()
    var holdAnswers = false
    val answerHeld = CompletableDeferred<Unit>()

    override suspend fun exchange(code: String, offer: String): String {
        if (code !in codes) throw CastCodeNotFoundException("No TV shows $code")
        val description = SessionDescription.decode(offer) ?: error("Not a session description: $offer")
        offers[code] = description
        if (holdAnswers) answerHeld.await()
        return SessionDescription("answer", "answer-to-${description.sdp}").encode()
    }
}
