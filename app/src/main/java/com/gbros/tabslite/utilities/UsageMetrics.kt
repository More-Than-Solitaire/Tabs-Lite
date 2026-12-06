package com.gbros.tabslite.utilities

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import io.sentry.Sentry
import io.sentry.SentryAttribute
import io.sentry.SentryAttributes
import io.sentry.metrics.MetricsUnit
import io.sentry.metrics.SentryMetricsParameters
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Anonymous usage metrics sent to Sentry, used to tune the app's defaults (e.g. default zoom
 * level and autoscroll speed) to what people actually use.
 *
 * Every metric sample carries the device's screen size, the current orientation / window width,
 * and the current zoom and autoscroll values, so any of these can be related to each other when
 * querying in Sentry. Never include tab, song, artist or user identifiers here.
 */
object UsageMetrics {

    /**
     * The tab view's display settings at the time a metric is recorded
     */
    data class TabDisplayState(
        val fontSizeSp: Float,
        val defaultFontSizeSp: Float,
        val autoscrollSliderPosition: Float,
        val autoscrollDelayMs: Float,
    )

    /**
     * Flags describing what the user did during one viewing of a tab
     */
    data class TabSessionFlags(
        val zoomChanged: Boolean,
        val zoomRestored: Boolean,
        val autoscrollUsed: Boolean,
        val autoscrollChanged: Boolean,
        val autoscrollRestored: Boolean,
    )

    private var appContext: Context? = null
    private var deviceAttributes: List<SentryAttribute> = emptyList()

    /**
     * Capture static device information. Call once from Application.onCreate.
     */
    fun init(context: Context) {
        try {
            appContext = context.applicationContext
            deviceAttributes = computeDeviceAttributes(context.applicationContext)
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't initialize usage metrics: ${ex.message}", ex)
        }
    }

    //#region tab metrics

    /**
     * The user finished a pinch-zoom gesture on a tab
     */
    fun tabZoomFinished(state: TabDisplayState) {
        distribution("tab.zoom.font_size_sp", state.fontSizeSp.toDouble(), null, state)
    }

    /**
     * The user released the autoscroll speed slider
     */
    fun tabAutoscrollSpeedChanged(state: TabDisplayState) {
        distribution("tab.autoscroll.delay_ms", state.autoscrollDelayMs.toDouble(), MetricsUnit.Duration.MILLISECOND, state)
    }

    /**
     * The user started autoscroll
     */
    fun tabAutoscrollStarted(state: TabDisplayState) {
        count("tab.autoscroll.started", state)
    }

    /**
     * The user left a tab. Records the values they ended up at, one sample per tab viewing.
     */
    fun tabSessionEnded(state: TabDisplayState, flags: TabSessionFlags) {
        val flagAttributes = listOf(
            SentryAttribute.booleanAttribute("zoom_changed", flags.zoomChanged),
            SentryAttribute.booleanAttribute("zoom_restored", flags.zoomRestored),
            SentryAttribute.booleanAttribute("autoscroll_used", flags.autoscrollUsed),
            SentryAttribute.booleanAttribute("autoscroll_changed", flags.autoscrollChanged),
            SentryAttribute.booleanAttribute("autoscroll_restored", flags.autoscrollRestored),
        )
        distribution("tab.session.font_size_sp", state.fontSizeSp.toDouble(), null, state, flagAttributes)
        if (flags.autoscrollUsed) {
            distribution("tab.session.autoscroll_delay_ms", state.autoscrollDelayMs.toDouble(), MetricsUnit.Duration.MILLISECOND, state, flagAttributes)
        }
    }

    //#endregion

    //#region tuner metrics

    /**
     * The tuner started listening to the microphone
     *
     * @param instrument The [com.gbros.tabslite.data.tuner.TunerInstrument] name
     * @param mode The [com.gbros.tabslite.data.tuner.TunerMode] name
     */
    fun tunerSessionStarted(instrument: String, mode: String, isCustomTuning: Boolean) {
        tunerMetric("tuner.session.started", 1.0, null, isCount = true, listOf(
            SentryAttribute.stringAttribute("instrument", instrument),
            SentryAttribute.stringAttribute("mode", mode),
            SentryAttribute.booleanAttribute("custom_tuning", isCustomTuning),
        ))
    }

    /**
     * The user left the tuner screen after it had started listening
     */
    fun tunerSessionEnded(durationMs: Long, stringsTuned: Int, instrument: String, mode: String) {
        val attributes = listOf(
            SentryAttribute.stringAttribute("instrument", instrument),
            SentryAttribute.stringAttribute("mode", mode),
        )
        tunerMetric("tuner.session.duration_ms", durationMs.toDouble(), MetricsUnit.Duration.MILLISECOND, isCount = false, attributes)
        tunerMetric("tuner.session.strings_tuned", stringsTuned.coerceAtMost(MAX_REPORTED_STRINGS).toDouble(), null, isCount = false, attributes)
    }

    /**
     * The user answered the tuner's microphone permission request
     */
    fun tunerPermissionResult(granted: Boolean) {
        tunerMetric("tuner.permission", 1.0, null, isCount = true, listOf(
            SentryAttribute.stringAttribute("result", if (granted) "granted" else "denied"),
        ))
    }

    /**
     * The user saved a custom tuning
     */
    fun tunerCustomTuningSaved(instrument: String, isNew: Boolean) {
        tunerMetric("tuner.custom_tuning.saved", 1.0, null, isCount = true, listOf(
            SentryAttribute.stringAttribute("instrument", instrument),
            SentryAttribute.booleanAttribute("new", isNew),
        ))
    }

    /**
     * The user played a reference tone
     */
    fun tunerReferenceTonePlayed(instrument: String) {
        tunerMetric("tuner.reference_tone.played", 1.0, null, isCount = true, listOf(
            SentryAttribute.stringAttribute("instrument", instrument),
        ))
    }

    private fun tunerMetric(name: String, value: Double, unit: String?, isCount: Boolean, extra: List<SentryAttribute>) {
        try {
            val attributes = deviceAttributes + currentContextAttributes() + extra
            val parameters = SentryMetricsParameters.create(SentryAttributes.of(*attributes.toTypedArray()))
            if (isCount) {
                Sentry.metrics().count(name, value, unit, parameters)
            } else {
                Sentry.metrics().distribution(name, value, unit, parameters)
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't record metric $name: ${ex.message}", ex)
        }
    }

    private const val MAX_REPORTED_STRINGS = 12

    //#endregion

    //#region helpers

    private fun distribution(name: String, value: Double, unit: String?, state: TabDisplayState, extra: List<SentryAttribute> = emptyList()) {
        try {
            Sentry.metrics().distribution(name, value, unit, buildParameters(state, extra))
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't record metric $name: ${ex.message}", ex)
        }
    }

    private fun count(name: String, state: TabDisplayState, extra: List<SentryAttribute> = emptyList()) {
        try {
            Sentry.metrics().count(name, 1.0, null, buildParameters(state, extra))
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't record metric $name: ${ex.message}", ex)
        }
    }

    private fun buildParameters(state: TabDisplayState, extra: List<SentryAttribute>): SentryMetricsParameters {
        val attributes = deviceAttributes + currentContextAttributes() + listOf(
            SentryAttribute.doubleAttribute("font_size_sp", state.fontSizeSp.roundTo(1)),
            SentryAttribute.doubleAttribute("default_font_size_sp", state.defaultFontSizeSp.roundTo(1)),
            SentryAttribute.doubleAttribute("autoscroll_slider_position", state.autoscrollSliderPosition.roundTo(3)),
            SentryAttribute.doubleAttribute("autoscroll_delay_ms", state.autoscrollDelayMs.roundTo(1)),
        ) + extra
        return SentryMetricsParameters.create(SentryAttributes.of(*attributes.toTypedArray()))
    }

    /**
     * Attributes that can change while the app is running (rotation, split screen)
     */
    private fun currentContextAttributes(): List<SentryAttribute> {
        val configuration = appContext?.resources?.configuration ?: return emptyList()
        val orientation = when (configuration.orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> "landscape"
            Configuration.ORIENTATION_PORTRAIT -> "portrait"
            else -> "unknown"
        }
        return listOf(
            SentryAttribute.stringAttribute("orientation", orientation),
            SentryAttribute.integerAttribute("window.width_dp", configuration.screenWidthDp),
            SentryAttribute.integerAttribute("window.height_dp", configuration.screenHeightDp),
        )
    }

    private fun computeDeviceAttributes(context: Context): List<SentryAttribute> {
        val windowManager = context.getSystemService(WindowManager::class.java)
        val (widthPx, heightPx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            Pair(bounds.width(), bounds.height())
        } else {
            val realMetrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(realMetrics)
            Pair(realMetrics.widthPixels, realMetrics.heightPixels)
        }

        val metrics = context.resources.displayMetrics
        val widthIn = widthPx / metrics.xdpi
        val heightIn = heightPx / metrics.ydpi
        val diagonalIn = sqrt(widthIn * widthIn + heightIn * heightIn)

        val screenClass = when {
            diagonalIn < 5f -> "phone_small"
            diagonalIn < 7f -> "phone"
            diagonalIn < 9f -> "tablet_small"
            else -> "tablet"
        }

        return listOf(
            // report short side as width so values don't depend on orientation at app start
            SentryAttribute.integerAttribute("screen.width_px", minOf(widthPx, heightPx)),
            SentryAttribute.integerAttribute("screen.height_px", maxOf(widthPx, heightPx)),
            SentryAttribute.doubleAttribute("screen.diagonal_in", diagonalIn.roundTo(1)),
            SentryAttribute.doubleAttribute("screen.density", metrics.density.roundTo(2)),
            SentryAttribute.integerAttribute("screen.smallest_width_dp", context.resources.configuration.smallestScreenWidthDp),
            SentryAttribute.stringAttribute("screen.class", screenClass),
        )
    }

    private fun Float.roundTo(decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10 }
        return (this * factor).roundToInt() / factor
    }

    //#endregion
}
