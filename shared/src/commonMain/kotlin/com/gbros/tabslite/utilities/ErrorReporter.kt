package com.gbros.tabslite.utilities

/** Shared code calls [ErrorReports] and [ChordFetchReports], never this. */
interface ErrorReporter {
    fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>)

    fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>)

    fun setTag(key: String, value: String) = Unit

    fun removeTag(key: String) = Unit

    /**
     * For expected failures of a platform library (e.g. Firebase being offline), which
     * [ErrorReports.isExpected] can't know about
     */
    fun isExpected(error: Throwable): Boolean = false

    object None : ErrorReporter {
        override fun captureException(error: Throwable, tags: Map<String, String>, extras: Map<String, String>) = Unit

        override fun captureWarning(message: String, tags: Map<String, String>, fingerprint: List<String>) = Unit
    }
}

/** Attribute values are a [String], [Boolean], [Int] or [Double]. */
interface MetricsSink {
    fun count(name: String, attributes: Map<String, Any>)

    /** [unit] is e.g. [UNIT_MILLISECOND], or null for a plain number. */
    fun distribution(name: String, value: Double, unit: String?, attributes: Map<String, Any>)

    object None : MetricsSink {
        override fun count(name: String, attributes: Map<String, Any>) = Unit

        override fun distribution(name: String, value: Double, unit: String?, attributes: Map<String, Any>) = Unit
    }

    companion object {
        const val UNIT_MILLISECOND = "millisecond"
        const val UNIT_SECOND = "second"
    }
}
