package com.gbros.tabslite.platform

import com.gbros.tabslite.data.cast.LaunchedTvs
import com.gbros.tabslite.data.cast.LineConnection
import com.gbros.tabslite.data.cast.LineServer
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference

/**
 * Takes phones' connections on the Fire TV app's [port] while [onScreen], and ends the last one when the app leaves the
 * screen. Only the amazon flavor uses it; it's here so the full flavor's tests can run it.
 */
internal class SocketLineServer(
    /** Whether the app is on the TV's screen */
    private val onScreen: Flow<Boolean>,
    /** The TCP port to listen on, which phones expect to be [LaunchedTvs.PORT] */
    private val port: Int = LaunchedTvs.PORT,
) : LineServer {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun connections(): Flow<LineConnection> = onScreen.distinctUntilChanged().flatMapLatest { on ->
        if (!on) return@flatMapLatest emptyFlow()
        listen().retryWhen { ex, _ ->
            // the port may still be held for a moment by the app's last run
            (ex is IOException).also {
                if (it) {
                    AppLog.w(TAG, "Can't take cast connections; trying again", ex)
                    delay(RETRY_MS)
                }
            }
        }
    }

    /** The connections made until it's cancelled, which ends the last one too; throws [IOException] if it can't listen */
    private fun listen(): Flow<LineConnection> = callbackFlow {
        val server = ServerSocket()
        val latest = AtomicReference<LineConnection?>()
        launch(Dispatchers.IO) {
            try {
                server.reuseAddress = true
                server.bind(InetSocketAddress(port))
                while (true) {
                    val socket = server.accept().apply {
                        tcpNoDelay = true
                        // so a phone that left the Wi-Fi without a word doesn't stay connected
                        keepAlive = true
                    }
                    val connection = SocketLineConnection(socket)
                    latest.set(connection)
                    if (trySend(connection).isFailure) connection.close()
                }
            } catch (ex: IOException) {
                // closed below, as the app left the screen
                if (isActive) close(ex)
            }
        }
        awaitClose {
            server.close()
            latest.get()?.close()
        }
    }

    private companion object {
        /** How long to wait before listening again after it failed, in ms */
        const val RETRY_MS = 2_000L
    }
}
