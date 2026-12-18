package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.AccountsUnavailableException
import com.gbros.tabslite.data.firebase.FirebaseBridgeException
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException

/**
 * Reports unexpected failures as issues, to the platform's [reporter] (Sentry on Android).
 * Expected failures (no internet, a cancelled coroutine) are only logged, so issues stay about
 * bugs.
 *
 * Each report has a `what` tag naming the operation that failed, which stays the same whatever
 * the message says, so issues can be searched and alerted on by it. Never put search queries,
 * emails or account IDs in a message or tag; tab and playlist IDs are fine.
 */
object ErrorReports {
    /**
     * Where reports go, set by the app when it starts
     */
    @Volatile
    var reporter: ErrorReporter = ErrorReporter.None

    /**
     * Whether reports are sent anywhere. They aren't in the foss edition.
     */
    val isReporting: Boolean get() = reporter !== ErrorReporter.None

    /**
     * Whether [error], or anything that caused it, is an expected failure that isn't worth an issue
     */
    fun isExpected(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(MAX_CAUSES).any(::isExpectedCause)

    private fun isExpectedCause(error: Throwable): Boolean = NetworkErrors.isOffline(error) || when (error) {
        is CancellationException,
        is NoInternetException,
        is AccountsUnavailableException,
        -> true
        // Firebase on iOS couldn't reach its servers (Android's reporter checks its own exceptions)
        is FirebaseBridgeException -> error.isUnavailable
        else -> reporter.isExpected(error)
    }

    /**
     * Log [ex] as an error and, unless it's [expected][isExpected], report it.
     *
     * @param what the operation that failed, e.g. "tab.load"
     * @param tags extra searchable context, e.g. `tab_id`
     */
    fun unexpected(logTag: String, message: String, ex: Throwable, what: String, tags: Map<String, String> = emptyMap()) {
        AppLog.e(logTag, message, ex)
        if (isExpected(ex)) return
        capture { reporter.captureException(ex, tags + ("what" to what), emptyMap()) }
    }

    /**
     * Log and report something that shouldn't happen but didn't throw, as one warning issue per
     * [what] whatever the message says.
     */
    fun problem(logTag: String, message: String, what: String, tags: Map<String, String> = emptyMap()) {
        AppLog.e(logTag, message)
        capture { reporter.captureWarning(message, tags + ("what" to what), listOf("problem", what)) }
    }

    /**
     * Tag every later report with [key] = [value]. Never use it for who someone is.
     */
    fun setContextTag(key: String, value: String) {
        capture { reporter.setTag(key, value) }
    }

    /**
     * Stop tagging later reports with [key], which [setContextTag] set
     */
    fun removeContextTag(key: String) {
        capture { reporter.removeTag(key) }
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

    private val SEARCH_PARAMETER = Regex("""([?&](?:$UG_SEARCH_QUERY_PARAMETER|$UG_SUGGESTION_QUERY_PARAMETER)=)[^&\s'"]*""")

    fun capture(report: () -> Unit) {
        try {
            report()
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't report the error: ${ex.message}", ex)
        }
    }

    private const val MAX_CAUSES = 10
}
