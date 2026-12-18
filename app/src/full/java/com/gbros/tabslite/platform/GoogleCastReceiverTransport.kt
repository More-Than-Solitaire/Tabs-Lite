package com.gbros.tabslite.platform

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.gbros.tabslite.data.cast.CastProtocol
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.google.android.gms.cast.tv.CastReceiverContext
import com.google.android.gms.cast.tv.SenderDisconnectedEventInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The TV app's end of the Cast channel, over Cast Connect's receiver library. The receiver runs
 * while the app is on screen, so a phone's session finds the app ready to talk.
 */
class GoogleCastReceiverTransport(context: Context) : CastReceiverTransport {
    /** The phones' messages, as they arrive */
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incomingCommands: Flow<String> = _incoming.asSharedFlow()

    /** Emits each time a phone connects */
    private val _senderConnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val senderConnected: Flow<Unit> = _senderConnected.asSharedFlow()

    /** Backs [anySenderConnected] */
    private val _anySenderConnected = MutableStateFlow(false)
    override val anySenderConnected: Flow<Boolean> = _anySenderConnected.asStateFlow()

    /** Cast Connect's receiver, running while the app is in the foreground */
    private val receiver: CastReceiverContext

    init {
        CastReceiverContext.initInstance(context.applicationContext)
        receiver = CastReceiverContext.getInstance()
        receiver.setMessageReceivedListener(CastProtocol.NAMESPACE) { _, _, text -> _incoming.tryEmit(text) }
        receiver.registerEventCallback(object : CastReceiverContext.EventCallback() {
            override fun onSenderConnected(senderInfo: com.google.android.gms.cast.tv.SenderInfo) {
                _anySenderConnected.value = true
                _senderConnected.tryEmit(Unit)
            }

            override fun onSenderDisconnected(eventInfo: SenderDisconnectedEventInfo) {
                // the list may still have the phone that's leaving
                val leaving = eventInfo.senderInfo.senderId
                _anySenderConnected.value = receiver.senders.any { it.senderId != leaving }
            }
        })
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = receiver.start()
            override fun onStop(owner: LifecycleOwner) = receiver.stop()
        })
    }

    override suspend fun send(message: String) = withContext(Dispatchers.Main.immediate) {
        receiver.senders.forEach { receiver.sendMessage(CastProtocol.NAMESPACE, it.senderId, message) }
    }
}
