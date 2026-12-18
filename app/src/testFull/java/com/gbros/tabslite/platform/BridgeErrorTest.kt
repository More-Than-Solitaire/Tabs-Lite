package com.gbros.tabslite.platform

import java.io.IOException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

/** The code [toBridgeError] gives an SDK failure */
class BridgeErrorTest {
    @Test
    fun aCallThatCouldntReachTheServerIsUnavailable() {
        // as the Functions SDK reports one: its own exception, caused by the network's
        val error = RuntimeException("INTERNAL", UnknownHostException("us-central1-tabslite.cloudfunctions.net"))

        assertEquals("UNAVAILABLE", error.toBridgeError().code)
    }

    @Test
    fun otherFailuresKeepTheirCode() {
        assertEquals("UNKNOWN", RuntimeException("INTERNAL", IOException("unexpected end of stream")).toBridgeError().code)
        assertEquals("INVALID_ARGUMENT", IllegalArgumentException("bad path").toBridgeError().code)
    }
}
