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
        // the message is an argument, not the format, so a % in it is printed as it is
        NSLog("%@/%@: %@", level, tag, text)
    }
}
