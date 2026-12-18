package com.gbros.tabslite.utilities

/**
 * On Android, warnings and errors reach Sentry as logs: the Sentry Gradle plugin's logcat
 * instrumentation rewrites the `Log` calls in the Android implementation to also record them.
 */
expect object AppLog {
    fun v(tag: String, message: String, throwable: Throwable? = null)

    fun d(tag: String, message: String, throwable: Throwable? = null)

    fun i(tag: String, message: String, throwable: Throwable? = null)

    fun w(tag: String, message: String, throwable: Throwable? = null)

    fun e(tag: String, message: String, throwable: Throwable? = null)
}
