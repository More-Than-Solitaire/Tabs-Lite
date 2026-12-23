package com.gbros.tabslite.platform

import android.content.Context
import com.gbros.tabslite.data.cast.LineConnection
import com.gbros.tabslite.data.cast.LineConnector
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/** Connects to TVs with TCP sockets, on the Wi-Fi even when a VPN is on */
class SocketLineConnector(context: Context) : LineConnector {
    /** The application context, which outlives every screen */
    private val app = context.applicationContext

    override suspend fun connect(host: String, port: Int): LineConnection? {
        val socket = Socket()
        return try {
            withContext(Dispatchers.IO) {
                lan(app)?.bindSocket(socket)
                socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                socket.tcpNoDelay = true
                socket.soTimeout = SILENCE_TIMEOUT_MS
                SocketLineConnection(socket)
            }
        } catch (ex: IOException) {
            // the app isn't open there yet
            AppLog.i(TAG, "No answer from the TV: ${ex.message}")
            socket.close()
            null
        } catch (ex: CancellationException) {
            // withContext drops its result when the session ended meanwhile, so nobody else would close it
            socket.close()
            throw ex
        }
    }

    private companion object {
        /** How long a TV may take to answer, in ms; one on the same Wi-Fi does at once */
        const val CONNECT_TIMEOUT_MS = 2_000

        /** How long the TV may say nothing before it's taken for gone, in ms; it sends something every 3 seconds */
        const val SILENCE_TIMEOUT_MS = 12_000
    }
}
