package com.gbros.tabslite.platform

import android.content.Context
import com.gbros.tabslite.data.cast.LineConnection
import com.gbros.tabslite.data.cast.LineConnector
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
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

/** Lines of text over an open [socket] */
internal class SocketLineConnection(private val socket: Socket) : LineConnection {
    /** Keeps two messages from being written into each other */
    private val writing = Mutex()

    override val lines: Flow<String> = flow {
        try {
            val reader = socket.getInputStream().bufferedReader()
            while (true) emit(readLine(reader) ?: break)
        } catch (ex: IOException) {
            // closed here, or the TV went away or silent
            AppLog.i(TAG, "The connection to the TV ended: ${ex.message}")
        }
    }.flowOn(Dispatchers.IO)

    /** The next line, or null at the end or if it's longer than anything the TV app sends, as from something else on the network */
    private fun readLine(reader: BufferedReader): String? {
        val line = StringBuilder()
        while (line.length < MAX_LINE_LENGTH) {
            val c = reader.read()
            if (c < 0) return null
            if (c == '\n'.code) return line.toString()
            line.append(c.toChar())
        }
        return null
    }

    override suspend fun send(line: String): Boolean = withContext(Dispatchers.IO) {
        writing.withLock {
            try {
                socket.getOutputStream().run {
                    write((line + "\n").toByteArray())
                    flush()
                }
                true
            } catch (_: IOException) {
                false
            }
        }
    }

    override fun close() {
        try {
            socket.close()
        } catch (ex: IOException) {
            AppLog.i(TAG, "Couldn't close the connection to the TV: ${ex.message}")
        }
    }

    private companion object {
        /** The longest line read, in characters */
        const val MAX_LINE_LENGTH = 200_000
    }
}
