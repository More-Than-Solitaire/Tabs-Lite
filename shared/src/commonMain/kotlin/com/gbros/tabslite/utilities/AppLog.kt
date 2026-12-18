package com.gbros.tabslite.utilities

/**
 * On Android, warnings and errors reach Sentry as logs: the Sentry Gradle plugin's logcat
 * instrumentation rewrites the `Log` calls in the Android implementation to also record them.
 */
expect object AppLog {
    /** Logs [message], and [throwable] if given, at verbose level */
    fun v(tag: String, message: String, throwable: Throwable? = null)

    /** Logs [message], and [throwable] if given, at debug level */
    fun d(tag: String, message: String, throwable: Throwable? = null)

    /** Logs [message], and [throwable] if given, at info level */
    fun i(tag: String, message: String, throwable: Throwable? = null)

    /** Logs [message], and [throwable] if given, at warning level */
    fun w(tag: String, message: String, throwable: Throwable? = null)

    /** Logs [message], and [throwable] if given, at error level */
    fun e(tag: String, message: String, throwable: Throwable? = null)
}
