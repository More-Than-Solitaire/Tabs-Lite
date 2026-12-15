package com.gbros.tabslite.data.cast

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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch

/**
 * The phone as a remote for the TV app: sends [CastCommand]s and follows the TV's [tvState].
 * Seeks are sent at most every [seekIntervalMs], the latest one winning, so dragging a progress
 * bar doesn't flood the TV; every other command is sent as it comes.
 */
class CastRepository(
    private val transport: CastTransport,
    private val scope: CoroutineScope,
    private val seekIntervalMs: Long = 100,
) {
    /** Whether this device can cast, to show or hide the feature */
    val available: Boolean get() = transport.available

    val uiState: StateFlow<CastUiState> = transport.connection
        .map {
            when (it) {
                CastConnection.Disconnected -> CastUiState.Idle
                CastConnection.Connecting -> CastUiState.Connecting
                is CastConnection.Connected -> CastUiState.Connected(it.tvName)
                is CastConnection.Failed -> CastUiState.Error(it.message)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, CastUiState.Idle)

    private val _tvState = MutableStateFlow<CastTvMessage.State?>(null)

    /** The TV's latest state, or null when not connected or before it has said anything */
    val tvState: StateFlow<CastTvMessage.State?> = _tvState.asStateFlow()

    private val _tvMessages = MutableSharedFlow<CastTvMessage>(extraBufferCapacity = 16)

    /** Every message the TV sent, e.g. to answer [CastTvMessage.NeedsContent] */
    val tvMessages: SharedFlow<CastTvMessage> = _tvMessages.asSharedFlow()

    private val seeks = MutableSharedFlow<Float>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        scope.launch {
            transport.connection.collect {
                if (it !is CastConnection.Connected) _tvState.value = null
                when (it) {
                    is CastConnection.Connected -> UsageMetrics.castSessionStarted(UsageMetrics.Outcome.SUCCESS)
                    is CastConnection.Failed -> UsageMetrics.castSessionStarted(UsageMetrics.Outcome.ERROR)
                    else -> Unit
                }
            }
        }
        scope.launch {
            transport.incoming.collect { text ->
                when (val message = CastProtocol.decodeTvMessage(text)) {
                    null, CastTvMessage.Unknown -> Unit
                    is CastTvMessage.State -> {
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
        if (uiState.value is CastUiState.Connected) transport.send(CastProtocol.encode(command))
    }

    /** Seek to [percent] (0..1) through the tab, throttled */
    fun seekTo(percent: Float) {
        seeks.tryEmit(percent.coerceIn(0f, 1f))
    }
}
