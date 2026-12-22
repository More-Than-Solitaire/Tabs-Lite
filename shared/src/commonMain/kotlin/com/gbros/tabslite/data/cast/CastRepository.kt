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
 * Seeks are sent at most every [seekIntervalMs], the latest one winning, so dragging a progress bar
 * doesn't flood the TV. Closing the tab on the TV ends the session.
 */
class CastRepository(
    /** The channel to the TV */
    private val transport: CastTransport,
    /** Where the repository's flows are collected and seeks are sent */
    private val scope: CoroutineScope,
    /** The least time between two seeks sent, in milliseconds */
    private val seekIntervalMs: Long = 100,
    /** Makes the [sessionId] of each new session */
    private val newSessionId: () -> String = ::randomSessionId,
) {
    /** Whether this device can cast, to show or hide the feature */
    val available: Boolean get() = transport.available

    /** Whether this phone is casting, from the transport's [CastConnection] */
    val uiState: StateFlow<CastUiState> = transport.connection
        .map {
            when (it) {
                CastConnection.Disconnected -> CastUiState.Idle
                is CastConnection.Connecting -> CastUiState.Connecting(it.tvName, it.waitingForApp)
                is CastConnection.Connected -> CastUiState.Connected(it.tvName)
                is CastConnection.Reconnecting -> CastUiState.Reconnecting(it.tvName)
                is CastConnection.Failed -> CastUiState.Error(it.message, it.reason, it.kind)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, CastUiState.Idle)

    /** Backs [tvState] */
    private val _tvState = MutableStateFlow<CastTvMessage.State?>(null)

    /** Null when not connected or before the TV has said anything */
    val tvState: StateFlow<CastTvMessage.State?> = _tvState.asStateFlow()

    /** Null once the session ends. If the TV shows another tab than this one, somebody picked it on the TV. */
    var requestedTabId: String? = null
        private set

    /** The playlist entry [requestedTabId] was opened from, or null */
    var requestedEntryId: Int? = null
        private set

    /** Whether the remote was last left pulled up this session, so the next song in a playlist opens it the same way */
    @Volatile var remoteExpanded: Boolean = false

    /** Backs [tabScreens] */
    private val _tabScreens = MutableStateFlow<Set<Any>>(emptySet())

    /** The tab screens shown on this phone, as told by [tabScreenShown] */
    val tabScreens: StateFlow<Set<Any>> = _tabScreens.asStateFlow()

    /** Records whether the tab screen [screen] is shown */
    fun tabScreenShown(screen: Any, shown: Boolean) = _tabScreens.update { if (shown) it + screen else it - screen }

    /**
     * Kept while the session reconnects. Both devices tag their error reports with it, so what each reported
     * about the same session can be found together; it says nothing about who is casting.
     */
    @Volatile var sessionId: String? = null
        private set

    /** Also if the link dropped since */
    @Volatile private var tvShowedTab = false

    /** The TV closed its tab, so the session is being ended */
    @Volatile private var ending = false

    /** Backs [tvMessages] */
    private val _tvMessages = MutableSharedFlow<CastTvMessage>(extraBufferCapacity = 16)

    /** The messages the TV sent, except unknown ones and the state saying it closed the tab */
    val tvMessages: SharedFlow<CastTvMessage> = _tvMessages.asSharedFlow()

    /** Seeks waiting to be sent; a newer one replaces the one waiting */
    private val seeks = MutableSharedFlow<CastCommand.SeekTo>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        scope.launch {
            var previous: CastConnection = CastConnection.Disconnected
            transport.connection.collect {
                if (it !is CastConnection.Connected) _tvState.value = null
                // connecting to another TV while the old link is reconnecting replaces the session without ending it first
                val replaced = it is CastConnection.Connecting && sessionId != null
                if (it == CastConnection.Disconnected || it is CastConnection.Failed || replaced) {
                    requestedTabId = null
                    requestedEntryId = null
                    // the tab screen pulls the remote up as it connects, which this would undo
                    if (!replaced) remoteExpanded = false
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
                    is CastConnection.Connected -> if (!reconnected) UsageMetrics.castSessionStarted(UsageMetrics.Outcome.SUCCESS, it.kind.metricName)
                    is CastConnection.Failed -> UsageMetrics.castSessionStarted(UsageMetrics.Outcome.ERROR, it.kind.metricName)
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
                send(it)
                delay(seekIntervalMs)
            }
        }
    }

    /** The TVs found, for the picker; empty where the platform's own dialog lists them (iOS) */
    val devices: StateFlow<List<CastDevice>> get() = transport.devices

    /** Whether a TV browser showing a code can be connected to with [connectWithCode] */
    val connectsWithCode: Boolean get() = transport.connectsWithCode

    /** Starts a session with the TV [deviceId], if the transport connects itself ([BridgedCastTransport] doesn't) */
    suspend fun connect(deviceId: String) = transport.connect(deviceId)

    /** Searches for TVs while [on], for the picker */
    fun discover(on: Boolean) = transport.discover(on)

    /** Stops listing the saved TV [deviceId] when it isn't found */
    suspend fun forget(deviceId: String) = transport.forget(deviceId)

    /** Starts a session with the TV page showing [code] */
    suspend fun connectWithCode(code: String) = transport.connectWithCode(code)

    /** Ends the session and closes the TV app */
    fun disconnect() = transport.disconnect()

    /** Tells the TV to stop, then ends the session */
    suspend fun stop() {
        send(CastCommand.Stop)
        transport.disconnect()
    }

    /** Sends [command] to the TV while connected, unless the session is ending because the TV closed its tab */
    suspend fun send(command: CastCommand) {
        if (uiState.value is CastUiState.Connected && !ending) transport.send(CastProtocol.encode(command))
    }

    /** Asks the TV to show [tab], opened here from the playlist entry [entryId] if it was */
    suspend fun open(tab: CastCommand.OpenTab, entryId: Int? = null) {
        requestedTabId = tab.tabId
        requestedEntryId = entryId
        send(tab.copy(session = sessionId))
    }

    /** The TV already shows [tabId], which a phone screen shows too: treat it as if it had been asked for */
    fun follow(tabId: String, entryId: Int? = null) {
        requestedTabId = tabId
        requestedEntryId = entryId
    }

    /** @return false if the tab is too long to send */
    suspend fun sendContent(content: CastCommand.ContentFallback): Boolean {
        val text = CastProtocol.encode(content)
        if (text.encodeToByteArray().size > CastProtocol.MAX_MESSAGE_BYTES) return false
        if (uiState.value is CastUiState.Connected) transport.send(text)
        return true
    }

    /** [percent] is 0..1, for TVs that don't know [position] (a content position, as [CastTvMessage.State.position]) */
    fun seekTo(percent: Float, position: Float? = null) {
        seeks.tryEmit(CastCommand.SeekTo(percent.coerceIn(0f, 1f), position))
    }

    companion object {
        /** The error report tag holding the [sessionId] */
        const val SESSION_TAG = "cast_session"

        /** 16 random hex digits: enough that two sessions never share one */
        fun randomSessionId(random: Random = Random): String =
            random.nextLong().toULong().toString(16).padStart(16, '0')
    }
}
