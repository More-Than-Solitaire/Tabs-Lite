package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.AccountsUnavailableException
import com.gbros.tabslite.data.firebase.FirebaseBridgeException
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException

/**
 * Expected failures (no internet, a cancelled coroutine) are only logged, so issues stay about bugs.
 * Never put search queries, emails or account IDs in a message or tag; tab and playlist IDs are fine.
 */
object ErrorReports {
    /** Where reports go; the full edition sets it when the app starts */
    @Volatile
    var reporter: ErrorReporter = ErrorReporter.None

    /** Whether reports go anywhere: false while [reporter] is [ErrorReporter.None] */
    val isReporting: Boolean get() = reporter !== ErrorReporter.None

    /** Checks the causes too. */
    fun isExpected(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(MAX_CAUSES).any(::isExpectedCause)

    /** Whether [error] itself, not its causes, is an expected failure */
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
     * [what] names the operation that failed (e.g. "tab.load"), the same whatever the message says,
     * so issues can be searched and alerted on by it.
     */
    fun unexpected(logTag: String, message: String, ex: Throwable, what: String, tags: Map<String, String> = emptyMap()) {
        AppLog.e(logTag, message, ex)
        if (isExpected(ex)) return
        capture { reporter.captureException(ex, tags + ("what" to what), emptyMap()) }
    }

    /** Logs and reports something that shouldn't happen but didn't throw, as one warning issue per [what] */
    fun problem(logTag: String, message: String, what: String, tags: Map<String, String> = emptyMap()) {
        AppLog.e(logTag, message)
        capture { reporter.captureWarning(message, tags + ("what" to what), listOf("problem", what)) }
    }

    /** Never use it for who someone is. */
    fun setContextTag(key: String, value: String) {
        capture { reporter.setTag(key, value) }
    }

    /** Stops tagging later reports with [key], which [setContextTag] set */
    fun removeContextTag(key: String) {
        capture { reporter.removeTag(key) }
    }

    /** Tags for a report, leaving out those whose value is null */
    fun tags(vararg tags: Pair<String, Any?>): Map<String, String> =
        tags.mapNotNull { (key, value) -> value?.let { key to it.toString() } }.toMap()

    /** Network errors often quote the ultimate-guitar.com URL they failed on, with the search query. */
    fun scrub(text: String): String = SEARCH_PARAMETER.replace(text, "$1[query]")

    /** A search or suggestion query parameter in an ultimate-guitar.com URL, with its value */
    private val SEARCH_PARAMETER = Regex("""([?&](?:$UG_SEARCH_QUERY_PARAMETER|$UG_SUGGESTION_QUERY_PARAMETER)=)[^&\s'"]*""")

    /** Runs [report], logging instead of throwing if it fails */
    fun capture(report: () -> Unit) {
        try {
            report()
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't report the error: ${ex.message}", ex)
        }
    }

    /** How many of an error's chain of causes [isExpected] checks, counting the error */
    private const val MAX_CAUSES = 10
}
