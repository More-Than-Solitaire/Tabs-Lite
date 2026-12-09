package com.gbros.tabslite.utilities

import android.util.Log
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import io.sentry.Sentry
import io.sentry.SentryLevel
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CancellationException

/**
 * Reports unexpected failures to Sentry as issues. Expected failures (no internet, a cancelled
 * coroutine) are only logged, so issues stay about bugs.
 *
 * Each report has a `what` tag naming the operation that failed, which stays the same whatever
 * the message says, so issues can be searched and alerted on by it. Never put search queries,
 * emails or account IDs in a message or tag; tab and playlist IDs are fine.
 */
object ErrorReports {
    private const val TAG = "ErrorReports"

    /**
     * Whether [error], or anything that caused it, is an expected failure that isn't worth an issue
     */
    fun isExpected(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(MAX_CAUSES).any(::isExpectedCause)

    private fun isExpectedCause(error: Throwable): Boolean = when (error) {
        is CancellationException,
        is NoInternetException,
        is UnknownHostException,
        is ConnectException,
        is SocketTimeoutException,
        is FirebaseNetworkException,
        -> true
        is FirebaseFirestoreException -> error.code == FirebaseFirestoreException.Code.UNAVAILABLE
        else -> false
    }

    /**
     * Log [ex] as an error and, unless it's [expected][isExpected], report it to Sentry.
     *
     * @param what the operation that failed, e.g. "tab.load"
     * @param tags extra searchable context, e.g. `tab_id`
     */
    fun unexpected(logTag: String, message: String, ex: Throwable, what: String, tags: Map<String, String> = emptyMap()) {
        Log.e(logTag, message, ex)
        if (isExpected(ex)) return
        capture {
            Sentry.captureException(ex) { scope ->
                scope.setTag("what", what)
                tags.forEach { (key, value) -> scope.setTag(key, value) }
            }
        }
    }

    /**
     * Log and report something that shouldn't happen but didn't throw, as one warning issue per
     * [what] whatever the message says.
     */
    fun problem(logTag: String, message: String, what: String, tags: Map<String, String> = emptyMap()) {
        Log.e(logTag, message)
        capture {
            Sentry.captureMessage(message, SentryLevel.WARNING) { scope ->
                scope.setTag("what", what)
                tags.forEach { (key, value) -> scope.setTag(key, value) }
                scope.setFingerprint(listOf("problem", what))
            }
        }
    }

    /**
     * Tags for a report, leaving out those whose value is null
     */
    fun tags(vararg tags: Pair<String, Any?>): Map<String, String> =
        tags.mapNotNull { (key, value) -> value?.let { key to it.toString() } }.toMap()

    /**
     * [text] with search queries in ultimate-guitar.com URLs (`title=`, `q=`) replaced, since
     * network errors often quote the URL they failed on
     */
    fun scrub(text: String): String = SEARCH_PARAMETER.replace(text, "$1[query]")

    private val SEARCH_PARAMETER = Regex("""([?&](?:title|q)=)[^&\s'"]*""")

    internal inline fun capture(report: () -> Unit) {
        try {
            report()
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't report to Sentry: ${ex.message}", ex)
        }
    }

    private const val MAX_CAUSES = 10
}
