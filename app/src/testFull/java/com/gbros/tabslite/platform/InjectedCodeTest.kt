package com.gbros.tabslite.platform

import io.sentry.SentryEvent
import io.sentry.protocol.SentryException
import io.sentry.protocol.SentryStackFrame
import io.sentry.protocol.SentryStackTrace
import io.sentry.protocol.SentryThread
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which crashes [InjectedCode] recognizes as an injected tool's */
class InjectedCodeTest {
    /** A stack trace of frames in these native libraries */
    private fun stackTrace(vararg libraries: String) = SentryStackTrace(libraries.map { SentryStackFrame().apply { `package` = it } })

    /** A native crash in these libraries, as Sentry's signal handler reports one */
    private fun nativeCrash(vararg libraries: String) = SentryEvent().apply {
        exceptions = listOf(SentryException().apply { type = "SIGSEGV"; stacktrace = stackTrace(*libraries) })
    }

    @Test
    fun aCrashInFridaIsInjected() {
        assertTrue(InjectedCode.isInjected(nativeCrash("/memfd:frida-agent-64.so (deleted)", "/apex/com.android.art/lib64/libart.so")))
    }

    @Test
    fun aThreadInFridaIsInjected() {
        val event = SentryEvent().apply {
            threads = listOf(SentryThread().apply { stacktrace = stackTrace("/data/local/tmp/libFrida-Gadget.so") })
        }

        assertTrue(InjectedCode.isInjected(event))
    }

    @Test
    fun aCrashInTheAppOrAndroidIsNotInjected() {
        assertFalse(InjectedCode.isInjected(nativeCrash("/apex/com.android.art/lib64/libart.so", "/data/app/com.gbros.tabslite/lib/arm64/libsentry.so")))
        assertFalse(InjectedCode.isInjected(SentryEvent(IllegalStateException("Must be called from the main thread."))))
    }
}
