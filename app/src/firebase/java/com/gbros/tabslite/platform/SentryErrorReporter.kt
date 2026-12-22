package com.gbros.tabslite.platform

import com.gbros.tabslite.utilities.ErrorReporter
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import io.sentry.Sentry
import io.sentry.SentryLevel
import io.sentry.protocol.User

/**
 * Sends [com.gbros.tabslite.utilities.ErrorReports] and
 * [com.gbros.tabslite.utilities.ChordFetchReports] to Sentry as issues
 */
object SentryErrorReporter : ErrorReporter {
    override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) {
        Sentry.captureException(error) { scope ->
            tags.forEach { (key, value) -> scope.setTag(key, value) }
            extras.forEach { (key, value) -> scope.setExtra(key, value) }
        }
    }

    override fun setTag(key: String, value: String) {
        Sentry.configureScope { scope -> scope.setTag(key, value) }
    }

    override fun removeTag(key: String) {
        Sentry.configureScope { scope -> scope.removeTag(key) }
    }

    override fun setUser(accountId: String?) {
        // the ID alone; [SentryAccount] takes it off what isn't an error or a log
        Sentry.setUser(accountId?.let { id -> User().apply { this.id = id } })
    }

    override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) {
        Sentry.captureMessage(message, SentryLevel.WARNING) { scope ->
            tags.forEach { (key, value) -> scope.setTag(key, value) }
            scope.setFingerprint(fingerprint)
        }
    }

    /**
     * Firebase couldn't reach its servers
     */
    override fun isExpected(error: Throwable): Boolean = when (error) {
        is FirebaseNetworkException -> true
        is FirebaseFirestoreException -> error.code == FirebaseFirestoreException.Code.UNAVAILABLE
        else -> false
    }
}
