package com.gbros.tabslite.utilities

import android.util.Log

/**
 * The app's logger, so code that logs doesn't depend on `android.util.Log` and can later move to a
 * Kotlin Multiplatform source set unchanged. On Android it writes to logcat.
 *
 * Warnings and errors still reach Sentry as logs: the Sentry Gradle plugin's logcat
 * instrumentation rewrites the `Log` calls below (as it does every `Log` call in the app) to also
 * record them in Sentry, with the tag passed in.
 */
object AppLog {
    fun v(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable == null) Log.v(tag, message) else Log.v(tag, message, throwable)
    }

    fun d(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable == null) Log.d(tag, message) else Log.d(tag, message, throwable)
    }

    fun i(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable == null) Log.i(tag, message) else Log.i(tag, message, throwable)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable == null) Log.w(tag, message) else Log.w(tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable == null) Log.e(tag, message) else Log.e(tag, message, throwable)
    }
}
