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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlin.concurrent.Volatile

/** What happens in a [ScriptPage]; called on any thread */
interface ScriptPageListener {
    /** The page's script posted [text] */
    fun onPosted(text: String)

    /** The page couldn't be made, or the system ended it; nothing comes from it any more */
    fun onGone()
}

/** A web page nobody sees, in the system's web view, whose script the app talks to. Any thread may call it. */
interface ScriptPage {
    /** Loads [html], which can't load anything else, and reports to [listener] until [close]; the script posts with `post` of [PeerPage] */
    fun load(html: String, listener: ScriptPageListener)

    /** Runs [script] in the page, after those before it */
    fun run(script: String)

    /** Ends the page, a moment later so what was run last can finish; does nothing the second time */
    fun close()
}

/** Makes [ScriptPage]s */
fun interface ScriptPageFactory {
    /** A page that hasn't loaded anything yet */
    fun create(): ScriptPage
}

/** [PeerChannelFactory] over the web view's WebRTC */
class PagePeerChannelFactory(private val pages: ScriptPageFactory) : PeerChannelFactory {
    override fun create(): PeerChannel = PagePeerChannel(pages.create())
}

/**
 * [PeerChannel] with the WebRTC of the system's web view, in a page that's never shown: a WebRTC library of the app's own
 * would be most of its size.
 */
class PagePeerChannel(private val page: ScriptPage) : PeerChannel {
    /** Backs [state] */
    private val _state = MutableStateFlow(PeerChannelState.CONNECTING)
    override val state: StateFlow<PeerChannelState> = _state.asStateFlow()

    /** Backs [incoming] */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incoming: Flow<String> = _incoming.asSharedFlow()

    /** This side's SDP with the ICE candidates found so far, or null before there's an offer */
    @Volatile private var sdp: String? = null

    /** Completes once there's an offer */
    private val offered = CompletableDeferred<Unit>()

    /** Completes once every ICE candidate is in [sdp] */
    private val gathered = CompletableDeferred<Unit>()

    /** Completes once the other side's answer is applied */
    private val accepted = CompletableDeferred<Unit>()

    /** Follows the page */
    private val listener = object : ScriptPageListener {
        override fun onPosted(text: String) {
            val event = PeerPage.decode(text) ?: return
            when (event.type) {
                "sdp" -> sdp = event.value
                "offered" -> offered.complete(Unit)
                "gathered" -> gathered.complete(Unit)
                "accepted" -> accepted.complete(Unit)
                "failed" -> failSteps(event.value)
                "open" -> change(from = PeerChannelState.CONNECTING, to = PeerChannelState.OPEN)
                "message" -> _incoming.tryEmit(event.value)
                "closed" -> _state.value = PeerChannelState.CLOSED
                "link" -> when (event.value) {
                    "disconnected" -> change(from = PeerChannelState.OPEN, to = PeerChannelState.INTERRUPTED)
                    // the link comes up before the channel opens, which is what CONNECTING waits for
                    "connected" -> change(from = PeerChannelState.INTERRUPTED, to = PeerChannelState.OPEN)
                    "failed", "closed" -> _state.value = PeerChannelState.CLOSED
                }
            }
        }

        override fun onGone() {
            _state.value = PeerChannelState.CLOSED
            failSteps("the web view is gone")
        }
    }

    /** Makes [state] [to] if it's [from] */
    private fun change(from: PeerChannelState, to: PeerChannelState) = _state.update { if (it == from) to else it }

    /** Makes the step under way, and any after it, throw */
    private fun failSteps(message: String) {
        val error = IllegalStateException("WebRTC: $message")
        offered.completeExceptionally(error)
        accepted.completeExceptionally(error)
    }

    override suspend fun createOffer(): String {
        page.load(PeerPage.HTML, listener)
        offered.await()
        // the LAN's own candidates come at once; a STUN server that never answers mustn't hold up the TV
        if (withTimeoutOrNull(GATHERING_TIMEOUT_MS) { gathered.await() } == null) AppLog.w(TAG, "ICE gathering didn't finish; sending what was found")
        return sdp ?: throw IllegalStateException("WebRTC has no local description")
    }

    override suspend fun acceptAnswer(sdp: String) {
        page.run(PeerPage.accept(sdp))
        accepted.await()
    }

    override fun send(text: String): Boolean {
        if (_state.value != PeerChannelState.OPEN) return false
        page.run(PeerPage.send(text))
        return true
    }

    override fun close() {
        _state.value = PeerChannelState.CLOSED
        page.run(PeerPage.CLOSE)
        page.close()
    }

    private companion object {
        /** How long to wait for every ICE candidate before sending those found, in ms */
        const val GATHERING_TIMEOUT_MS = 2_000L
    }
}

/** The page [PagePeerChannel] runs, and the scripts it takes */
object PeerPage {
    /** What the page's script calls the app: an object with `post` on Android, a message handler on iOS */
    const val APP_NAME = "TabsLiteApp"

    /** Something the page posted: what happened, and the SDP, link state, message or error it's about */
    @Serializable
    class Event(val type: String, val value: String = "")

    /** Reads what the page posts */
    private val json = Json { ignoreUnknownKeys = true }

    /** Makes the connection and the data channel the TV expects, and offers it with Google's public STUN server, for a TV on another network */
    val HTML = """
        <!doctype html>
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'">
        <script>
        function post(type, value) {
          const text = JSON.stringify({ type: type, value: String(value === undefined ? '' : value) });
          if (window.$APP_NAME) $APP_NAME.post(text); else webkit.messageHandlers.$APP_NAME.postMessage(text);
        }
        const fail = (e) => post('failed', e);
        let pc, channel;
        function send(text) { if (channel.readyState === 'open') channel.send(text); }
        function accept(sdp) { pc.setRemoteDescription({ type: 'answer', sdp: sdp }).then(() => post('accepted'), fail); }
        // closing the connection at once can drop the channel's close, and the TV would wait for a timeout
        function shut() { if (channel) channel.close(); setTimeout(() => pc && pc.close(), 300); }
        try {
          pc = new RTCPeerConnection({ iceServers: [{ urls: 'stun:stun.l.google.com:19302' }] });
          channel = pc.createDataChannel('tabslite', { ordered: true });
          const describe = () => { if (pc.localDescription) post('sdp', pc.localDescription.sdp); };
          pc.onicecandidate = describe;
          pc.onicegatheringstatechange = () => { if (pc.iceGatheringState === 'complete') { describe(); post('gathered'); } };
          pc.onconnectionstatechange = () => post('link', pc.connectionState);
          channel.onopen = () => post('open');
          channel.onclose = () => post('closed');
          channel.onmessage = (e) => { if (typeof e.data === 'string') post('message', e.data); };
          pc.createOffer().then((offer) => pc.setLocalDescription(offer)).then(() => { describe(); post('offered'); }).catch(fail);
        } catch (e) { fail(e); }
        </script>
    """.trimIndent()

    /** The script that applies the other side's answer [sdp] */
    fun accept(sdp: String): String = "accept(${quote(sdp)})"

    /** The script that sends [text] on the data channel */
    fun send(text: String): String = "send(${quote(text)})"

    /** The script that closes the channel, then the connection */
    const val CLOSE = "shut()"

    /** The event in [text], or null if it isn't one */
    fun decode(text: String): Event? = try {
        json.decodeFromString(Event.serializer(), text)
    } catch (_: IllegalArgumentException) {
        null // SerializationException is one
    }

    /** [text] as a JavaScript string; JSON's, but for two line breaks that old web views don't take in one */
    private fun quote(text: String): String = JsonPrimitive(text).toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
}
