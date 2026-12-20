package com.gbros.tabslite.platform

import io.sentry.SentryEvent

/**
 * Recognizes crashes in code that a tool injected into the app's process (Frida, on rooted or
 * instrumented devices), which aren't the app's bugs and which it can't fix
 */
object InjectedCode {
    /** Parts of a native library's path that only injected tools' libraries have, in lower case */
    private val INJECTED_LIBRARIES = listOf("frida-agent", "frida-gadget")

    /** Whether any of [event]'s exceptions or threads ran through an injected library */
    fun isInjected(event: SentryEvent): Boolean {
        val frames = event.exceptions.orEmpty().flatMap { it.stacktrace?.frames.orEmpty() } +
            event.threads.orEmpty().flatMap { it.stacktrace?.frames.orEmpty() }
        return frames.any { frame ->
            val library = frame.`package`?.lowercase() ?: return@any false
            INJECTED_LIBRARIES.any { it in library }
        }
    }
}
