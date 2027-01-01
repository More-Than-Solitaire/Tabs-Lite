package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.audio.ChordFollowCalibrationResult
import com.gbros.tabslite.audio.ChordFollowSessionMetrics
import com.gbros.tabslite.audio.SeekPrecision
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.playlist.Playlist
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/**
 * Never include search queries, tab, song, artist or user identifiers here. `METRICS.md` in the
 * repository root lists the metrics.
 */
object UsageMetrics {

    /** Where a tab was opened from */
    enum class TabSource(
        /** The `source` attribute's value */
        val value: String,
    ) {
        /** search results, a song's versions, or a tab suggested by a search bar */
        SEARCH("search"),
        FAVORITES("favorites"),
        POPULAR("popular"),
        PLAYLIST("playlist"),
        /** the next or previous tab in a playlist, from the tab screen */
        PLAYLIST_NAVIGATION("playlist_navigation"),
        /** the same tab again, as the entry it was just added to a playlist as; not counted as another `tab.opened` */
        ADDED_TO_PLAYLIST("added_to_playlist"),
        SHARED_PLAYLIST("shared_playlist"),
        /** another version of the same song, from the tab screen's version picker */
        VERSION("version"),
        CREATED("created"),
        /** the moderators' answer about it, from the main menu or the list of answers */
        REVIEW_RESPONSE("review_response"),
        /** opened on a TV by a phone remote (Cast) */
        REMOTE("remote"),
        /** back to the remote from the bar that says what the TV shows */
        CAST_BAR("cast_bar"),
        /** a tabslite.com link, or anywhere else */
        LINK("link");

        companion object {
            /** The entry whose `value` is [value], or null if none is */
            fun fromValue(value: String?): TabSource? = entries.firstOrNull { it.value == value }
        }
    }

    /** An item of the tab screen's three-dot menu; one added to the menu needs an entry here, to be compared with the others */
    enum class TabMenuItem(
        /** The `item` attribute's value */
        val value: String,
    ) {
        PLAYLISTS("playlists"),
        VIEW_MODE("view_mode"),
        USE_FLATS("use_flats"),
        KEY_CALCULATOR("key_calculator"),
        TEXT_AND_LAYOUT("text_and_layout"),
        EXPORT("export"),
        EDIT("edit"),
        RELOAD("reload"),
        FEEDBACK("feedback"),
    }

    /** [cached]: its content was already on the device, so it opened without a download */
    data class TabOpenContext(
        /** Where it was opened from */
        val source: TabSource,
        /** Whether its content was already on the device */
        val cached: Boolean,
        /** Whether it was in Favorites */
        val inFavorites: Boolean,
        /** Whether it was in one of the user's playlists */
        val inPlaylist: Boolean,
    ) {
        /** The attributes it adds to a metric */
        internal fun attributes(): Map<String, Any> = mapOf(
            "source" to source.value,
            "cached" to cached,
            "in_favorites" to inFavorites,
            "in_playlist" to inPlaylist,
            "in_library" to (inFavorites || inPlaylist),
        )
    }

    /**
     * A count of `app.active` by `period` ("day" or "month") is the number of daily or monthly
     * active installs, and grouping it by a setting gives the share of active users on each option.
     */
    fun appActive(period: String, attributes: Map<String, Any>) {
        count("app.active", null, attributes + ("period" to period))
    }

    /** Once a month (see [appActive]): the average of each is the average per active user */
    fun libraryStat(name: String, value: Int) {
        distribution("library.$name", value.toDouble(), null, null)
    }

    /** Once a month (see [appActive]); [kind] is "favorites" or "playlist". */
    fun libraryPlaylist(kind: String, tabCount: Int, hasDescription: Boolean) {
        distribution(
            "library.playlist.tabs",
            tabCount.toDouble(),
            null,
            null,
            mapOf("kind" to kind, "has_description" to hasDescription),
        )
    }

    /** A screen was shown, by its navigation route's name */
    fun screenViewed(screen: String) {
        count("screen.viewed", null, mapOf("screen" to screen))
    }

    /** [page] is "favorites", "popular" or "playlists" */
    fun homePageViewed(page: String) {
        count("home.page.viewed", null, mapOf("page" to page))
    }

    /** The user opened the filter of the list on page [page] ("favorites") */
    fun songFilterOpened(page: String) {
        count("song_filter.opened", null, mapOf("page" to page))
    }

    /** The user picked a value of [group] to filter the list on [page] by; which value is never sent */
    fun songFilterPicked(page: String, group: String) {
        count("song_filter.picked", null, mapOf("page" to page, "group" to group))
    }

    /** The user saved a search; only which kinds of filter it has is sent, never what it looks for or is called */
    fun searchSaved(definition: SearchDefinition) {
        count(
            "saved_search.created",
            null,
            mapOf("text" to definition.query.isNotBlank().toString(), "tags" to definition.tagIds.isNotEmpty().toString(), "recent" to (definition.recent?.name?.lowercase() ?: "none")),
        )
    }

    /** The user tapped a button that types search syntax, in the search bar ("search") or the filter of a list ("favorites") */
    fun searchTextButtonUsed(place: String, button: String) {
        count("search.text_button.used", null, mapOf("place" to place, "button" to button))
    }

    /**
     * Recorded once per tab screen, when its first load finishes, so `count(tab.opened)` is the
     * number of tabs opened.
     */
    fun tabOpened(context: TabOpenContext, outcome: Outcome, tabType: String?) {
        count(
            "tab.opened",
            null,
            context.attributes() + outcomeAttributes(outcome) + listOfNotNull(tabType?.let { "tab_type" to it }),
        )
    }

    /** The user picked [item] in the tab screen's menu, whether or not they went on to use what it opens */
    fun tabMenuItemPicked(item: TabMenuItem) {
        count("tab.menu.picked", null, mapOf("item" to item.value))
    }

    /** [from] is "home", "tab" (the add to playlist dialog) or "selection" (adding picked songs) */
    fun playlistCreated(from: String, hasDescription: Boolean) {
        count("playlist.created", null, mapOf("from" to from, "has_description" to hasDescription))
    }

    /** [from] is "tab" (the tab screen) or "selection" (picked songs on the home screen) */
    fun playlistTabsAdded(from: String, tabCount: Int) {
        count("playlist.tabs_added", null, mapOf("from" to from, "tab_count" to tabCount.coerceAtMost(MAX_REPORTED_COUNT)))
    }

    /**
     * The user changed the tags of [songCount] songs, from "tab" (the tab screen) or "selection" (picked songs): how many tags they
     * [added] to them and [removed], and how many of those are new ([created]). What the tags are called is never sent.
     */
    fun tagsChanged(from: String, songCount: Int, added: Int, removed: Int, created: Int) {
        count("tags.changed", null, mapOf("from" to from, "song_count" to songCount.coerceAtMost(MAX_REPORTED_COUNT), "added" to added, "removed" to removed, "created" to created))
    }

    /** The user did [action] ("rename", "color", "merge" or "delete") with one of their tags */
    fun tagManaged(action: String) {
        count("tags.managed", null, mapOf("action" to action))
    }

    /** The user added a tab to Favorites ([added]) or removed it */
    fun favoriteToggled(added: Boolean) {
        count("favorite.toggled", null, mapOf("added" to added))
    }

    /** The user changed a playlist's description */
    fun playlistDescriptionChanged(hasDescription: Boolean) {
        count("playlist.description_changed", null, mapOf("has_description" to hasDescription))
    }

    /** The tab screen's display settings when a metric is recorded */
    data class TabDisplayState(
        /** The tab's text size, in sp */
        val fontSizeSp: Float,
        /** The default text size, used unless one is saved for the tab, in sp */
        val defaultFontSizeSp: Float,
        /** Where the autoscroll speed slider is */
        val autoscrollSliderPosition: Float,
        /** Null with the slider at the bottom, where autoscroll doesn't move */
        val autoscrollDelayMs: Float?,
    )

    /** What happened to zoom and autoscroll during one viewing of a tab */
    data class TabSessionFlags(
        /** Whether the user zoomed */
        val zoomChanged: Boolean,
        /** Whether the text size saved for the tab was restored */
        val zoomRestored: Boolean,
        /** Whether autoscroll was started */
        val autoscrollUsed: Boolean,
        /** Whether the user moved the autoscroll speed slider */
        val autoscrollChanged: Boolean,
        /** Whether the autoscroll speed saved for the tab was restored */
        val autoscrollRestored: Boolean,
    )

    /** Where samples go; the full edition sets it when the app starts */
    @Volatile
    var sink: MetricsSink = MetricsSink.None

    /** The user finished zooming a tab */
    fun tabZoomFinished(state: TabDisplayState) {
        distribution("tab.zoom.font_size_sp", state.fontSizeSp.toDouble(), null, state)
    }

    /** The user released the autoscroll speed slider; at the bottom, it's recorded as stopping autoscroll */
    fun tabAutoscrollSpeedChanged(state: TabDisplayState) {
        val delayMs = state.autoscrollDelayMs
        if (delayMs == null) {
            count("tab.autoscroll.stopped", state)
        } else {
            distribution("tab.autoscroll.delay_ms", delayMs.toDouble(), MetricsSink.UNIT_MILLISECOND, state)
        }
    }

    /** The user started autoscroll */
    fun tabAutoscrollStarted(state: TabDisplayState, mode: AutoscrollMode) {
        count("tab.autoscroll.started", state, mapOf("mode" to mode.name))
    }

    /** The user switched between timed autoscroll and following the chords */
    fun tabAutoscrollModeChanged(mode: AutoscrollMode) {
        count("tab.autoscroll.mode_changed", null, mapOf("mode" to mode.name))
    }

    /** The user switched chords between sharps and flats, from [location] */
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

    /** [chordsFollowed] is how many times the position moved */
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
     * How a stretch of chord following went, once listening stops after enough sound: how much of the time it followed,
     * how soon it found the key, how often the player put it right, and how long each frame took to place.
     */
    fun tabChordFollowSession(metrics: ChordFollowSessionMetrics) {
        val attributes = mapOf(
            "calibrated" to metrics.calibrated,
            "key_from_calibration" to metrics.keyFromCalibration,
            "key_found" to (metrics.keyFoundSeconds != null),
            "tab_chords" to chordCountBucket(metrics.tabChords),
        )
        val percent = { name: String, value: Double -> distribution("tab.chord_follow.$name", value, MetricsSink.UNIT_PERCENT, null, attributes) }
        percent("following_percent", metrics.followingPercent)
        percent("listening_percent", metrics.listeningPercent)
        percent("lost_percent", metrics.lostPercent)
        percent("struggling_percent", metrics.strugglingPercent)
        percent("dropped_noise_percent", metrics.droppedNoisePercent)
        percent("dropped_no_match_percent", metrics.droppedNoMatchPercent)
        metrics.keyFoundSeconds?.let { distribution("tab.chord_follow.key_found_seconds", it, MetricsSink.UNIT_SECOND, null, attributes) }
        distribution("tab.chord_follow.key_switches", metrics.keySwitches.toDouble(), null, null, attributes)
        distribution("tab.chord_follow.switches_across_seek", metrics.switchesCountedAcrossSeek.toDouble(), null, null, attributes)
        metrics.changesWithoutResetPercent?.let { percent("changes_without_reset_percent", it) }
        metrics.smoothResetsPerChange?.let { distribution("tab.chord_follow.smooth_resets_per_change", it, null, null, attributes) }
        metrics.pausedTempoPercent?.let { percent("paused_tempo_percent", it) }
        distribution("tab.chord_follow.key_switches_refused", metrics.keySwitchesRefused.toDouble(), null, null, attributes)
        metrics.unexpectedKeyPercent?.let { percent("unexpected_key_percent", it) }
        metrics.capoKeyPercent?.let { percent("capo_key_percent", it) }
        percent("bass_heard_percent", metrics.bassHeardPercent)
        metrics.correctionsBackPercent?.let { percent("corrections_back_percent", it) }
        metrics.heldMovesPerChange?.let { distribution("tab.chord_follow.held_moves_per_change", it, null, null, attributes) }
        metrics.tapGraceTimeoutPercent?.let { percent("tap_grace_timeout_percent", it) }
        metrics.tempoMultiplePercent?.let { percent("tempo_multiple_percent", it) }
        metrics.tempoOffGridPercent?.let { percent("tempo_off_grid_percent", it) }
        for ((precision, perMinute) in metrics.correctionsPerMinute) {
            val kind = when (precision) {
                SeekPrecision.Exact -> "chord_tap"
                SeekPrecision.Near -> "line_tap"
                SeekPrecision.Scrolled -> "scroll"
            }
            distribution("tab.chord_follow.corrections_per_minute", perMinute, null, null, attributes + ("kind" to kind))
        }
        distribution("tab.chord_follow.frame_ms", metrics.frameMsMedian, MetricsSink.UNIT_MILLISECOND, null, attributes + ("percentile" to "p50"))
        distribution("tab.chord_follow.frame_ms", metrics.frameMs95, MetricsSink.UNIT_MILLISECOND, null, attributes + ("percentile" to "p95"))
    }

    /** [chords] as a few ranges, so the attribute has few values: per-frame work grows with the tab's chords */
    private fun chordCountBucket(chords: Int): String = when {
        chords < 50 -> "under_50"
        chords < 150 -> "50_149"
        chords < 400 -> "150_399"
        else -> "400_plus"
    }

    /** Chord following wasn't working well, so the user was offered to calibrate it */
    fun tabChordFollowCalibrationOffered() {
        count("tab.chord_follow.calibration_offered", null)
    }

    /**
     * The user finished calibrating chord following with [outcome]: improved, not_better, too_short or cancelled.
     * [result] gives the accuracies, as percentages, when there is one.
     */
    fun tabChordFollowCalibrated(outcome: String, result: ChordFollowCalibrationResult? = null) {
        val accuracies = result?.let {
            mapOf(
                "accuracy_before" to (it.accuracyBefore * 100).roundToInt(),
                "accuracy_after" to (it.accuracyAfter * 100).roundToInt(),
            )
        } ?: emptyMap()
        count("tab.chord_follow.calibrated", null, mapOf("outcome" to outcome) + accuracies)
    }

    /** What the user did on a tab screen, beyond zoom and autoscroll */
    data class TabActivity(
        /** Whether the tab could be rated */
        val canRate: Boolean = false,
        /** Whether the user rated it on this screen */
        val rated: Boolean = false,
        /** Whether they transposed it on this screen */
        val transposed: Boolean = false,
    )

    /** A tab screen closed: the values the user ended up at, and [seconds] it was open if [opened] is known */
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

    /** `count(tab.rating.stars)` is the number of ratings and its average the average stars given. */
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

    /** A rough count of ratings, so the attribute has few values */
    private fun votesBucket(votes: Int): String = when {
        votes <= 0 -> "0"
        votes < 10 -> "1-9"
        votes < 100 -> "10-99"
        votes < 1000 -> "100-999"
        else -> "1000+"
    }

    /** A rough length of time, so the attribute has few values */
    private fun secondsBucket(seconds: Double): String = when {
        seconds < 30 -> "<30s"
        seconds < 120 -> "30s-2m"
        seconds < 600 -> "2-10m"
        else -> "10m+"
    }

    /** How one search or search suggestions request turned out */
    enum class SearchOutcome(
        /** The `outcome` attribute's value */
        val value: String,
    ) {
        RESULTS("results"),
        NO_RESULTS("no_results"),
        /** results from a search that allows typos, since the query had no exact matches */
        FUZZY("fuzzy"),
        ERROR("error"),
    }

    /** Recorded once per backend request, so loading more pages counts each page */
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

    /** Only the query's length is recorded, never its text. */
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

    /** Longer queries' lengths are reported as this */
    private const val MAX_REPORTED_QUERY_LENGTH = 20

    /** How the user started a search from a search bar */
    enum class SearchVia(
        /** The `via` attribute's value */
        val value: String,
    ) {
        TYPED("typed"),
        SUGGESTION("suggestion"),
    }

    /** Once per search, unlike [searchPageRequested] */
    fun searchSubmitted(via: SearchVia) {
        count("search.submitted", null, mapOf("via" to via.value))
    }

    /** The user picked a tab a search bar suggested; [playlistId] is the playlist the suggestion is from, if any */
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
     * Once per screen, however many pages it loads. [kind] is "title" (a search), "tag" or "recent" (on this device), "saved" (a saved search), "artist" (an
     * artist's songs) or "song_selection" (picking the song for a new tab).
     */
    fun searchScreenOpened(kind: String) {
        // the metric keeps the name it has always had, so its history stays in one series
        count("search.performed", null, mapOf("kind" to kind))
    }

    /**
     * [instrument] and [mode] are the [com.gbros.tabslite.data.tuner.TunerInstrument] and
     * [com.gbros.tabslite.data.tuner.TunerMode] names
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

    /** The tuner screen closed after it had started listening, [durationMs] after it started */
    fun tunerSessionEnded(durationMs: Long, stringsTuned: Int, instrument: String, mode: String) {
        val attributes = mapOf(
            "instrument" to instrument,
            "mode" to mode,
        )
        distribution("tuner.session.duration_ms", durationMs.toDouble(), MetricsSink.UNIT_MILLISECOND, state = null, extra = attributes)
        distribution("tuner.session.strings_tuned", stringsTuned.coerceAtMost(MAX_REPORTED_STRINGS).toDouble(), null, state = null, extra = attributes)
    }

    /** Whether the tuner was given the microphone permission */
    fun tunerPermissionResult(granted: Boolean) {
        count(
            "tuner.permission",
            state = null,
            extra = mapOf("result" to if (granted) "granted" else "denied"),
        )
    }

    /** The user saved a custom tuning, a new one if [isNew] */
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

    /** The user played a reference tone */
    fun tunerReferenceTonePlayed(instrument: String) {
        count(
            "tuner.reference_tone.played",
            state = null,
            extra = mapOf("instrument" to instrument),
        )
    }

    /** More strings tuned are reported as this */
    private const val MAX_REPORTED_STRINGS = 12

    /**
     * So failure rates can be compared with the number of attempts (Sentry issues only count the
     * failures)
     */
    enum class Outcome(
        /** The `outcome` attribute's value */
        val value: String,
    ) {
        SUCCESS("success"),
        OFFLINE("offline"),
        /** the thing asked for doesn't exist or is blocked (e.g. a taken-down tab) */
        UNAVAILABLE("unavailable"),
        CANCELLED("cancelled"),
        /** started, but finishes later (e.g. a store purchase paid in cash) */
        PENDING("pending"),
        ERROR("error"),
    }

    /** A tab finished loading, or failed to, after [durationMs] */
    fun tabLoaded(outcome: Outcome, durationMs: Double, opened: TabOpenContext? = null) {
        distribution("tab.load.duration_ms", durationMs, MetricsSink.UNIT_MILLISECOND, null, outcomeAttributes(outcome) + opened?.attributes().orEmpty())
    }

    /** One run of playlist sync finished */
    fun playlistSyncFinished(outcome: Outcome) {
        count("playlist.sync", null, outcomeAttributes(outcome))
    }

    /** One run of syncing the searches the user saved finished */
    fun savedSearchSyncFinished(outcome: Outcome) {
        count("saved_search.sync", null, outcomeAttributes(outcome))
    }

    /** One run of syncing the user's tags finished */
    fun tagSyncFinished(outcome: Outcome) {
        count("tag.sync", null, outcomeAttributes(outcome))
    }

    /**
     * [method] is "google", "apple", "email_link" or "tv_code" (a code shown on a TV, approved on
     * another device)
     */
    fun signInFinished(method: String, outcome: Outcome) {
        count("account.sign_in", null, outcomeAttributes(outcome) + ("method" to method))
    }

    /** What came of the user wanting a notification when their tab or fix is reviewed */
    enum class OptInOutcome(
        /** The `outcome` attribute's value */
        val value: String,
    ) {
        GRANTED("granted"),
        DENIED("denied"),
        /** They allowed it, but the device couldn't be registered then */
        FAILED("failed"),
    }

    /** The user turned review notifications on, on [platform] ([com.gbros.tabslite.AppPlatform.metricName]; the website reports `web`) */
    fun reviewNotificationsOptIn(platform: String, outcome: OptInOutcome) {
        count("review_notifications.opt_in", null, mapOf("platform" to platform, "outcome" to outcome.value))
    }

    /** An admin's submission was published without review ([Outcome.PENDING] if it waits for one after all, as a fix to a tab that does) */
    fun submissionPublished(isFix: Boolean, outcome: Outcome) {
        count("tab.publish", null, outcomeAttributes(outcome) + ("kind" to if (isFix) "fix" else "tab"))
    }

    /** A Pro purchase flow finished; [plan] is "yearly" or "monthly", and [feature] the locked feature that led to it, or "none" */
    fun proPurchaseFinished(plan: String, outcome: Outcome, feature: String) {
        count("pro.purchase", null, outcomeAttributes(outcome) + mapOf("plan" to plan, "feature" to feature))
    }

    /** Pro was offered at [step] ("prompt", "page" or "checkout") because of [feature]; once per [period] ("day" or "month"), as [appActive] */
    fun proOffered(step: String, feature: String, period: String) {
        count("pro.offer", null, mapOf("step" to step, "feature" to feature, "period" to period))
    }

    /** Someone with Pro from [proSource] ([com.gbros.tabslite.data.AccountRepository.proSource]) used [feature]; once per [period], as [appActive] */
    fun proFeatureUsed(feature: String, period: String, proSource: String) {
        count("pro.feature.used", null, mapOf("feature" to feature, "period" to period, "pro_source" to proSource))
    }

    /** The notice that says who sponsors Pro was shown, naming [sponsors] of them */
    fun sponsorNoticeShown(sponsors: Int) = count("sponsor.notice_shown", null, mapOf("sponsors" to sponsors))

    /** The user tapped Thanks on that notice */
    fun sponsorThanked() = count("sponsor.thanked", null)

    /** Buying a sponsorship finished; [plan] is "once" or "yearly" */
    fun sponsorPurchaseFinished(plan: String, outcome: Outcome) = count("sponsor.purchase", null, outcomeAttributes(outcome) + ("plan" to plan))

    /** [what] is "tab", "playlist" (a playlist's tabs or songs) or "playlists" (a backup); [format] e.g. "pdf", "txt" or "json" */
    fun exportFinished(what: String, format: String, outcome: Outcome) {
        count(
            "export",
            null,
            outcomeAttributes(outcome) + mapOf("what" to what, "format" to format),
        )
    }

    /** An import of a playlist backup file finished */
    fun playlistImportFinished(outcome: Outcome) {
        count("playlist.import", null, outcomeAttributes(outcome))
    }

    /** An import of a folder of tab files ended, with [tabCount] tabs imported */
    fun folderImportFinished(outcome: Outcome, tabCount: Int) {
        count("folder.import", null, outcomeAttributes(outcome) + ("tab_count" to tabCount.coerceAtMost(MAX_REPORTED_COUNT)))
    }

    /** A phone started casting to a TV, or failed to; [kind] is how, e.g. "google_cast" or "tv_browser" */
    fun castSessionStarted(outcome: Outcome, kind: String) {
        count("cast.session", null, outcomeAttributes(outcome) + ("kind" to kind))
    }

    /** The TV opened the tab, didn't (error), or the tab couldn't be shown there (unavailable) */
    fun castTabOpened(outcome: Outcome) {
        count("cast.tab", null, outcomeAttributes(outcome))
    }

    /** Only whether it had a screenshot and an email, never what it says */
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

    /** The `outcome` attribute for [outcome] */
    private fun outcomeAttributes(outcome: Outcome) = mapOf("outcome" to outcome.value)

    /** Counts above this are reported as this, so attributes have few values */
    private const val MAX_REPORTED_COUNT = 50

    /** Sends [value] of the metric [name] to [sink], with [state]'s attributes and [extra] */
    private fun distribution(name: String, value: Double, unit: String?, state: TabDisplayState?, extra: Map<String, Any> = emptyMap()) =
        record(name) { sink.distribution(name, value, unit, attributes(state, extra)) }

    /** Sends a count of the metric [name] to [sink], with [state]'s attributes and [extra] */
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

    /** [state]'s display settings, rounded, and [extra] */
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

    /** This rounded to [decimals] decimal places */
    private fun Float.roundTo(decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10 }
        return (this * factor).roundToInt() / factor
    }
}
