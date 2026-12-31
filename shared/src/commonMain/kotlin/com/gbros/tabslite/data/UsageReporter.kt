package com.gbros.tabslite.data

import com.gbros.tabslite.AppPlatform
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.data.search.isUntouchedDefault
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.math.roundToInt
import kotlin.time.Clock

/** Which samples of a metric sent once a day and once a month to send on [today], given the [lastDay] it was: "day", then "month" if it's the month's first */
internal fun duePeriods(lastDay: LocalDate?, today: LocalDate): List<String> = when {
    lastDay == today -> emptyList()
    lastDay != null && lastDay.year == today.year && lastDay.month == today.month -> listOf("day")
    else -> listOf("day", "month")
}

/**
 * Only counts and setting values are sent, never names, descriptions or IDs. Days and months are in
 * UTC, the same as Sentry's, so a month's count of `app.active` with `period:month` is the installs that used the app.
 */
class UsageReporter(
    /** Returns the DAO the last report day is kept in and the library is read from */
    private val dataAccess: () -> DataAccess,
    /** The settings sent with each `app.active` report */
    private val settings: SettingsRepository,
    /** What the app runs on, sent with each `app.active` report */
    private val platform: AppPlatform,
    /** Whether someone is signed in and has Tabs Lite Pro, and where the use of its settings is recorded */
    private val account: AccountRepository,
    /** Today's date in UTC */
    private val today: () -> LocalDate = { Clock.System.todayIn(TimeZone.UTC) },
) {
    /** Keeps two reports from running at once */
    private val mutex = Mutex()

    /** Reports that the app was used, unless it already was today; the first report of a month also reports the library */
    suspend fun reportIfDue() = mutex.withLock {
        try {
            val day = today()
            val lastDay = dataAccess().getPreferenceValue(Preference.LAST_ACTIVE_REPORT_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (lastDay == day) return@withLock
            // before the day is saved, since it can wait and the app may be stopped meanwhile
            val (signedIn, pro) = account.awaitSignedInAndPro()
            // saved first, so a failure below can't make it report again and again
            dataAccess().upsert(Preference(Preference.LAST_ACTIVE_REPORT_DAY, day.toString()))

            val current = settings.current()
            val attributes = attributes(current, signedIn, pro)
            val periods = duePeriods(lastDay, day)
            for (period in periods) UsageMetrics.appActive(period, attributes)
            if ("month" in periods) reportLibrary()
            // chosen once and in effect ever since, so nothing else says they're used
            current.proFeaturesInEffect().forEach(account::onProFeatureInUse)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't report usage: ${ex.message}", ex, "metrics.usage_report")
        }
    }

    /** Reports how many playlists and tabs are kept, and the size of each playlist (at most [MAX_REPORTED_PLAYLISTS]) */
    private suspend fun reportLibrary() {
        val playlists = dataAccess().getPlaylistSizes()
        val userPlaylists = playlists.filter { !it.isFavorites }
        UsageMetrics.libraryStat("playlists", userPlaylists.size)
        UsageMetrics.libraryStat("playlists_with_description", userPlaylists.count { it.hasDescription })
        UsageMetrics.libraryStat("playlist_tabs", userPlaylists.sumOf { it.tabCount })
        UsageMetrics.libraryStat("favorites", playlists.firstOrNull { it.isFavorites }?.tabCount ?: 0)
        UsageMetrics.libraryStat("downloaded_tabs", dataAccess().countDownloadedTabs())
        UsageMetrics.libraryStat("tags", dataAccess().getTags().size)
        UsageMetrics.libraryStat("tagged_tabs", dataAccess().countTabsWithTags())
        UsageMetrics.libraryStat("saved_searches", dataAccess().getSavedSearches().count { !it.isUntouchedDefault })
        // one sample per playlist, for the average size; a few people have hundreds
        for (playlist in playlists.sortedByDescending { it.isFavorites }.take(MAX_REPORTED_PLAYLISTS)) {
            // Favorites comes with a description of its own
            UsageMetrics.libraryPlaylist(if (playlist.isFavorites) "favorites" else "playlist", playlist.tabCount, playlist.hasDescription && !playlist.isFavorites)
        }
        AppLog.d(TAG, "Reported monthly usage for ${playlists.size} playlists")
    }

    /** Each has few values, so the share of users on each can be counted */
    private fun attributes(settings: Settings, signedIn: Boolean, pro: Boolean): Map<String, Any> {
        return mapOf(
            // not "platform", which Sentry's search refuses as an attribute
            "app_platform" to platform.metricName,
            "signed_in" to signedIn,
            "pro" to pro,
            "pro_source" to account.proSource,
            "setting.theme" to settings.appTheme.name,
            "setting.font_style" to settings.fontStyle.name,
            "setting.song_columns" to settings.songColumns.name,
            "setting.compact_spacing" to settings.compactSpacing,
            "setting.fit_song_on_page" to settings.fitSongOnPage,
            "setting.tab_view_mode" to settings.tabViewMode.name,
            "setting.instrument" to settings.instrument.name,
            "setting.chord_notation" to settings.chordNotation.name,
            "setting.use_flats" to settings.useFlats,
            "setting.pin_chords" to settings.pinChords,
            "setting.pin_chords_landscape" to settings.pinChordsInLandscape,
            "setting.pinned_chord_columns" to (settings.pinnedChordColumns?.toString() ?: "auto"),
            "setting.page_turner_mode" to settings.pageTurnerMode.name,
            "setting.autoscroll_mode" to settings.autoscrollMode.name,
            "setting.autoscroll_speed" to settings.autoscrollSpeed.roundToStep(0.05f),
            "setting.autoscroll_button_opacity" to settings.autoscrollButtonOpacity.roundToStep(0.1f),
            "setting.immersive_mode" to settings.immersiveMode.name,
            "setting.volume_keys_set_speed" to settings.volumeKeysSetSpeed,
            "setting.keep_play_history" to settings.keepPlayHistory,
            "setting.chord_simplify_level" to settings.chordSimplifyLevel,
            "setting.chord_simplify_custom" to settings.chordSimplifyCustom,
            "setting.chord_tuning_changed" to settings.chordTunings.any { (instrument, notes) -> notes != ChordTuning.standard(instrument)?.notes },
            "setting.search_tab_types" to settings.searchTabTypes.map { it.name }.sorted().joinToString(","),
            "setting.favorites_sort" to settings.favoritesSort.name,
            "setting.popular_sort" to settings.popularSort.name,
            "setting.playlist_sort" to settings.playlistSort.name,
            "setting.tuner_mode" to settings.tunerMode.name,
            "setting.tuner_a4_hz" to settings.tunerA4Hz.roundToInt(),
            "setting.tuner_haptics" to settings.tunerHaptics,
            "setting.custom_tunings" to settings.customTunings.size.coerceAtMost(MAX_REPORTED_COUNT),
        )
    }

    /** This rounded to the nearest multiple of [step], to two decimal places */
    private fun Float.roundToStep(step: Float): Double = ((this / step).roundToInt() * step * 100).roundToInt() / 100.0

    private companion object {
        /** The most playlists whose sizes are reported, Favorites first */
        const val MAX_REPORTED_PLAYLISTS = 100
        /** The highest number of custom tunings reported; more are reported as this */
        const val MAX_REPORTED_COUNT = 10
    }
}
