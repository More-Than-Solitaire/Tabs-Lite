package com.gbros.tabslite.platform

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/** [SocketLineConnection] over a real socket on this computer */
@RunWith(RobolectricTestRunner::class)
class SocketLineConnectionTest {
    @Test
    fun carriesLinesBothWaysUntilTheOtherSideCloses() = runBlocking {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val connection = SocketLineConnection(Socket(server.inetAddress, server.localPort))
            server.accept().use { tv ->
                assertTrue(connection.send("open"))
                assertEquals("open", tv.getInputStream().bufferedReader().readLine())
                // an unfinished line isn't a message
                tv.getOutputStream().write("one\n\ntwo\nthr".toByteArray())
            }
            assertEquals(listOf("one", "", "two"), connection.lines.toList())
            connection.close()
            assertFalse(connection.send("late"))
        }
    }
}
