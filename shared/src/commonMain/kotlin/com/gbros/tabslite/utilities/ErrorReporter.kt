package com.gbros.tabslite.utilities

/** Shared code calls [ErrorReports] and [ChordFetchReports], never this. */
interface ErrorReporter {
    /** Reports [error], with [tags] and [extras] */
    fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>)

    /** Reports a warning [message] for something that didn't throw, grouped by [fingerprint] */
    fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>)

    /** Tags every later report with [key] = [value] */
    fun setTag(key: String, value: String) = Unit

    /** Stops tagging later reports with [key] */
    fun removeTag(key: String) = Unit

    /** Names the account later errors and logs come from by its [accountId] alone, or no account for null; never sent with metrics or traces */
    fun setUser(accountId: String?) = Unit

    /**
     * For expected failures of a platform library (e.g. Firebase being offline), which
     * [ErrorReports.isExpected] can't know about
     */
    fun isExpected(error: Throwable): Boolean = false

    /** Reports nothing: the default [ErrorReports.reporter] */
    object None : ErrorReporter {
        override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) = Unit

        override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) = Unit
    }
}

/** Attribute values are a [String], [Boolean], [Int] or [Double]. */
interface MetricsSink {
    /** Counts one occurrence of the metric [name] */
    fun count(name: String, attributes: Map<String, Any>)

    /** [unit] is e.g. [UNIT_MILLISECOND], or null for a plain number. */
    fun distribution(name: String, value: Double, unit: String?, attributes: Map<String, Any>)

    /** Records nothing: the default [UsageMetrics.sink] */
    object None : MetricsSink {
        override fun count(name: String, attributes: Map<String, Any>) = Unit

        override fun distribution(name: String, value: Double, unit: String?, attributes: Map<String, Any>) = Unit
    }

    companion object {
        /** The [distribution] unit for milliseconds */
        const val UNIT_MILLISECOND = "millisecond"
        /** The [distribution] unit for seconds */
        const val UNIT_SECOND = "second"

        /** The [distribution] unit for percentages, 0 to 100 */
        const val UNIT_PERCENT = "percent"
    }
}
