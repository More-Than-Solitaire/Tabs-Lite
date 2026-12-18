package com.gbros.tabslite.utilities

import platform.Foundation.NSLog

actual object AppLog {
    actual fun v(tag: String, message: String, throwable: Throwable?) = log("V", tag, message, throwable)

    actual fun d(tag: String, message: String, throwable: Throwable?) = log("D", tag, message, throwable)

    actual fun i(tag: String, message: String, throwable: Throwable?) = log("I", tag, message, throwable)

    actual fun w(tag: String, message: String, throwable: Throwable?) = log("W", tag, message, throwable)

    actual fun e(tag: String, message: String, throwable: Throwable?) = log("E", tag, message, throwable)

    /** Writes [message], and [throwable]'s stack trace if given, to NSLog as `level/tag: message` */
    private fun log(level: String, tag: String, message: String, throwable: Throwable?) {
        val text = if (throwable == null) message else "$message\n${throwable.stackTraceToString()}"
        // passing Kotlin strings through NSLog's varargs crashes, so it's one format string with % escaped
        NSLog("$level/$tag: $text".replace("%", "%%"))
    }
}
