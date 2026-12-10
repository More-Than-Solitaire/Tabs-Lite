package com.gbros.tabslite.utilities

/**
 * The app's logger, so shared code doesn't depend on a platform's logging API. On Android it
 * writes to logcat; on iOS to the unified log.
 *
 * On Android, warnings and errors still reach Sentry as logs: the Sentry Gradle plugin's logcat
 * instrumentation rewrites the `Log` calls in the Android implementation (as it does every `Log`
 * call in the app and its modules) to also record them in Sentry, with the tag passed in.
 */
expect object AppLog {
    fun v(tag: String, message: String, throwable: Throwable? = null)

    fun d(tag: String, message: String, throwable: Throwable? = null)

    fun i(tag: String, message: String, throwable: Throwable? = null)

    fun w(tag: String, message: String, throwable: Throwable? = null)

    fun e(tag: String, message: String, throwable: Throwable? = null)
}
