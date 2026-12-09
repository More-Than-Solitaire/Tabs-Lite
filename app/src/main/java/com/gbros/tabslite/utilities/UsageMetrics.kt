package com.gbros.tabslite.utilities

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.gbros.tabslite.data.AutoscrollMode
import io.sentry.Sentry
import io.sentry.SentryAttribute
import io.sentry.SentryAttributes
import io.sentry.metrics.MetricsUnit
import io.sentry.metrics.SentryMetricsParameters
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Anonymous usage metrics sent to Sentry, used to tune the app's defaults (e.g. default zoom
 * level and autoscroll speed) to what people actually use, and to size backend services (e.g.
 * search request volume).
 *
 * Every metric sample carries the device's screen size and the current orientation / window
 * width; tab metrics also carry the current zoom and autoscroll values, so any of these can be
 * related to each other when querying in Sentry. Never include search queries, tab, song, artist
 * or user identifiers here.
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
    fun tabAutoscrollStarted(state: TabDisplayState, mode: AutoscrollMode) {
        count("tab.autoscroll.started", state, listOf(SentryAttribute.stringAttribute("mode", mode.name)))
    }

    /**
     * The user switched between timed autoscroll and following the chords
     */
    fun tabAutoscrollModeChanged(mode: AutoscrollMode) {
        count("tab.autoscroll.mode_changed", null, listOf(SentryAttribute.stringAttribute("mode", mode.name)))
    }

    /**
     * The user switched chords between sharps and flats
     *
     * @param location Where they did it (the chord sheet or the three-dot menu)
     */
    fun tabUseFlatsToggled(useFlats: Boolean, location: String) {
        count(
            "tab.use_flats.toggled",
            null,
            listOf(
                SentryAttribute.booleanAttribute("use_flats", useFlats),
                SentryAttribute.stringAttribute("location", location),
            )
        )
    }

    /**
     * Chord following stopped listening (paused, left the tab, or the app went to the background)
     *
     * @param seconds How long it listened
     * @param chordsFollowed How many times the position moved
     * @param keyOffsetFound Whether it worked out the key the player was in
     */
    fun tabChordFollowEnded(seconds: Double, chordsFollowed: Int, keyOffsetFound: Boolean) {
        distribution(
            "tab.chord_follow.seconds",
            seconds,
            MetricsUnit.Duration.SECOND,
            null,
            listOf(
                SentryAttribute.integerAttribute("chords_followed", chordsFollowed),
                SentryAttribute.booleanAttribute("key_found", keyOffsetFound),
            )
        )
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

    //#region search metrics

    /**
     * Outcome of one request to the search backend
     */
    enum class SearchOutcome(val value: String) {
        RESULTS("results"),
        NO_RESULTS("no_results"),
        DID_YOU_MEAN("did_you_mean"),
        ERROR("error"),
    }

    /**
     * One page of search results was requested from the search backend. Recorded once per backend
     * request, so loading more pages and following "did you mean" suggestions each count separately.
     *
     * @param page The 1-indexed page of results that was requested
     * @param hasQuery Whether a title query was searched for (false for a plain artist song list)
     * @param hasArtistFilter Whether results were filtered to one artist
     * @param resultCount Number of songs returned on this page
     */
    fun searchPageRequested(page: Int, hasQuery: Boolean, hasArtistFilter: Boolean, outcome: SearchOutcome, resultCount: Int) {
        count(
            "search.page.requested",
            state = null,
            extra = listOf(
                SentryAttribute.integerAttribute("page", page),
                SentryAttribute.booleanAttribute("has_query", hasQuery),
                SentryAttribute.booleanAttribute("has_artist_filter", hasArtistFilter),
                SentryAttribute.stringAttribute("outcome", outcome.value),
                SentryAttribute.integerAttribute("result_count", resultCount),
            ),
        )
    }

    /**
     * Search suggestions were requested from the search backend (once per keystroke in the search
     * bar). Only the query's length is recorded, never its text.
     *
     * @param queryLength Length of the text typed in the search bar
     * @param outcome Whether any suggestions came back
     */
    fun searchSuggestionsRequested(queryLength: Int, outcome: SearchOutcome) {
        count(
            "search.suggestions.requested",
            state = null,
            extra = listOf(
                // cap so long queries don't create an unbounded number of attribute values
                SentryAttribute.integerAttribute("query_length", minOf(queryLength, MAX_REPORTED_QUERY_LENGTH)),
                SentryAttribute.stringAttribute("outcome", outcome.value),
            ),
        )
    }

    private const val MAX_REPORTED_QUERY_LENGTH = 20

    //#endregion

    //#region tuner metrics

    /**
     * The tuner started listening to the microphone
     *
     * @param instrument The [com.gbros.tabslite.data.tuner.TunerInstrument] name
     * @param mode The [com.gbros.tabslite.data.tuner.TunerMode] name
     */
    fun tunerSessionStarted(instrument: String, mode: String, isCustomTuning: Boolean) {
        count(
            "tuner.session.started",
            state = null,
            extra = listOf(
                SentryAttribute.stringAttribute("instrument", instrument),
                SentryAttribute.stringAttribute("mode", mode),
                SentryAttribute.booleanAttribute("custom_tuning", isCustomTuning),
            ),
        )
    }

    /**
     * The user left the tuner screen after it had started listening
     */
    fun tunerSessionEnded(durationMs: Long, stringsTuned: Int, instrument: String, mode: String) {
        val attributes = listOf(
            SentryAttribute.stringAttribute("instrument", instrument),
            SentryAttribute.stringAttribute("mode", mode),
        )
        distribution("tuner.session.duration_ms", durationMs.toDouble(), MetricsUnit.Duration.MILLISECOND, state = null, extra = attributes)
        distribution("tuner.session.strings_tuned", stringsTuned.coerceAtMost(MAX_REPORTED_STRINGS).toDouble(), null, state = null, extra = attributes)
    }

    /**
     * The user answered the tuner's microphone permission request
     */
    fun tunerPermissionResult(granted: Boolean) {
        count(
            "tuner.permission",
            state = null,
            extra = listOf(SentryAttribute.stringAttribute("result", if (granted) "granted" else "denied")),
        )
    }

    /**
     * The user saved a custom tuning
     */
    fun tunerCustomTuningSaved(instrument: String, isNew: Boolean) {
        count(
            "tuner.custom_tuning.saved",
            state = null,
            extra = listOf(
                SentryAttribute.stringAttribute("instrument", instrument),
                SentryAttribute.booleanAttribute("new", isNew),
            ),
        )
    }

    /**
     * The user played a reference tone
     */
    fun tunerReferenceTonePlayed(instrument: String) {
        count(
            "tuner.reference_tone.played",
            state = null,
            extra = listOf(SentryAttribute.stringAttribute("instrument", instrument)),
        )
    }

    private const val MAX_REPORTED_STRINGS = 12

    //#endregion

    //#region reliability metrics

    /**
     * How an operation the user started turned out, so failure rates can be compared with the
     * number of attempts (Sentry issues only count the failures)
     */
    enum class Outcome(val value: String) {
        SUCCESS("success"),
        /** no internet */
        OFFLINE("offline"),
        /** the thing asked for doesn't exist or is blocked (e.g. a taken-down tab) */
        UNAVAILABLE("unavailable"),
        /** the user cancelled */
        CANCELLED("cancelled"),
        ERROR("error"),
    }

    /**
     * A tab finished loading (or failed to)
     */
    fun tabLoaded(outcome: Outcome, durationMs: Double) {
        distribution("tab.load.duration_ms", durationMs, MetricsUnit.Duration.MILLISECOND, null, outcomeAttributes(outcome))
    }

    /**
     * One run of Pro playlist sync finished
     */
    fun playlistSyncFinished(outcome: Outcome) {
        count("playlist.sync", null, outcomeAttributes(outcome))
    }

    /**
     * A sign-in attempt finished
     *
     * @param method "google" or "email_link"
     */
    fun signInFinished(method: String, outcome: Outcome) {
        count("account.sign_in", null, outcomeAttributes(outcome) + SentryAttribute.stringAttribute("method", method))
    }

    /**
     * A Pro purchase flow finished
     */
    fun proPurchaseFinished(outcome: Outcome) {
        count("pro.purchase", null, outcomeAttributes(outcome))
    }

    /**
     * The user exported something to a file
     *
     * @param what "tab" or "playlists"
     * @param format e.g. "pdf", "txt" or "json"
     */
    fun exportFinished(what: String, format: String, outcome: Outcome) {
        count(
            "export",
            null,
            outcomeAttributes(outcome) + listOf(SentryAttribute.stringAttribute("what", what), SentryAttribute.stringAttribute("format", format)),
        )
    }

    /**
     * The user imported a playlist backup file
     */
    fun playlistImportFinished(outcome: Outcome) {
        count("playlist.import", null, outcomeAttributes(outcome))
    }

    /**
     * The user sent feedback from the app (only whether it had a screenshot and an email, never what it says)
     */
    fun feedbackSent(hasScreenshot: Boolean, hasEmail: Boolean, outcome: Outcome) {
        count(
            "feedback.send",
            null,
            outcomeAttributes(outcome) + listOf(
                SentryAttribute.booleanAttribute("screenshot", hasScreenshot),
                SentryAttribute.booleanAttribute("email", hasEmail),
            ),
        )
    }

    private fun outcomeAttributes(outcome: Outcome) = listOf(SentryAttribute.stringAttribute("outcome", outcome.value))

    //#endregion

    //#region helpers

    private fun distribution(name: String, value: Double, unit: String?, state: TabDisplayState?, extra: List<SentryAttribute> = emptyList()) {
        try {
            Sentry.metrics().distribution(name, value, unit, buildParameters(state, extra))
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't record metric $name: ${ex.message}", ex)
        }
    }

    private fun count(name: String, state: TabDisplayState?, extra: List<SentryAttribute> = emptyList()) {
        try {
            Sentry.metrics().count(name, 1.0, null, buildParameters(state, extra))
        } catch (ex: Exception) {
            Log.w(TAG, "Couldn't record metric $name: ${ex.message}", ex)
        }
    }

    private fun buildParameters(state: TabDisplayState?, extra: List<SentryAttribute>): SentryMetricsParameters {
        val stateAttributes = if (state == null) {
            emptyList()
        } else {
            listOf(
                SentryAttribute.doubleAttribute("font_size_sp", state.fontSizeSp.roundTo(1)),
                SentryAttribute.doubleAttribute("default_font_size_sp", state.defaultFontSizeSp.roundTo(1)),
                SentryAttribute.doubleAttribute("autoscroll_slider_position", state.autoscrollSliderPosition.roundTo(3)),
                SentryAttribute.doubleAttribute("autoscroll_delay_ms", state.autoscrollDelayMs.roundTo(1)),
            )
        }
        val attributes = deviceAttributes + currentContextAttributes() + stateAttributes + extra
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
