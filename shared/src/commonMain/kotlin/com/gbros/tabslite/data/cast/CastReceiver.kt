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
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

/**
 * The TV's end of the Cast channel: Google Cast Connect on the full edition (`app/src/full`),
 * nothing in the foss edition. Like [CastTransport], it carries the JSON of [CastProtocol] as text.
 */
interface CastReceiverTransport {
    /** Text the phone sent */
    val incomingCommands: Flow<String>

    /** Emits when a phone starts (or restarts) a session with this app */
    val senderConnected: Flow<Unit>

    suspend fun send(message: String)
}

/** For builds without casting: nothing ever arrives */
object NoCastReceiverTransport : CastReceiverTransport {
    override val incomingCommands: Flow<String> = emptyFlow()
    override val senderConnected: Flow<Unit> = emptyFlow()
    override suspend fun send(message: String) = Unit
}

/**
 * The TV app as the phone's remote controls it: [commands] are what the phone asked for, and
 * [publish] tells the phone what the TV shows. The TV is authoritative, so the phone follows
 * whatever is published last. Changes that are only how far the tab is scrolled or which chord is
 * playing are sent at most every [stateIntervalMs]; every other change as soon as that allows.
 */
class CastReceiver(
    private val transport: CastReceiverTransport,
    scope: CoroutineScope,
    private val stateIntervalMs: Long = 200,
) {
    private val _commands = MutableSharedFlow<CastCommand>(extraBufferCapacity = 32)

    /** What the phone asked for, in order. Unknown commands (from a newer app) are left out. */
    val commands: SharedFlow<CastCommand> = _commands.asSharedFlow()

    private val _pendingOpen = MutableStateFlow<CastCommand.OpenTab?>(null)

    /**
     * The latest [CastCommand.OpenTab] whose view settings the tab screen hasn't applied yet. The
     * screen for that tab may open after the command arrived, so it can't count on [commands].
     */
    val pendingOpen: StateFlow<CastCommand.OpenTab?> = _pendingOpen.asStateFlow()

    /** The screen showing [open]'s tab has applied its settings */
    fun openApplied(open: CastCommand.OpenTab) {
        _pendingOpen.compareAndSet(open, null)
    }

    private val latest = MutableStateFlow<CastTvMessage.State?>(null)

    init {
        scope.launch {
            transport.incomingCommands.collect { text ->
                when (val command = CastProtocol.decodeCommand(text)) {
                    null, CastCommand.Unknown -> Unit
                    else -> {
                        if (command is CastCommand.OpenTab) _pendingOpen.value = command
                        else if (command == CastCommand.Stop) _pendingOpen.value = null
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

    /** The phone's cast session this TV's error reports are tagged with, or null */
    @Volatile var sessionId: String? = null
        private set

    /**
     * Tag the TV's error reports with the phone's session ([CastRepository.SESSION_TAG]) until it
     * stops, so they can be found with what the phone reported. A phone whose cast session ended
     * without saying stop leaves it until the next session replaces it.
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

    /** The tab screen that's open, the only one that may say what the TV shows */
    private val shownBy = MutableStateFlow<Screen?>(null)

    /**
     * A tab screen opened on the TV. While one tab replaces another both screens are there for a
     * moment, so only the one opened last is listened to.
     */
    fun screenOpened(): Screen = Screen().also { shownBy.value = it }

    inner class Screen internal constructor() {
        /** Tell the phone what the TV shows now */
        fun publish(state: CastTvMessage.State) {
            if (shownBy.value === this) latest.value = state
        }

        /** The screen closed: the TV shows no tab, unless another screen has opened since */
        fun close() {
            if (shownBy.compareAndSet(this, null)) latest.value = CastTvMessage.State()
        }
    }

    /** Ask the phone for the markup of [tabId], which the TV couldn't load itself */
    suspend fun requestContent(tabId: String) {
        transport.send(CastProtocol.encode(CastTvMessage.NeedsContent(tabId)))
    }

    private fun CastTvMessage.State.withoutScroll() = copy(progress = 0f)
}
