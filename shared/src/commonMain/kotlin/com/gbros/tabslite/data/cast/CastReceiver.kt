package com.gbros.tabslite.data.cast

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
                        _commands.emit(command)
                    }
                }
            }
        }
        scope.launch {
            transport.senderConnected.collect {
                latest.value?.let { transport.send(CastProtocol.encode(it)) }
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

    /** Tell the phone what the TV shows now */
    fun publish(state: CastTvMessage.State) {
        latest.value = state
    }

    /** Ask the phone for the markup of [tabId], which the TV couldn't load itself */
    suspend fun requestContent(tabId: String) {
        transport.send(CastProtocol.encode(CastTvMessage.NeedsContent(tabId)))
    }

    private fun CastTvMessage.State.withoutScroll() = copy(progress = 0f, currentChord = null)
}
