package com.gbros.tabslite.platform

import com.gbros.tabslite.data.cast.LineConnection
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.IOException
import java.net.Socket

/** Lines of text over an open [socket]; collecting [lines] ends the connection when it stops */
internal class SocketLineConnection(private val socket: Socket) : LineConnection {
    /** Keeps two messages from being written into each other */
    private val writing = Mutex()

    override val lines: Flow<String> = callbackFlow {
        launch(Dispatchers.IO) {
            try {
                val reader = socket.getInputStream().bufferedReader()
                while (true) send(readLine(reader) ?: break)
            } catch (ex: IOException) {
                // closed here, or the other side went away or silent
                AppLog.i(TAG, "The cast connection ended: ${ex.message}")
            }
            channel.close()
        }
        // cancelling doesn't interrupt a read, only closing the socket does: without this a new phone would wait for the last one to leave
        awaitClose { this@SocketLineConnection.close() }
    }

    /** The next line, or null at the end or if it's longer than anything the apps send, as from something else on the network */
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
            AppLog.i(TAG, "Couldn't close the cast connection: ${ex.message}")
        }
    }

    private companion object {
        /** The longest line read, in characters: more than the longest message a phone sends (64 KB before its letters are escaped) */
        const val MAX_LINE_LENGTH = 400_000
    }
}
