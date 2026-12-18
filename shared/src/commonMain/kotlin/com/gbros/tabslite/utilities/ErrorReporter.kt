package com.gbros.tabslite.utilities

/**
 * Where [ErrorReports], [ChordFetchReports] and [UsageMetrics] send what they record: Sentry, in
 * the Android app (set on start by the app). Shared code calls those objects, never this.
 */
interface ErrorReporter {
    /**
     * Create an issue for [error]
     *
     * @param tags searchable context, including the stable `what` tag
     * @param extras unsearchable context
     */
    fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>)

    /**
     * Create a warning issue for something that didn't throw, grouped by [fingerprint]
     */
    fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>)

    /**
     * Tag every later report with [key] = [value] (e.g. whether someone is signed in)
     */
    fun setTag(key: String, value: String) = Unit

    /**
     * Stop tagging later reports with [key]
     */
    fun removeTag(key: String) = Unit

    /**
     * Whether [error] is an expected failure of a platform library (e.g. Firebase being
     * offline), which [ErrorReports.isExpected] can't know about
     */
    fun isExpected(error: Throwable): Boolean = false

    /**
     * Reports nothing: the default until the app sets its reporter, and in tests
     */
    object None : ErrorReporter {
        override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) = Unit

        override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) = Unit
    }
}

/**
 * Where [UsageMetrics] sends its samples. Attribute values are a [String], [Boolean], [Int] or
 * [Double]. The platform adds its own device and window attributes.
 */
interface MetricsSink {
    fun count(name: String, attributes: Map<String, Any>)

    /**
     * @param unit e.g. [UNIT_MILLISECOND], or null for a plain number
     */
    fun distribution(name: String, value: Double, unit: String?, attributes: Map<String, Any>)

    /**
     * Records nothing: the default until the app sets its sink, and in tests
     */
    object None : MetricsSink {
        override fun count(name: String, attributes: Map<String, Any>) = Unit

        override fun distribution(name: String, value: Double, unit: String?, attributes: Map<String, Any>) = Unit
    }

    companion object {
        const val UNIT_MILLISECOND = "millisecond"
        const val UNIT_SECOND = "second"
    }
}
