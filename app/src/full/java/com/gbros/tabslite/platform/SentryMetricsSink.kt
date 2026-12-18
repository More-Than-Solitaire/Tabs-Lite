package com.gbros.tabslite.platform

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.MetricsSink
import com.gbros.tabslite.utilities.TAG
import io.sentry.Sentry
import io.sentry.SentryAttribute
import io.sentry.SentryAttributes
import io.sentry.metrics.SentryMetricsParameters
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Sends [com.gbros.tabslite.utilities.UsageMetrics] samples to Sentry, adding the device's screen
 * size and the current orientation and window size to every sample
 */
class SentryMetricsSink(context: Context) : MetricsSink {
    /** The application context, for the screen's size and configuration */
    private val appContext: Context = context.applicationContext
    /** The screen's size and class, read once; empty if they couldn't be read */
    private val deviceAttributes: List<SentryAttribute> = try {
        computeDeviceAttributes(appContext)
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't read the screen size for usage metrics: ${ex.message}", ex)
        emptyList()
    }

    override fun count(name: String, attributes: Map<String, Any>) {
        Sentry.metrics().count(name, 1.0, null, parameters(attributes))
    }

    override fun distribution(name: String, value: Double, unit: String?, attributes: Map<String, Any>) {
        Sentry.metrics().distribution(name, value, unit, parameters(attributes))
    }

    /** [attributes] with the device's and the current window's added, as Sentry takes them */
    private fun parameters(attributes: Map<String, Any>): SentryMetricsParameters {
        val all = deviceAttributes + currentContextAttributes() + attributes.map { (key, value) -> attribute(key, value) }
        return SentryMetricsParameters.create(SentryAttributes.of(*all.toTypedArray()))
    }

    /** [value] as a Sentry attribute of its type; anything but a Boolean, Int or Double as text */
    private fun attribute(key: String, value: Any): SentryAttribute = when (value) {
        is Boolean -> SentryAttribute.booleanAttribute(key, value)
        is Int -> SentryAttribute.integerAttribute(key, value)
        is Double -> SentryAttribute.doubleAttribute(key, value)
        else -> SentryAttribute.stringAttribute(key, value.toString())
    }

    /**
     * Attributes that can change while the app is running (rotation, split screen)
     */
    private fun currentContextAttributes(): List<SentryAttribute> {
        val configuration = appContext.resources?.configuration ?: return emptyList()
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

    /** The screen's size in pixels (short side as width), diagonal in inches, density, smallest width and class */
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

    /** This rounded to [decimals] decimal places */
    private fun Float.roundTo(decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10 }
        return (this * factor).roundToInt() / factor
    }
}
