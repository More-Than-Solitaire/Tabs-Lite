package com.gbros.tabslite.data.cast

import com.gbros.tabslite.utilities.ErrorReports
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

/** The TV's end of the Cast channel, carrying the JSON of [CastProtocol] as text */
interface CastReceiverTransport {
    /** Text the phone sent */
    val incomingCommands: Flow<String>

    /** Also when a phone restarts a session */
    val senderConnected: Flow<Unit>

    /** Whether any phone is connected now, including one that left without saying stop */
    val anySenderConnected: Flow<Boolean>

    /** Sends [message] to the phone */
    suspend fun send(message: String)

    /** A phone launched the app with [payload], which says how to connect to it; Google Cast connects by itself instead */
    fun launchedWith(payload: String) = Unit
}

/** For builds without casting: nothing ever arrives */
object NoCastReceiverTransport : CastReceiverTransport {
    override val incomingCommands: Flow<String> = emptyFlow()
    override val senderConnected: Flow<Unit> = emptyFlow()
    override val anySenderConnected: Flow<Boolean> = flowOf(false)
    override suspend fun send(message: String) = Unit
}

/**
 * The TV is authoritative, so the phone follows whatever is published last. Changes that are only how
 * far the tab is scrolled are sent at most every [stateIntervalMs]; every other change as soon as that allows.
 */
class CastReceiver(
    /** The channel to the phone */
    private val transport: CastReceiverTransport,
    scope: CoroutineScope,
    /** The least time between states that only differ in how far the tab is scrolled, in milliseconds; the phone follows the TV's scrolling with these */
    private val stateIntervalMs: Long = 100,
) {
    /** Backs [commands] */
    private val _commands = MutableSharedFlow<CastCommand>(extraBufferCapacity = 32)

    /** In order. Unknown commands (from a newer app) are left out. */
    val commands: SharedFlow<CastCommand> = _commands.asSharedFlow()

    /** Backs [pendingOpen] */
    private val _pendingOpen = MutableStateFlow<CastCommand.OpenTab?>(null)

    /**
     * The latest [CastCommand.OpenTab] whose view settings the tab screen hasn't applied yet. The
     * screen for that tab may open after the command arrived, so it can't count on [commands].
     */
    val pendingOpen: StateFlow<CastCommand.OpenTab?> = _pendingOpen.asStateFlow()

    /** The screen showing [open]'s tab has applied its settings; clears [pendingOpen] unless a newer one arrived */
    fun openApplied(open: CastCommand.OpenTab) {
        _pendingOpen.compareAndSet(open, null)
    }

    /** Whether the phone said stop, since it last opened a tab or connected */
    private val stopped = MutableStateFlow(false)

    /**
     * Whether a phone is casting to this TV: connected, and it hasn't said stop. The TV then leaves to the phone's
     * remote what it shows there, like rating the tab.
     */
    val phoneConnected: StateFlow<Boolean> = combine(transport.anySenderConnected, stopped) { connected, stopped -> connected && !stopped }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** What the TV shows now, as last published; null before any screen has said */
    private val latest = MutableStateFlow<CastTvMessage.State?>(null)

    init {
        scope.launch {
            transport.incomingCommands.collect { text ->
                when (val command = CastProtocol.decodeCommand(text)) {
                    null, CastCommand.Unknown -> Unit
                    else -> {
                        if (command is CastCommand.OpenTab) {
                            _pendingOpen.value = command
                            stopped.value = false
                        } else if (command == CastCommand.Stop) {
                            _pendingOpen.value = null
                            stopped.value = true
                        }
                        tagSession(command)
                        _commands.emit(command)
                        // a tab that's already shown changes nothing, so say so: the phone may have missed it
                        if (command is CastCommand.OpenTab) {
                            latest.value?.takeIf { it.tabId == command.tabId }?.let { transport.send(CastProtocol.encode(it)) }
                        }
                    }
                }
            }
        }
        scope.launch {
            transport.senderConnected.collect {
                stopped.value = false
                // with no tab open this says so, so the phone needn't wait to find out
                transport.send(CastProtocol.encode(latest.value ?: CastTvMessage.State()))
            }
        }
        scope.launch {
            var last: CastTvMessage.State? = null
            while (true) {
                val previous = last
                val next = latest.filterNotNull().first { it != previous }
                // only scrolling changed: don't flood the phone while the tab moves, and send the
                // newest state once the wait is over
                val scrollOnly = previous != null && next.withoutScroll() == previous.withoutScroll()
                if (scrollOnly) delay(stateIntervalMs)
                val state = latest.value ?: next
                if (state != previous) {
                    last = state
                    transport.send(CastProtocol.encode(state))
                }
            }
        }
    }

    /** A phone launched the app with [payload], for the transport to connect to it */
    fun launchedWith(payload: String) = transport.launchedWith(payload)

    /** The phone's cast session this TV's error reports are tagged with, or null */
    @Volatile var sessionId: String? = null
        private set

    /**
     * So the TV's error reports can be found with what the phone reported. A phone whose cast session
     * ended without saying stop leaves the tag until the next session replaces it.
     */
    private fun tagSession(command: CastCommand) {
        when {
            command is CastCommand.OpenTab && command.session != null && command.session != sessionId -> {
                sessionId = command.session
                ErrorReports.setContextTag(CastRepository.SESSION_TAG, command.session)
            }
            command == CastCommand.Stop && sessionId != null -> {
                sessionId = null
                ErrorReports.removeContextTag(CastRepository.SESSION_TAG)
            }
        }
    }

    /** The only screen that may say what the TV shows */
    private val shownBy = MutableStateFlow<Screen?>(null)

    /**
     * A tab screen opened on the TV. While one tab replaces another both screens are there for a
     * moment, so only the one opened last is listened to.
     */
    fun screenOpened(): Screen = Screen().also { shownBy.value = it }

    /** A tab screen on the TV, which may publish what it shows while it's the one opened last */
    inner class Screen internal constructor() {
        /** Tells the phone [state] is what the TV shows, if this is the screen opened last */
        fun publish(state: CastTvMessage.State) {
            if (shownBy.value === this) latest.value = state
        }

        /** The TV shows no tab, unless another screen has opened since */
        fun close() {
            if (shownBy.compareAndSet(this, null)) latest.value = CastTvMessage.State()
        }
    }

    /** Asks the phone for the content of [tabId], which the TV couldn't load itself */
    suspend fun requestContent(tabId: String) {
        transport.send(CastProtocol.encode(CastTvMessage.NeedsContent(tabId)))
    }

    /** This state with [CastTvMessage.State.progress] and [CastTvMessage.State.position] cleared, to compare states apart from scrolling */
    private fun CastTvMessage.State.withoutScroll() = copy(progress = 0f, position = null)
}
