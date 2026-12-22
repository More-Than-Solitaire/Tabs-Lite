package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.AccountsUnavailableException
import com.gbros.tabslite.data.firebase.FirebaseBridgeException
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException

/**
 * Expected failures (no internet, a cancelled coroutine) are only logged, so issues stay about bugs.
 * Never put search queries, emails or account IDs in a message or tag; tab and playlist IDs are fine. Which account
 * a report comes from is only told with [setAccount].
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

    /** Says which account later errors and logs come from: its ID while signed in, or null when signed out */
    fun setAccount(accountId: String?) {
        if (accountId != null) seenAccountIds.update { it + accountId }
        capture { reporter.setUser(accountId) }
    }

    /** The accounts signed in since the app started, for [scrub]: Firestore still warns about one's documents after it signs out */
    private val seenAccountIds = MutableStateFlow<Set<String>>(emptySet())

    /** Tags for a report, leaving out those whose value is null */
    fun tags(vararg tags: Pair<String, Any?>): Map<String, String> =
        tags.mapNotNull { (key, value) -> value?.let { key to it.toString() } }.toMap()

    /**
     * [text] without search queries, which network errors quote in the tabslite.com URL they failed on, and account IDs,
     * which Firestore's warnings and errors quote in the paths and queries that failed.
     */
    fun scrub(text: String): String {
        val withoutQueries = SEARCH_PARAMETER.replace(text, "$1[query]")
        val withoutPaths = ACCOUNT_PATH.replace(withoutQueries, "$1[account]")
        return seenAccountIds.value.fold(withoutPaths) { scrubbed, accountId -> scrubbed.replace(accountId, "[account]") }
    }

    /** A Firestore path up to the account ID in it: collections with a document per account, and per-account ones under a tab or playlist */
    private val ACCOUNT_PATH = Regex("""\b((?:entitlements|users|notes|ratings|reviewPrompts|stripeCustomers|(?:tabs|playlists)/[^/\s]+/(?:edits|access))/)[^/\s,;:)\]'"]+""")

    /** The query parameter of a search or suggestions URL (`q`), with its value */
    private val SEARCH_PARAMETER = Regex("""([?&]q=)[^&\s'"]*""")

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
