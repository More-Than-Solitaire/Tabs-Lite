package com.gbros.tabslite.platform

import io.sentry.SentryAttributeType
import io.sentry.SentryBaseEvent
import io.sentry.SentryLogEventAttributeValue
import io.sentry.SentryMetricsEvent
import io.sentry.protocol.User

/**
 * Takes the signed in account off what Sentry sends that isn't an error or a log. The SDK adds it to everything, so
 * anything new it sends needs this too (the privacy policy says the rest doesn't name an account).
 */
object SentryAccount {
    /** The attribute the SDK puts the user's ID in */
    private const val USER_ID = "user.id"

    /** [metric] with the random [installationId] in place of the account, as it has when signed out (METRICS.md counts devices by it) */
    fun removeFrom(metric: SentryMetricsEvent, installationId: String?): SentryMetricsEvent = metric.apply {
        // a copy, since the SDK doesn't promise the map can change
        val others = attributes.orEmpty().filterKeys { !it.startsWith("user.") }
        val installation = installationId?.let { mapOf(USER_ID to SentryLogEventAttributeValue(SentryAttributeType.STRING, it)) }.orEmpty()
        attributes = others + installation
    }

    /** [event] (a trace or feedback) with the random [installationId] in place of the account, as it has when signed out */
    fun <T : SentryBaseEvent> removeFrom(event: T, installationId: String?): T = event.apply {
        user = installationId?.let { id -> User().apply { this.id = id } }
    }
}
