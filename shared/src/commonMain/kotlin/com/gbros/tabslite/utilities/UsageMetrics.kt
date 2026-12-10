package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.AutoscrollMode
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/**
 * Anonymous usage metrics (sent to Sentry on Android, through the app's [sink]), used to tune the app's defaults (e.g. default zoom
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

    /**
     * Where samples go, set by the app when it starts. The sink adds the device's screen size and
     * the current orientation and window size to every sample.
     */
    @Volatile
    var sink: MetricsSink = MetricsSink.None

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
        distribution("tab.autoscroll.delay_ms", state.autoscrollDelayMs.toDouble(), MetricsSink.UNIT_MILLISECOND, state)
    }

    /**
     * The user started autoscroll
     */
    fun tabAutoscrollStarted(state: TabDisplayState, mode: AutoscrollMode) {
        count("tab.autoscroll.started", state, mapOf("mode" to mode.name))
    }

    /**
     * The user switched between timed autoscroll and following the chords
     */
    fun tabAutoscrollModeChanged(mode: AutoscrollMode) {
        count("tab.autoscroll.mode_changed", null, mapOf("mode" to mode.name))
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
            mapOf(
                "use_flats" to useFlats,
                "location" to location,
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
            MetricsSink.UNIT_SECOND,
            null,
            mapOf(
                "chords_followed" to chordsFollowed,
                "key_found" to keyOffsetFound,
            )
        )
    }

    /**
     * The user left a tab. Records the values they ended up at, one sample per tab viewing.
     */
    fun tabSessionEnded(state: TabDisplayState, flags: TabSessionFlags) {
        val flagAttributes = mapOf(
            "zoom_changed" to flags.zoomChanged,
            "zoom_restored" to flags.zoomRestored,
            "autoscroll_used" to flags.autoscrollUsed,
            "autoscroll_changed" to flags.autoscrollChanged,
            "autoscroll_restored" to flags.autoscrollRestored,
        )
        distribution("tab.session.font_size_sp", state.fontSizeSp.toDouble(), null, state, flagAttributes)
        if (flags.autoscrollUsed) {
            distribution("tab.session.autoscroll_delay_ms", state.autoscrollDelayMs.toDouble(), MetricsSink.UNIT_MILLISECOND, state, flagAttributes)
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
            extra = mapOf(
                "page" to page,
                "has_query" to hasQuery,
                "has_artist_filter" to hasArtistFilter,
                "outcome" to outcome.value,
                "result_count" to resultCount,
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
            extra = mapOf(
                // cap so long queries don't create an unbounded number of attribute values
                "query_length" to minOf(queryLength, MAX_REPORTED_QUERY_LENGTH),
                "outcome" to outcome.value,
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
            extra = mapOf(
                "instrument" to instrument,
                "mode" to mode,
                "custom_tuning" to isCustomTuning,
            ),
        )
    }

    /**
     * The user left the tuner screen after it had started listening
     */
    fun tunerSessionEnded(durationMs: Long, stringsTuned: Int, instrument: String, mode: String) {
        val attributes = mapOf(
            "instrument" to instrument,
            "mode" to mode,
        )
        distribution("tuner.session.duration_ms", durationMs.toDouble(), MetricsSink.UNIT_MILLISECOND, state = null, extra = attributes)
        distribution("tuner.session.strings_tuned", stringsTuned.coerceAtMost(MAX_REPORTED_STRINGS).toDouble(), null, state = null, extra = attributes)
    }

    /**
     * The user answered the tuner's microphone permission request
     */
    fun tunerPermissionResult(granted: Boolean) {
        count(
            "tuner.permission",
            state = null,
            extra = mapOf("result" to if (granted) "granted" else "denied"),
        )
    }

    /**
     * The user saved a custom tuning
     */
    fun tunerCustomTuningSaved(instrument: String, isNew: Boolean) {
        count(
            "tuner.custom_tuning.saved",
            state = null,
            extra = mapOf(
                "instrument" to instrument,
                "new" to isNew,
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
            extra = mapOf("instrument" to instrument),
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
        distribution("tab.load.duration_ms", durationMs, MetricsSink.UNIT_MILLISECOND, null, outcomeAttributes(outcome))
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
        count("account.sign_in", null, outcomeAttributes(outcome) + ("method" to method))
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
            outcomeAttributes(outcome) + mapOf("what" to what, "format" to format),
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
            outcomeAttributes(outcome) + mapOf(
                "screenshot" to hasScreenshot,
                "email" to hasEmail,
            ),
        )
    }

    private fun outcomeAttributes(outcome: Outcome) = mapOf("outcome" to outcome.value)

    //#endregion

    //#region helpers

    private fun distribution(name: String, value: Double, unit: String?, state: TabDisplayState?, extra: Map<String, Any> = emptyMap()) {
        try {
            sink.distribution(name, value, unit, attributes(state, extra))
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't record metric $name: ${ex.message}", ex)
        }
    }

    private fun count(name: String, state: TabDisplayState?, extra: Map<String, Any> = emptyMap()) {
        try {
            sink.count(name, attributes(state, extra))
        } catch (ex: Exception) {
            AppLog.w(TAG, "Couldn't record metric $name: ${ex.message}", ex)
        }
    }

    private fun attributes(state: TabDisplayState?, extra: Map<String, Any>): Map<String, Any> {
        val stateAttributes = if (state == null) {
            emptyMap()
        } else {
            mapOf(
                "font_size_sp" to state.fontSizeSp.roundTo(1),
                "default_font_size_sp" to state.defaultFontSizeSp.roundTo(1),
                "autoscroll_slider_position" to state.autoscrollSliderPosition.roundTo(3),
                "autoscroll_delay_ms" to state.autoscrollDelayMs.roundTo(1),
            )
        }
        return stateAttributes + extra
    }

    private fun Float.roundTo(decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10 }
        return (this * factor).roundToInt() / factor
    }

    //#endregion
}
