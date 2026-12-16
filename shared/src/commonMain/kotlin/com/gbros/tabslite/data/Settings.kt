package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.StoredCustomTuning
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * The user's settings, with their defaults. Stored as rows in the [Preference] table; a missing or
 * unreadable row means the default.
 */
data class Settings(
    val favoritesSort: SortBy = SortBy.DateAdded,
    val popularSort: SortBy = SortBy.Popularity,
    val playlistSort: PlaylistsSortBy = PlaylistsSortBy.Name,

    /**
     * The last-used autoscroll speed slider position (0 to 1), for tabs without their own saved speed
     */
    val autoscrollSpeed: Float = 0.5f,
    val instrument: Instrument = Instrument.Guitar,
    val useFlats: Boolean = false,

    /**
     * How chord and note names are shown
     */
    val chordNotation: ChordNotation = ChordNotation.English,
    val appTheme: ThemeSelection = ThemeSelection.System,
    val pinChords: Boolean = false,

    /**
     * How many chords wide the pinned chords are in landscape, in every tab, or null to fit the
     * chords to the screen until the user chooses. A narrow screen can show fewer.
     */
    val pinnedChordColumns: Int? = null,
    val fontStyle: FontStyle = FontStyle.Modern,
    val pageTurnerMode: PageTurnerMode = PageTurnerMode.Autoscroll,
    val autoscrollMode: AutoscrollMode = AutoscrollMode.Timed,

    /**
     * How opaque the autoscroll button is while autoscroll runs, from 0 (hidden, and taps pass
     * through it) to 1. A Tabs Lite Pro setting, so read it with [autoscrollButtonOpacity] (isPlus).
     */
    val autoscrollButtonOpacity: Float = DEFAULT_AUTOSCROLL_BUTTON_OPACITY,

    /**
     * Whether the status and navigation bars are hidden on the tab screen while autoscroll runs. A
     * Tabs Lite Pro setting, so read it with [autoscrollHideSystemBars] (isPlus).
     */
    val autoscrollHideSystemBars: Boolean = false,

    /**
     * The id of the tuning selected in the tuner, or null if none has been picked yet
     */
    val tunerTuningId: String? = null,
    val tunerMode: TunerMode = TunerMode.Auto,
    val tunerA4Hz: Double = Note.DEFAULT_A4_HZ,
    val tunerHaptics: Boolean = true,
    val customTunings: List<Tuning> = emptyList(),

    /**
     * Which kinds of tab search shows. Never empty.
     */
    val searchTabTypes: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES,

    /**
     * How far chords are simplified, from 0 (majors only) to [ChordProfile.ORIGINAL_LEVEL] (every
     * chord as written)
     */
    val chordSimplifyLevel: Int = ChordProfile.ORIGINAL_LEVEL,

    /**
     * Whether [chordCustomization] is on. It only applies with Tabs Lite Pro.
     */
    val chordSimplifyCustom: Boolean = false,
    val chordCustomization: ChordCustomization = ChordCustomization(),

    /**
     * The tuning chosen for each instrument's chord diagrams, by the tuning's notes. An instrument
     * that isn't in it uses its standard tuning.
     */
    val chordTunings: Map<Instrument, String> = emptyMap(),

    /**
     * Whether the search bar suggests the song another app is playing. It also needs notification
     * access, which the user grants in the system settings.
     */
    val suggestNowPlaying: Boolean = false,

    /**
     * Whether the user has closed the search bar's banner offering [suggestNowPlaying], so it's
     * never shown again
     */
    val nowPlayingBannerDismissed: Boolean = false,

    /**
     * Whether the user asked not to see which files Import tab reads again, so the menu's Import
     * tab opens the file picker straight away
     */
    val importTabFormatsDismissed: Boolean = false,
) {
    /**
     * The chords to show with these settings, or null for every chord as written
     */
    fun chordProfile(isPlus: Boolean): ChordProfile? =
        ChordProfile.effective(chordSimplifyLevel, chordCustomization.takeIf { chordSimplifyCustom && isPlus })

    /**
     * The tuning to show [instrument]'s chords in: the chosen one, or the standard tuning if none
     * was chosen or the chosen one needs Tabs Lite Pro and [isPlus] is false. Null for an
     * instrument without strings.
     */
    fun chordTuning(instrument: Instrument, isPlus: Boolean): ChordTuning? =
        ChordTuning.find(instrument, chordTunings[instrument])?.takeIf { !it.isPlus || isPlus }
            ?: ChordTuning.standard(instrument)

    /**
     * How opaque the autoscroll button is while autoscroll runs: as chosen with Tabs Lite Pro, or
     * the default without it. The chosen opacity is kept, so it's back if Pro is.
     */
    fun autoscrollButtonOpacity(isPlus: Boolean): Float =
        if (isPlus) autoscrollButtonOpacity else DEFAULT_AUTOSCROLL_BUTTON_OPACITY

    /**
     * Whether the system bars are hidden while autoscroll runs: as chosen with Tabs Lite Pro, and
     * never without it
     */
    fun autoscrollHideSystemBars(isPlus: Boolean): Boolean = isPlus && autoscrollHideSystemBars

    companion object {
        private const val TAG = "tabslite.Settings"

        private const val DEFAULT_AUTOSCROLL_BUTTON_OPACITY = 0.5f

        /**
         * Read settings from the stored preference values, keyed by [Preference] name
         */
        fun fromPreferences(values: Map<String, String>): Settings {
            val defaults = Settings()
            return Settings(
                favoritesSort = values[Preference.FAVORITES_SORT].toEnumOr(defaults.favoritesSort),
                popularSort = values[Preference.POPULAR_SORT].toEnumOr(defaults.popularSort),
                playlistSort = values[Preference.PLAYLIST_SORT].toEnumOr(defaults.playlistSort),
                autoscrollSpeed = values[Preference.AUTOSCROLL_DELAY]?.toFloatOrNull() ?: defaults.autoscrollSpeed,
                instrument = values[Preference.INSTRUMENT].toEnumOr(defaults.instrument),
                useFlats = values[Preference.USE_FLATS]?.toBooleanStrictOrNull() ?: defaults.useFlats,
                chordNotation = values[Preference.CHORD_NOTATION].toEnumOr(defaults.chordNotation),
                appTheme = values[Preference.APP_THEME].toEnumOr(defaults.appTheme),
                pinChords = values[Preference.PIN_CHORDS]?.toBooleanStrictOrNull() ?: defaults.pinChords,
                pinnedChordColumns = values[Preference.PINNED_CHORD_COLUMNS]?.toIntOrNull()?.takeIf { it >= 1 },
                fontStyle = values[Preference.FONT_STYLE].toEnumOr(defaults.fontStyle),
                pageTurnerMode = values[Preference.PAGE_TURNER_MODE].toEnumOr(defaults.pageTurnerMode),
                autoscrollMode = values[Preference.AUTOSCROLL_MODE].toEnumOr(defaults.autoscrollMode),
                autoscrollButtonOpacity = values[Preference.AUTOSCROLL_BUTTON_OPACITY]?.toFloatOrNull()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
                    ?: defaults.autoscrollButtonOpacity,
                autoscrollHideSystemBars = values[Preference.AUTOSCROLL_HIDE_SYSTEM_BARS]?.toBooleanStrictOrNull()
                    ?: defaults.autoscrollHideSystemBars,
                tunerTuningId = values[Preference.TUNER_TUNING_ID],
                tunerMode = values[Preference.TUNER_MODE].toEnumOr(defaults.tunerMode),
                tunerA4Hz = values[Preference.TUNER_A4]?.toDoubleOrNull()?.coerceIn(Note.MIN_A4_HZ, Note.MAX_A4_HZ) ?: defaults.tunerA4Hz,
                tunerHaptics = values[Preference.TUNER_HAPTICS]?.toBooleanStrictOrNull() ?: defaults.tunerHaptics,
                customTunings = parseCustomTunings(values[Preference.TUNER_CUSTOM_TUNINGS]),
                searchTabTypes = parseTabTypes(values[Preference.SEARCH_TAB_TYPES]) ?: defaults.searchTabTypes,
                chordSimplifyLevel = values[Preference.CHORD_SIMPLIFY_LEVEL]?.toIntOrNull()?.takeIf { it in 0..ChordProfile.ORIGINAL_LEVEL }
                    ?: defaults.chordSimplifyLevel,
                chordSimplifyCustom = values[Preference.CHORD_SIMPLIFY_CUSTOM]?.toBooleanStrictOrNull() ?: defaults.chordSimplifyCustom,
                chordCustomization = parseChordCustomization(values[Preference.CHORD_SIMPLIFY_CUSTOMIZATION]),
                chordTunings = parseChordTunings(values[Preference.CHORD_TUNINGS]),
                suggestNowPlaying = values[Preference.SEARCH_SUGGEST_NOW_PLAYING]?.toBooleanStrictOrNull() ?: defaults.suggestNowPlaying,
                nowPlayingBannerDismissed = values[Preference.NOW_PLAYING_BANNER_DISMISSED]?.toBooleanStrictOrNull()
                    ?: defaults.nowPlayingBannerDismissed,
                importTabFormatsDismissed = values[Preference.IMPORT_TAB_FORMATS_DISMISSED]?.toBooleanStrictOrNull()
                    ?: defaults.importTabFormatsDismissed,
            )
        }

        /**
         * The known tunings in a JSON map of instrument name to tuning notes; unknown instruments
         * and tunings are left out
         */
        private fun parseChordTunings(json: String?): Map<Instrument, String> {
            if (json.isNullOrBlank()) return emptyMap()
            return try {
                Json.decodeFromString<Map<String, String>>(json).mapNotNull { (name, notes) ->
                    val instrument = Instrument.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                    if (ChordTuning.forInstrument(instrument).none { it.notes == notes }) return@mapNotNull null
                    instrument to notes
                }.toMap()
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't read chord tunings: ${ex.message}", ex)
                emptyMap()
            }
        }

        private inline fun <reified T : Enum<T>> String?.toEnumOr(default: T): T =
            enumValues<T>().firstOrNull { it.name == this } ?: default

        /**
         * The types in a comma-separated list of [TabType] names, or null if it names none
         */
        private fun parseTabTypes(names: String?): Set<TabType>? {
            val types = names?.split(',')?.mapNotNull { name -> TabType.entries.firstOrNull { it.name == name.trim() } }?.toSet()
            return types?.ifEmpty { null }
        }

        private fun parseCustomTunings(json: String?): List<Tuning> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                Json.decodeFromString<List<StoredCustomTuning>>(json).mapNotNull { it.toTuning() }
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't read custom tunings: ${ex.message}", ex)
                emptyList()
            }
        }

        internal fun parseChordCustomization(json: String?): ChordCustomization {
            if (json.isNullOrBlank()) return ChordCustomization()
            return try {
                Json.decodeFromString<ChordCustomization>(json)
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't read chord customization: ${ex.message}", ex)
                ChordCustomization()
            }
        }
    }
}

/**
 * Reads and saves the user's [Settings]
 */
class SettingsRepository(private val dataAccess: DataAccess) {
    /**
     * The current settings, updated whenever one changes
     */
    val settings: Flow<Settings> = dataAccess.observePreferences()
        .map { rows -> Settings.fromPreferences(rows.associate { row -> row.name to row.value }) }
        .distinctUntilChanged()

    /**
     * One setting, updated only when that setting changes
     */
    fun <T> observe(setting: (Settings) -> T): Flow<T> = settings.map(setting).distinctUntilChanged()

    suspend fun current(): Settings = settings.first()

    suspend fun setFavoritesSort(sortBy: SortBy) = save(Preference.FAVORITES_SORT, sortBy.name)
    suspend fun setPopularSort(sortBy: SortBy) = save(Preference.POPULAR_SORT, sortBy.name)
    suspend fun setPlaylistSort(sortBy: PlaylistsSortBy) = save(Preference.PLAYLIST_SORT, sortBy.name)
    suspend fun setAutoscrollSpeed(sliderPosition: Float) = save(Preference.AUTOSCROLL_DELAY, sliderPosition.toString())
    suspend fun setInstrument(instrument: Instrument) = save(Preference.INSTRUMENT, instrument.name)
    suspend fun setUseFlats(useFlats: Boolean) = save(Preference.USE_FLATS, useFlats.toString())
    suspend fun setChordNotation(notation: ChordNotation) = save(Preference.CHORD_NOTATION, notation.name)
    suspend fun setAppTheme(theme: ThemeSelection) = save(Preference.APP_THEME, theme.name)
    suspend fun setPinChords(pinChords: Boolean) = save(Preference.PIN_CHORDS, pinChords.toString())
    suspend fun setPinnedChordColumns(columns: Int) = save(Preference.PINNED_CHORD_COLUMNS, columns.coerceAtLeast(1).toString())
    suspend fun setFontStyle(style: FontStyle) = save(Preference.FONT_STYLE, style.name)
    suspend fun setPageTurnerMode(mode: PageTurnerMode) = save(Preference.PAGE_TURNER_MODE, mode.name)
    suspend fun setAutoscrollMode(mode: AutoscrollMode) = save(Preference.AUTOSCROLL_MODE, mode.name)
    suspend fun setAutoscrollButtonOpacity(opacity: Float) =
        save(Preference.AUTOSCROLL_BUTTON_OPACITY, opacity.coerceIn(0f, 1f).toString())
    suspend fun setAutoscrollHideSystemBars(hide: Boolean) = save(Preference.AUTOSCROLL_HIDE_SYSTEM_BARS, hide.toString())
    suspend fun setTunerTuningId(tuningId: String) = save(Preference.TUNER_TUNING_ID, tuningId)
    suspend fun setTunerMode(mode: TunerMode) = save(Preference.TUNER_MODE, mode.name)
    suspend fun setTunerA4Hz(hz: Double) = save(Preference.TUNER_A4, hz.coerceIn(Note.MIN_A4_HZ, Note.MAX_A4_HZ).toString())
    suspend fun setTunerHaptics(enabled: Boolean) = save(Preference.TUNER_HAPTICS, enabled.toString())
    suspend fun setCustomTunings(tunings: List<Tuning>) =
        save(Preference.TUNER_CUSTOM_TUNINGS, Json.encodeToString(tunings.map { it.toStored() }))

    suspend fun setSearchTabTypes(types: Set<TabType>) {
        require(types.isNotEmpty()) { "Search needs at least one tab type" }
        save(Preference.SEARCH_TAB_TYPES, TabType.entries.filter { it in types }.joinToString(",") { it.name })
    }

    suspend fun setChordSimplifyLevel(level: Int) = dataAccess.upsert(simplifyLevelRow(level))
    suspend fun setChordSimplifyCustom(enabled: Boolean) = save(Preference.CHORD_SIMPLIFY_CUSTOM, enabled.toString())

    /** Sets the simplify slider [level] and the changes to it together, so chords never show one without the other */
    suspend fun setChordSimplify(level: Int, customization: ChordCustomization) = dataAccess.upsertPreferences(
        listOf(
            simplifyLevelRow(level),
            Preference(Preference.CHORD_SIMPLIFY_CUSTOMIZATION, Json.encodeToString(customization)),
        ),
    )

    private fun simplifyLevelRow(level: Int) = Preference(Preference.CHORD_SIMPLIFY_LEVEL, level.coerceIn(0, ChordProfile.ORIGINAL_LEVEL).toString())

    suspend fun setSuggestNowPlaying(enabled: Boolean) = save(Preference.SEARCH_SUGGEST_NOW_PLAYING, enabled.toString())
    suspend fun setNowPlayingBannerDismissed(dismissed: Boolean) = save(Preference.NOW_PLAYING_BANNER_DISMISSED, dismissed.toString())
    suspend fun setImportTabFormatsDismissed(dismissed: Boolean) = save(Preference.IMPORT_TAB_FORMATS_DISMISSED, dismissed.toString())

    /**
     * Show [tuning]'s instrument's chords in [tuning] from now on
     */
    suspend fun setChordTuning(tuning: ChordTuning) {
        val tunings = current().chordTunings + (tuning.instrument to tuning.notes)
        save(Preference.CHORD_TUNINGS, Json.encodeToString(tunings.mapKeys { it.key.name }))
    }

    private suspend fun save(name: String, value: String) = dataAccess.upsert(Preference(name, value))
}
