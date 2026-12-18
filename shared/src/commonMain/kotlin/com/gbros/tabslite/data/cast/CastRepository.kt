package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.random.Random

/**
 * The phone as a remote for the TV app: sends [CastCommand]s and follows the TV's [tvState].
 * Seeks are sent at most every [seekIntervalMs], the latest one winning, so dragging a progress
 * bar doesn't flood the TV; every other command is sent as it comes. Closing the tab on the TV ends the
 * session.
 */
class CastRepository(
    private val transport: CastTransport,
    private val scope: CoroutineScope,
    private val seekIntervalMs: Long = 100,
    private val newSessionId: () -> String = ::randomSessionId,
) {
    /** Whether this device can cast, to show or hide the feature */
    val available: Boolean get() = transport.available

    val uiState: StateFlow<CastUiState> = transport.connection
        .map {
            when (it) {
                CastConnection.Disconnected -> CastUiState.Idle
                is CastConnection.Connecting -> CastUiState.Connecting(it.tvName)
                is CastConnection.Connected -> CastUiState.Connected(it.tvName)
                is CastConnection.Reconnecting -> CastUiState.Reconnecting(it.tvName)
                is CastConnection.Failed -> CastUiState.Error(it.message)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, CastUiState.Idle)

    private val _tvState = MutableStateFlow<CastTvMessage.State?>(null)

    /** The TV's latest state, or null when not connected or before it has said anything */
    val tvState: StateFlow<CastTvMessage.State?> = _tvState.asStateFlow()

    /**
     * The tab a phone screen last asked the TV to show in this session, or that it found the TV
     * showing; null once the session ends. If the TV shows another tab than this one, somebody
     * picked it on the TV.
     */
    var requestedTabId: String? = null
        private set

    /** The playlist entry [requestedTabId] was opened from, if it was */
    var requestedEntryId: Int? = null
        private set

    private val _tabScreens = MutableStateFlow<Set<Any>>(emptySet())

    /** The tab screens in front on this phone, each of which is a remote while casting */
    val tabScreens: StateFlow<Set<Any>> = _tabScreens.asStateFlow()

    /** Whether the tab screen [screen] is in front */
    fun tabScreenShown(screen: Any, shown: Boolean) = _tabScreens.update { if (shown) it + screen else it - screen }

    /**
     * A random ID for this cast session, made when it starts and kept while it reconnects; null
     * while not casting. The TV gets it with every [CastCommand.OpenTab], and both devices tag their
     * error reports with it ([SESSION_TAG]), as feedback sent from the remote is, so what the
     * phone and the TV reported about the same session can be found together. It says nothing about
     * who is casting.
     */
    @Volatile var sessionId: String? = null
        private set

    /** Whether the TV has shown a tab in this session, also if the link dropped since */
    @Volatile private var tvShowedTab = false

    /** The TV closed its tab, so the session is being ended */
    @Volatile private var ending = false

    private val _tvMessages = MutableSharedFlow<CastTvMessage>(extraBufferCapacity = 16)

    /** Every message the TV sent, e.g. to answer [CastTvMessage.NeedsContent] */
    val tvMessages: SharedFlow<CastTvMessage> = _tvMessages.asSharedFlow()

    private val seeks = MutableSharedFlow<Float>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        scope.launch {
            var previous: CastConnection = CastConnection.Disconnected
            transport.connection.collect {
                if (it !is CastConnection.Connected) _tvState.value = null
                if (it == CastConnection.Disconnected || it is CastConnection.Failed) {
                    requestedTabId = null
                    requestedEntryId = null
                    tvShowedTab = false
                    ending = false
                    if (sessionId != null) {
                        sessionId = null
                        ErrorReports.removeContextTag(SESSION_TAG)
                    }
                }
                val reconnected = previous is CastConnection.Reconnecting
                previous = it
                if (it is CastConnection.Connected && sessionId == null) {
                    val id = newSessionId()
                    sessionId = id
                    ErrorReports.setContextTag(SESSION_TAG, id)
                }
                when (it) {
                    // a session that got its link back isn't a new one
                    is CastConnection.Connected -> if (!reconnected) UsageMetrics.castSessionStarted(UsageMetrics.Outcome.SUCCESS)
                    is CastConnection.Failed -> UsageMetrics.castSessionStarted(UsageMetrics.Outcome.ERROR)
                    else -> Unit
                }
            }
        }
        scope.launch {
            transport.incoming.collect { text ->
                when (val message = CastProtocol.decodeTvMessage(text)) {
                    null, CastTvMessage.Unknown -> Unit
                    is CastTvMessage.State -> if (message.tabId == null && tvShowedTab) {
                        // closed on the TV. The last state stays until the session has ended, so the
                        // remote doesn't look as if it were opening something meanwhile.
                        val first = !ending
                        ending = true  // before disconnecting, which clears it
                        if (first) transport.disconnect(stopTvApp = false)
                    } else {
                        if (message.tabId != null) tvShowedTab = true
                        _tvState.value = message
                        _tvMessages.emit(message)
                    }
                    else -> _tvMessages.emit(message)
                }
            }
        }
        scope.launch {
            seeks.collect {
                send(CastCommand.SeekTo(it))
                delay(seekIntervalMs)
            }
        }
    }

    suspend fun connect(deviceId: String) = transport.connect(deviceId)

    fun disconnect() = transport.disconnect()

    /** Tell the TV to stop, then end the session */
    suspend fun stop() {
        send(CastCommand.Stop)
        transport.disconnect()
    }

    suspend fun send(command: CastCommand) {
        if (uiState.value is CastUiState.Connected && !ending) transport.send(CastProtocol.encode(command))
    }

    /** Ask the TV to show a tab, opened here from the playlist entry [entryId] if it was */
    suspend fun open(tab: CastCommand.OpenTab, entryId: Int? = null) {
        requestedTabId = tab.tabId
        requestedEntryId = entryId
        send(tab.copy(session = sessionId))
    }

    /** The TV already shows [tabId], which a phone screen shows too: follow it, as if it had been asked for */
    fun follow(tabId: String, entryId: Int? = null) {
        requestedTabId = tabId
        requestedEntryId = entryId
    }

    /**
     * Send the TV a tab it couldn't load
     *
     * @return false if the tab is too long to send
     */
    suspend fun sendContent(content: CastCommand.ContentFallback): Boolean {
        val text = CastProtocol.encode(content)
        if (text.encodeToByteArray().size > CastProtocol.MAX_MESSAGE_BYTES) return false
        if (uiState.value is CastUiState.Connected) transport.send(text)
        return true
    }

    /** Seek to [percent] (0..1) through the tab, throttled */
    fun seekTo(percent: Float) {
        seeks.tryEmit(percent.coerceIn(0f, 1f))
    }

    companion object {
        /** The tag both devices' error reports and feedback have the [sessionId] in */
        const val SESSION_TAG = "cast_session"

        /** 16 random hex digits: enough that two sessions never share one */
        fun randomSessionId(random: Random = Random): String =
            random.nextLong().toULong().toString(16).padStart(16, '0')
    }
}
