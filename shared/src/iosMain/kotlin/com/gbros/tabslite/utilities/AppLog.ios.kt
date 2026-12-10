package com.gbros.tabslite.utilities

import platform.Foundation.NSLog

/**
 * Writes to the unified log (visible in Xcode and Console.app) through NSLog
 */
actual object AppLog {
    actual fun v(tag: String, message: String, throwable: Throwable?) = log("V", tag, message, throwable)

    actual fun d(tag: String, message: String, throwable: Throwable?) = log("D", tag, message, throwable)

    actual fun i(tag: String, message: String, throwable: Throwable?) = log("I", tag, message, throwable)

    actual fun w(tag: String, message: String, throwable: Throwable?) = log("W", tag, message, throwable)

    actual fun e(tag: String, message: String, throwable: Throwable?) = log("E", tag, message, throwable)

    private fun log(level: String, tag: String, message: String, throwable: Throwable?) {
        val text = if (throwable == null) message else "$message\n${throwable.stackTraceToString()}"
        // one format string with no arguments (passing Kotlin strings through NSLog's varargs crashes),
        // so any % in the text is escaped
        NSLog("$level/$tag: $text".replace("%", "%%"))
    }
}
