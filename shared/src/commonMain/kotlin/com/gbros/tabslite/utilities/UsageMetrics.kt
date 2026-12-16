package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.playlist.Playlist
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/**
 * Anonymous usage metrics (sent to Sentry on Android, through the app's [sink]), used to tune the app's defaults (e.g. default zoom
 * level and autoscroll speed) to what people actually use, to see which features are used and
 * how, and to size backend services (e.g. search request volume).
 *
 * Every metric sample carries the device's screen size and the current orientation / window
 * width; tab metrics also carry the current zoom and autoscroll values, so any of these can be
 * related to each other when querying in Sentry. Never include search queries, tab, song, artist
 * or user identifiers here.
 *
 * `METRICS.md` in the repository root lists the metrics and the queries that answer common
 * questions with them (active users, settings, playlists, search, ratings).
 */
object UsageMetrics {

    //#region engagement

    /**
     * Where a tab was opened from
     */
    enum class TabSource(val value: String) {
        /** search results, a song's versions, or a tab suggested by a search bar */
        SEARCH("search"),
        FAVORITES("favorites"),
        /** the Popular page */
        POPULAR("popular"),
        /** one of the user's playlists */
        PLAYLIST("playlist"),
        /** the next or previous tab in a playlist, from the tab screen */
        PLAYLIST_NAVIGATION("playlist_navigation"),
        /** a playlist someone shared with a link */
        SHARED_PLAYLIST("shared_playlist"),
        /** another version of the same song, from the tab screen's version picker */
        VERSION("version"),
        /** a tab the user just created or edited */
        CREATED("created"),
        /** opened on a TV by a phone remote (Cast) */
        REMOTE("remote"),
        /** back to the remote from the bar that says what the TV shows */
        CAST_BAR("cast_bar"),
        /** a tabslite.com link, or anywhere else */
        LINK("link");

        companion object {
            fun fromValue(value: String?): TabSource? = entries.firstOrNull { it.value == value }
        }
    }

    /**
     * What was known about a tab when it was opened
     *
     * @param cached Whether its content was already on the device, so it opened without a download
     * @param inFavorites Whether it was in Favorites
     * @param inPlaylist Whether it was in one of the user's playlists
     */
    data class TabOpenContext(
        val source: TabSource,
        val cached: Boolean,
        val inFavorites: Boolean,
        val inPlaylist: Boolean,
    ) {
        internal fun attributes(): Map<String, Any> = mapOf(
            "source" to source.value,
            "cached" to cached,
            "in_favorites" to inFavorites,
            "in_playlist" to inPlaylist,
            "in_library" to (inFavorites || inPlaylist),
        )
    }

    /**
     * The app was used for the first time in a day or a month (UTC), with a snapshot of the user's
     * settings: a count of `app.active` by `period` is the number of daily or monthly active
     * installs, and grouping it by a setting gives the share of active users on each option.
     *
     * @param period "day" or "month"
     * @param attributes The account state and settings (see [com.gbros.tabslite.data.UsageReporter])
     */
    fun appActive(period: String, attributes: Map<String, Any>) {
        count("app.active", null, attributes + ("period" to period))
    }

    /**
     * How much the user keeps in the app, once a month (see [appActive]): the average of each is
     * the average per active user
     *
     * @param name e.g. "playlists" (recorded as `library.playlists`)
     */
    fun libraryStat(name: String, value: Int) {
        distribution("library.$name", value.toDouble(), null, null)
    }

    /**
     * One of the user's playlists (or Favorites), once a month (see [appActive]): the average is the
     * average number of tabs per playlist, and grouping by `has_description` gives the share of
     * playlists with a description
     *
     * @param kind "favorites" or "playlist"
     */
    fun libraryPlaylist(kind: String, tabCount: Int, hasDescription: Boolean) {
        distribution(
            "library.playlist.tabs",
            tabCount.toDouble(),
            null,
            null,
            mapOf("kind" to kind, "has_description" to hasDescription),
        )
    }

    /**
     * A screen was shown (Android's navigation destinations, by route name, e.g. `SearchRoute`)
     */
    fun screenViewed(screen: String) {
        count("screen.viewed", null, mapOf("screen" to screen))
    }

    /**
     * A page of the home screen was shown: when the app opens, and each time the user switches pages
     *
     * @param page "favorites", "popular" or "playlists"
     */
    fun homePageViewed(page: String) {
        count("home.page.viewed", null, mapOf("page" to page))
    }

    /**
     * A tab was opened. Recorded once per tab screen, when its first load finishes, so
     * `count(tab.opened)` is the number of tabs opened and its attributes say where from and
     * whether the tab was already saved on the device.
     */
    fun tabOpened(context: TabOpenContext, outcome: Outcome, tabType: String?) {
        count(
            "tab.opened",
            null,
            context.attributes() + outcomeAttributes(outcome) + listOfNotNull(tabType?.let { "tab_type" to it }),
        )
    }

    //#endregion

    //#region playlist metrics

    /**
     * The user created a playlist
     *
     * @param from "home", "tab" (the add to playlist dialog) or "selection" (adding picked songs)
     */
    fun playlistCreated(from: String, hasDescription: Boolean) {
        count("playlist.created", null, mapOf("from" to from, "has_description" to hasDescription))
    }

    /**
     * The user added tabs to a playlist
     *
     * @param from "tab" (the tab screen) or "selection" (picked songs on the home screen)
     */
    fun playlistTabsAdded(from: String, tabCount: Int) {
        count("playlist.tabs_added", null, mapOf("from" to from, "tab_count" to tabCount.coerceAtMost(MAX_REPORTED_COUNT)))
    }

    /**
     * The user added a tab to Favorites or removed it
     */
    fun favoriteToggled(added: Boolean) {
        count("favorite.toggled", null, mapOf("added" to added))
    }

    /**
     * The user changed a playlist's description
     */
    fun playlistDescriptionChanged(hasDescription: Boolean) {
        count("playlist.description_changed", null, mapOf("has_description" to hasDescription))
    }

    //#endregion

    /**
     * The tab view's display settings at the time a metric is recorded
     */
    data class TabDisplayState(
        val fontSizeSp: Float,
        val defaultFontSizeSp: Float,
        val autoscrollSliderPosition: Float,
        /** Null with the slider at the bottom, where autoscroll doesn't move */
        val autoscrollDelayMs: Float?,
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
        val delayMs = state.autoscrollDelayMs
        if (delayMs == null) {
            count("tab.autoscroll.stopped", state)
        } else {
            distribution("tab.autoscroll.delay_ms", delayMs.toDouble(), MetricsSink.UNIT_MILLISECOND, state)
        }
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
     * What the user did on a tab screen, beyond zoom and autoscroll
     *
     * @param canRate Whether the tab could be rated (signed in, and not a private tab)
     * @param rated Whether the user rated it on this screen
     * @param transposed Whether they transposed it
     */
    data class TabActivity(
        val canRate: Boolean = false,
        val rated: Boolean = false,
        val transposed: Boolean = false,
    )

    /**
     * The user left a tab. Records the values they ended up at, one sample per tab viewing.
     *
     * @param opened Where the tab was opened from, if it loaded
     * @param seconds How long the tab screen was open
     */
    fun tabSessionEnded(
        state: TabDisplayState,
        flags: TabSessionFlags,
        opened: TabOpenContext? = null,
        activity: TabActivity = TabActivity(),
        seconds: Double? = null,
    ) {
        val flagAttributes = mapOf(
            "zoom_changed" to flags.zoomChanged,
            "zoom_restored" to flags.zoomRestored,
            "autoscroll_used" to flags.autoscrollUsed,
            "autoscroll_changed" to flags.autoscrollChanged,
            "autoscroll_restored" to flags.autoscrollRestored,
        )
        distribution("tab.session.font_size_sp", state.fontSizeSp.toDouble(), null, state, flagAttributes)
        val delayMs = state.autoscrollDelayMs
        if (flags.autoscrollUsed && delayMs != null) {
            distribution("tab.session.autoscroll_delay_ms", delayMs.toDouble(), MetricsSink.UNIT_MILLISECOND, state, flagAttributes)
        }
        if (opened != null && seconds != null) {
            distribution(
                "tab.session.seconds",
                seconds,
                MetricsSink.UNIT_SECOND,
                null,
                opened.attributes() + mapOf(
                    "autoscroll_used" to flags.autoscrollUsed,
                    "zoom_changed" to flags.zoomChanged,
                    "can_rate" to activity.canRate,
                    "rated" to activity.rated,
                    "transposed" to activity.transposed,
                ),
            )
        }
    }

    /**
     * The user rated a tab. `count(tab.rating.stars)` is the number of ratings and its average the
     * average stars given.
     *
     * @param previousStars The user's earlier rating of this tab, if they had one
     * @param votesBefore How many ratings the tab had before
     * @param secondsViewed How long the tab had been open when they rated it
     */
    fun tabRated(stars: Int, previousStars: Int?, votesBefore: Int, secondsViewed: Double, source: TabSource?, outcome: Outcome) {
        distribution(
            "tab.rating.stars",
            stars.toDouble(),
            null,
            null,
            outcomeAttributes(outcome) + mapOf(
                "change" to when (previousStars) {
                    null -> "new"
                    stars -> "same"
                    else -> "changed"
                },
                "previous_stars" to (previousStars ?: 0),
                "tab_votes" to votesBucket(votesBefore),
                "seconds_viewed" to secondsBucket(secondsViewed),
            ) + listOfNotNull(source?.let { "source" to it.value }),
        )
    }

    /**
     * A rough count of ratings, so the attribute has few values
     */
    private fun votesBucket(votes: Int): String = when {
        votes <= 0 -> "0"
        votes < 10 -> "1-9"
        votes < 100 -> "10-99"
        votes < 1000 -> "100-999"
        else -> "1000+"
    }

    private fun secondsBucket(seconds: Double): String = when {
        seconds < 30 -> "<30s"
        seconds < 120 -> "30s-2m"
        seconds < 600 -> "2-10m"
        else -> "10m+"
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

    /**
     * How the user started a search from a search bar
     */
    enum class SearchVia(val value: String) {
        /** typed a query and pressed search */
        TYPED("typed"),
        /** picked a suggested search */
        SUGGESTION("suggestion"),
        /** picked the song another app is playing */
        NOW_PLAYING("now_playing"),
    }

    /**
     * The user searched from a search bar (once per search, unlike [searchPageRequested])
     */
    fun searchSubmitted(via: SearchVia) {
        count("search.submitted", null, mapOf("via" to via.value))
    }

    /**
     * The user picked a tab a search bar suggested: tabs saved on the device whose song matches what
     * they typed, so they found a saved tab without searching for it
     *
     * @param playlistId The playlist the suggestion is from, if any
     */
    fun searchTabSuggestionOpened(playlistId: Int?) {
        count(
            "search.tab_suggestion.opened",
            null,
            mapOf(
                "in_favorites" to (playlistId == Playlist.FAVORITES_PLAYLIST_ID),
                "in_playlist" to (playlistId != null && Playlist.isUserPlaylist(playlistId)),
            ),
        )
    }

    /**
     * A search results screen was opened (once per screen, however many pages it loads)
     *
     * @param kind "title" (a search), "artist" (an artist's songs) or "song_selection" (picking the
     *   song for a new tab)
     */
    fun searchScreenOpened(kind: String) {
        // the metric keeps the name it has always had, so its history stays in one series
        count("search.performed", null, mapOf("kind" to kind))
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
        /** started, but finishes later (e.g. a store purchase paid in cash) */
        PENDING("pending"),
        ERROR("error"),
    }

    /**
     * A tab finished loading (or failed to)
     */
    fun tabLoaded(outcome: Outcome, durationMs: Double, opened: TabOpenContext? = null) {
        distribution("tab.load.duration_ms", durationMs, MetricsSink.UNIT_MILLISECOND, null, outcomeAttributes(outcome) + opened?.attributes().orEmpty())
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
     * @param method "google", "apple", "email_link" or "tv_code" (a code shown on a TV, approved on another device)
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
     * A phone started casting to a TV running Tabs Lite, or failed to
     */
    fun castSessionStarted(outcome: Outcome) {
        count("cast.session", null, outcomeAttributes(outcome))
    }

    /**
     * A phone asked the TV it's casting to for a tab: it opened it, it didn't (error), or the tab
     * couldn't be shown there (unavailable)
     */
    fun castTabOpened(outcome: Outcome) {
        count("cast.tab", null, outcomeAttributes(outcome))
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

    /**
     * Counts above this are reported as this, so attributes have few values
     */
    private const val MAX_REPORTED_COUNT = 50

    //#endregion

    //#region helpers

    private fun distribution(name: String, value: Double, unit: String?, state: TabDisplayState?, extra: Map<String, Any> = emptyMap()) =
        record(name) { sink.distribution(name, value, unit, attributes(state, extra)) }

    private fun count(name: String, state: TabDisplayState?, extra: Map<String, Any> = emptyMap()) =
        record(name) { sink.count(name, attributes(state, extra)) }

    /** A metric that can't be recorded must never break what the user is doing */
    private inline fun record(name: String, send: () -> Unit) {
        try {
            send()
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
            ) + listOfNotNull(state.autoscrollDelayMs?.let { "autoscroll_delay_ms" to it.roundTo(1) })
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
