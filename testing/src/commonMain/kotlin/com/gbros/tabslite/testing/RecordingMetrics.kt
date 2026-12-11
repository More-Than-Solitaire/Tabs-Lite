package com.gbros.tabslite.testing

import com.gbros.tabslite.utilities.MetricsSink

/**
 * Keeps the usage metrics the app records, instead of sending them to Sentry
 */
class RecordingMetrics : MetricsSink {
    /**
     * One recorded sample: a count (value 1) or a distribution value
     */
    data class Sample(val name: String, val value: Double, val attributes: Map<String, Any>)

    private val recorded = mutableListOf<Sample>()

    @Synchronized
    override fun count(name: String, attributes: Map<String, Any>) {
        recorded.add(Sample(name, 1.0, attributes))
    }

    @Synchronized
    override fun distribution(name: String, value: Double, unit: String?, attributes: Map<String, Any>) {
        recorded.add(Sample(name, value, attributes))
    }

    /**
     * The samples of the metric [name], oldest first
     */
    @Synchronized
    fun named(name: String): List<Sample> = recorded.filter { it.name == name }

    @Synchronized
    fun clear() = recorded.clear()
}
