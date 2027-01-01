package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.audio.ChordFollowCalibration
import com.gbros.tabslite.data.cast.SavedTv
import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.StoredCustomTuning
import com.gbros.tabslite.data.tuner.TunerMode
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** Stored as rows in the [Preference] table; a missing or unreadable row means the default. */
data class Settings(
    /** The order Favorites is shown in; one that needs a play history ([SortBy.usesPlayHistory]) only applies while a play history is kept */
    val favoritesSort: SortBy = SortBy.DateAdded,
    /** The order Popular is shown in */
    val popularSort: SortBy = SortBy.Popularity,
    /** The order the user's playlists are listed in */
    val playlistSort: PlaylistsSortBy = PlaylistsSortBy.Name,

    /** Slider position (0 to 1), for tabs without their own saved speed */
    val autoscrollSpeed: Float = 0.5f,
    /** The instrument chords are shown for */
    val instrument: Instrument = Instrument.Guitar,
    /** Whether chord and note names are written with flats rather than sharps */
    val useFlats: Boolean = false,
    /** How chord and note names are written */
    val chordNotation: ChordNotation = ChordNotation.English,
    /** The app's theme */
    val appTheme: ThemeSelection = ThemeSelection.System,

    /**
     * In portrait. Landscape has its own setting, since the chords go down the side there rather
     * than taking height from the tab.
     */
    val pinChords: Boolean = false,
    /** Whether the chords are pinned down the side of the tab in landscape */
    val pinChordsInLandscape: Boolean = true,

    /** Null to fit the chords to the screen until the user chooses. A narrow screen can show fewer. */
    val pinnedChordColumns: Int? = null,
    /** How many rows of chords are pinned across the top in portrait; null for one, until the user drags it taller */
    val pinnedChordRows: Int? = null,
    /** The font tab content is shown in */
    val fontStyle: FontStyle = FontStyle.Modern,
    /** How many columns songs are shown in, where there's room for more than one. Android phones and tablets only. */
    val songColumns: SongColumns = SongColumns.One,
    /** Whether songs have less space between their lines and sections, to fit more on the screen. Android only. */
    val compactSpacing: Boolean = false,
    /** Whether each song's text is sized so the whole song fits on the page, rather than as zoomed. Android phones and tablets only. */
    val fitSongOnPage: Boolean = false,
    /** How much of a tab is shown; a tab with nothing to show that way is shown whole */
    val tabViewMode: TabViewMode = TabViewMode.Default,
    /** What a page turner, foot pedal or keyboard press does on the tab screen */
    val pageTurnerMode: PageTurnerMode = PageTurnerMode.Autoscroll,
    /** How autoscroll moves through a tab */
    val autoscrollMode: AutoscrollMode = AutoscrollMode.Timed,

    /** From 0 to 1. A Tabs Lite Pro setting, so read it with [autoscrollButtonOpacity] (isPlus). */
    val autoscrollButtonOpacity: Float = DEFAULT_AUTOSCROLL_BUTTON_OPACITY,

    /** When the system bars are hidden on the tab screen. [ImmersiveMode.Always] needs Pro, so read it with [immersiveMode] (isPlus). */
    val immersiveMode: ImmersiveMode = DEFAULT_IMMERSIVE_MODE,
    /** Whether the volume keys change the autoscroll speed while autoscroll runs. Android phones and tablets only. */
    val volumeKeysSetSpeed: Boolean = true,
    /** Whether the message that the volume keys change the autoscroll speed, which offers to turn that off, has been shown */
    val volumeKeysTipShown: Boolean = false,
    /** The ID of the tuning selected in the tuner, or null if none has been picked yet */
    val tunerTuningId: String? = null,
    /** The tuner's mode */
    val tunerMode: TunerMode = TunerMode.Auto,
    /** The tuner's reference pitch for A4, in Hz, between [Note.MIN_A4_HZ] and [Note.MAX_A4_HZ] */
    val tunerA4Hz: Double = Note.DEFAULT_A4_HZ,
    /** Whether the tuner vibrates when another string comes in tune */
    val tunerHaptics: Boolean = true,
    /** The tunings the user made for the tuner; ones that can't be read are left out */
    val customTunings: List<Tuning> = emptyList(),
    /** The IDs of the tunings starred in the tuner, in the order they were starred; one may no longer exist ([TuningPresets.favorites]) */
    val favoriteTuningIds: List<String> = emptyList(),

    /** Never empty */
    val searchTabTypes: Set<TabType> = TabType.DEFAULT_SEARCH_TYPES,

    /** From 0 (majors only) to [ChordProfile.ORIGINAL_LEVEL] (every chord as written) */
    val chordSimplifyLevel: Int = ChordProfile.ORIGINAL_LEVEL,

    /** Whether [chordCustomization] is on. It only applies with Tabs Lite Pro. */
    val chordSimplifyCustom: Boolean = false,
    /** The user's changes to the simplify levels' chords */
    val chordCustomization: ChordCustomization = ChordCustomization(),

    /** By the tuning's notes. An instrument that isn't in it uses its standard tuning. */
    val chordTunings: Map<Instrument, String> = emptyMap(),
    /** How chord following reads this device's microphone, from the last calibration that helped */
    val chordFollowCalibration: ChordFollowCalibration = ChordFollowCalibration.DEFAULT,
    /** Whether the user asked not to be shown again which formats Import tab reads */
    val importTabFormatsDismissed: Boolean = false,
    /** Whether the user closed the card that offers the guide to writing tabs */
    val tabGuideCardDismissed: Boolean = false,
    /** Whether the tip that a long press opens a chord's chart while following chords has been shown */
    val chordFollowTapTipShown: Boolean = false,
    /** The Apple TVs that were cast to, which the cast picker lists even while the app is closed there */
    val savedAppleTvs: List<SavedTv> = emptyList(),
    /** Whether an admin's account does what only admins can. It means nothing for other accounts, so read [AccountRepository.isAdmin]. */
    val adminMode: Boolean = false,
    /** Whether the tabs opened and played are remembered on this device */
    val keepPlayHistory: Boolean = true,
    /** Whether the "Recently played" saved search was added, so it isn't added again once it's deleted */
    val recentlyPlayedAdded: Boolean = false,
    /** Whether the dialog that says what saved searches are has been shown */
    val savedSearchesExplained: Boolean = false,
    /** Whether the user chose to keep the notes they write signed out on this device, so saving one no longer asks to sign in */
    val savesNotesOnDevice: Boolean = false,
    /** Whether the user wants a notification on this device when moderators answer; it needs the system's permission too ([ReviewNotificationRepository.status]) */
    val reviewNotifications: Boolean = false,
) {
    /** Null for every chord as written */
    fun chordProfile(isPlus: Boolean): ChordProfile? =
        ChordProfile.effective(chordSimplifyLevel, chordCustomization.takeIf { chordSimplifyCustom && isPlus })

    /** Null for an instrument without strings */
    fun chordTuning(instrument: Instrument, isPlus: Boolean): ChordTuning? =
        ChordTuning.find(instrument, chordTunings[instrument])?.takeIf { !it.isPlus || isPlus }
            ?: ChordTuning.standard(instrument)

    /** The chosen opacity is kept without Pro, so it's back if Pro is */
    fun autoscrollButtonOpacity(isPlus: Boolean): Float =
        if (isPlus) autoscrollButtonOpacity else DEFAULT_AUTOSCROLL_BUTTON_OPACITY

    /** The default in place of a mode that needs Pro without it; the choice is kept, so it's back if Pro is */
    fun immersiveMode(isPlus: Boolean): ImmersiveMode =
        if (immersiveMode.needsPro && !isPlus) DEFAULT_IMMERSIVE_MODE else immersiveMode

    /** The Pro features that are on because of these settings, for someone with Pro */
    fun proFeaturesInEffect(): List<ProFeature> = buildList {
        if (immersiveMode.needsPro) add(ProFeature.Immersive)
        if (autoscrollButtonOpacity != DEFAULT_AUTOSCROLL_BUTTON_OPACITY) add(ProFeature.ButtonOpacity)
        if (chordSimplifyCustom) add(ProFeature.Simplify)
        if (instrument.isPlus) add(ProFeature.ChordInstrument)
        if (chordTuning(instrument, isPlus = true)?.isPlus == true) add(ProFeature.ChordTuning)
    }

    companion object {
        /** Log tag */
        private const val TAG = "tabslite.Settings"

        /** The autoscroll button's opacity until one is chosen, and always without Tabs Lite Pro */
        private const val DEFAULT_AUTOSCROLL_BUTTON_OPACITY = 0.5f

        /** When the system bars are hidden until the user chooses, and in place of a mode that needs Pro without it */
        private val DEFAULT_IMMERSIVE_MODE = ImmersiveMode.WhileAutoscrolling

        /** Settings from stored values keyed by [Preference] name; a missing or unreadable value is the default */
        fun fromPreferences(values: Map<String, String>): Settings {
            val defaults = Settings()
            return Settings(
                favoritesSort = values[Preference.FAVORITES_SORT].toEnumOr(defaults.favoritesSort),
                popularSort = values[Preference.POPULAR_SORT].toEnumOr(defaults.popularSort).takeIf { it in SortBy.FOR_POPULAR } ?: defaults.popularSort,
                playlistSort = values[Preference.PLAYLIST_SORT].toEnumOr(defaults.playlistSort),
                autoscrollSpeed = values[Preference.AUTOSCROLL_DELAY]?.toFloatOrNull() ?: defaults.autoscrollSpeed,
                instrument = values[Preference.INSTRUMENT].toEnumOr(defaults.instrument),
                useFlats = values[Preference.USE_FLATS]?.toBooleanStrictOrNull() ?: defaults.useFlats,
                chordNotation = values[Preference.CHORD_NOTATION].toEnumOr(defaults.chordNotation),
                appTheme = values[Preference.APP_THEME].toEnumOr(defaults.appTheme),
                pinChords = values[Preference.PIN_CHORDS]?.toBooleanStrictOrNull() ?: defaults.pinChords,
                pinChordsInLandscape = values[Preference.PIN_CHORDS_LANDSCAPE]?.toBooleanStrictOrNull() ?: defaults.pinChordsInLandscape,
                pinnedChordColumns = values[Preference.PINNED_CHORD_COLUMNS]?.toIntOrNull()?.takeIf { it >= 1 },
                pinnedChordRows = values[Preference.PINNED_CHORD_ROWS]?.toIntOrNull()?.takeIf { it >= 1 },
                fontStyle = values[Preference.FONT_STYLE].toEnumOr(defaults.fontStyle),
                songColumns = values[Preference.SONG_COLUMNS].toEnumOr(defaults.songColumns),
                compactSpacing = values[Preference.COMPACT_SPACING]?.toBooleanStrictOrNull() ?: defaults.compactSpacing,
                fitSongOnPage = values[Preference.FIT_SONG_ON_PAGE]?.toBooleanStrictOrNull() ?: defaults.fitSongOnPage,
                tabViewMode = values[Preference.TAB_VIEW_MODE].toEnumOr(defaults.tabViewMode),
                pageTurnerMode = values[Preference.PAGE_TURNER_MODE].toEnumOr(defaults.pageTurnerMode),
                autoscrollMode = values[Preference.AUTOSCROLL_MODE].toEnumOr(defaults.autoscrollMode),
                autoscrollButtonOpacity = values[Preference.AUTOSCROLL_BUTTON_OPACITY]?.toFloatOrNull()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
                    ?: defaults.autoscrollButtonOpacity,
                immersiveMode = parseImmersiveMode(values[Preference.IMMERSIVE_MODE]) ?: defaults.immersiveMode,
                volumeKeysSetSpeed = values[Preference.VOLUME_KEYS_SET_SPEED]?.toBooleanStrictOrNull() ?: defaults.volumeKeysSetSpeed,
                volumeKeysTipShown = values[Preference.VOLUME_KEYS_TIP_SHOWN]?.toBooleanStrictOrNull() ?: defaults.volumeKeysTipShown,
                tunerTuningId = values[Preference.TUNER_TUNING_ID],
                tunerMode = values[Preference.TUNER_MODE].toEnumOr(defaults.tunerMode),
                tunerA4Hz = values[Preference.TUNER_A4]?.toDoubleOrNull()?.coerceIn(Note.MIN_A4_HZ, Note.MAX_A4_HZ) ?: defaults.tunerA4Hz,
                tunerHaptics = values[Preference.TUNER_HAPTICS]?.toBooleanStrictOrNull() ?: defaults.tunerHaptics,
                customTunings = parseCustomTunings(values[Preference.TUNER_CUSTOM_TUNINGS]),
                favoriteTuningIds = parseFavoriteTunings(values[Preference.TUNER_FAVORITE_TUNINGS]),
                searchTabTypes = parseTabTypes(values[Preference.SEARCH_TAB_TYPES]) ?: defaults.searchTabTypes,
                chordSimplifyLevel = values[Preference.CHORD_SIMPLIFY_LEVEL]?.toIntOrNull()?.takeIf { it in 0..ChordProfile.ORIGINAL_LEVEL }
                    ?: defaults.chordSimplifyLevel,
                chordSimplifyCustom = values[Preference.CHORD_SIMPLIFY_CUSTOM]?.toBooleanStrictOrNull() ?: defaults.chordSimplifyCustom,
                chordCustomization = parseChordCustomization(values[Preference.CHORD_SIMPLIFY_CUSTOMIZATION]),
                chordTunings = parseChordTunings(values[Preference.CHORD_TUNINGS]),
                chordFollowCalibration = parseChordFollowCalibration(values[Preference.CHORD_FOLLOW_CALIBRATION]),
                importTabFormatsDismissed = values[Preference.IMPORT_TAB_FORMATS_DISMISSED]?.toBooleanStrictOrNull()
                    ?: defaults.importTabFormatsDismissed,
                tabGuideCardDismissed = values[Preference.TAB_GUIDE_CARD_DISMISSED]?.toBooleanStrictOrNull()
                    ?: defaults.tabGuideCardDismissed,
                chordFollowTapTipShown = values[Preference.CHORD_FOLLOW_TAP_TIP_SHOWN]?.toBooleanStrictOrNull()
                    ?: defaults.chordFollowTapTipShown,
                savedAppleTvs = parseSavedAppleTvs(values[Preference.SAVED_APPLE_TVS]),
                adminMode = values[Preference.ADMIN_MODE]?.toBooleanStrictOrNull() ?: defaults.adminMode,
                keepPlayHistory = values[Preference.KEEP_PLAY_HISTORY]?.toBooleanStrictOrNull() ?: defaults.keepPlayHistory,
                recentlyPlayedAdded = values[Preference.RECENTLY_PLAYED_ADDED]?.toBooleanStrictOrNull() ?: defaults.recentlyPlayedAdded,
                savedSearchesExplained = values[Preference.SAVED_SEARCHES_EXPLAINED]?.toBooleanStrictOrNull() ?: defaults.savedSearchesExplained,
                savesNotesOnDevice = values[Preference.SAVES_NOTES_ON_DEVICE]?.toBooleanStrictOrNull() ?: defaults.savesNotesOnDevice,
                reviewNotifications = values[Preference.REVIEW_NOTIFICATIONS]?.toBooleanStrictOrNull() ?: defaults.reviewNotifications,
            )
        }

        /**
         * What [convert] makes of the value [format] reads from [json], or [default] if it's missing or unreadable, which is logged as [what].
         * [format] is strict unless given, so a value with fields a newer version added counts as unreadable.
         */
        private inline fun <reified Stored, T> parseJson(json: String?, what: String, default: T, format: Json = Json, convert: (Stored) -> T): T {
            if (json.isNullOrBlank()) return default
            return try {
                convert(format.decodeFromString<Stored>(json))
            } catch (ex: Exception) {
                AppLog.w(TAG, "Couldn't read $what: ${ex.message}", ex)
                default
            }
        }

        /** The known tunings in a JSON map of instrument name to notes; unknown instruments and tunings are left out */
        private fun parseChordTunings(json: String?): Map<Instrument, String> = parseJson(json, "chord tunings", default = emptyMap()) { stored: Map<String, String> ->
            stored.mapNotNull { (name, notes) ->
                val instrument = Instrument.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                if (ChordTuning.forInstrument(instrument).none { it.notes == notes }) return@mapNotNull null
                instrument to notes
            }.toMap()
        }

        /** The constant named by this, or [default] if there's none */
        private inline fun <reified T : Enum<T>> String?.toEnumOr(default: T): T =
            enumValues<T>().firstOrNull { it.name == this } ?: default

        /** Null if it's missing or unknown. Up to 5.2.0 it was on or off, which people who chose one of them still have stored. */
        private fun parseImmersiveMode(value: String?): ImmersiveMode? = when (value) {
            "true" -> ImmersiveMode.Always
            "false" -> ImmersiveMode.Off
            else -> ImmersiveMode.entries.firstOrNull { it.name == value }
        }

        /** Null if it names none */
        private fun parseTabTypes(names: String?): Set<TabType>? {
            val types = names?.split(',')?.mapNotNull { name -> TabType.entries.firstOrNull { it.name == name.trim() } }?.toSet()
            return types?.ifEmpty { null }
        }

        /** The custom tunings in [json]; empty if it's missing or unreadable */
        private fun parseCustomTunings(json: String?): List<Tuning> =
            parseJson(json, "custom tunings", default = emptyList()) { stored: List<StoredCustomTuning> -> stored.mapNotNull { it.toTuning() } }

        /** The tuning IDs in [json]; empty if it's missing or unreadable */
        private fun parseFavoriteTunings(json: String?): List<String> =
            parseJson(json, "favorite tunings", default = emptyList()) { ids: List<String> -> ids.distinct() }

        /** The Apple TVs in [json]; empty if it's missing or unreadable */
        private fun parseSavedAppleTvs(json: String?): List<SavedTv> =
            parseJson(json, "the saved Apple TVs", default = emptyList(), lenientJson) { tvs: List<SavedTv> -> tvs }

        /** The calibration in [json], or the default if it's missing or unreadable */
        internal fun parseChordFollowCalibration(json: String?): ChordFollowCalibration =
            parseJson(json, "the chord following calibration", ChordFollowCalibration.DEFAULT, lenientJson) { calibration: ChordFollowCalibration -> calibration }

        /** Skips fields a newer version added, so going back a version keeps the rest of the calibration */
        private val lenientJson = Json { ignoreUnknownKeys = true }

        /** The customization in [json], or no changes if it's missing or unreadable */
        internal fun parseChordCustomization(json: String?): ChordCustomization =
            parseJson(json, "chord customization", ChordCustomization()) { customization: ChordCustomization -> customization }
    }
}

/** Reads and saves the user's [Settings] */
class SettingsRepository(private val dataAccess: DataAccess) {
    /** The current settings, emitted again whenever they change */
    val settings: Flow<Settings> = dataAccess.observePreferences()
        .map { rows -> Settings.fromPreferences(rows.associate { row -> row.name to row.value }) }
        .distinctUntilChanged()

    /** One setting, emitted again only when that setting changes */
    fun <T> observe(setting: (Settings) -> T): Flow<T> = settings.map(setting).distinctUntilChanged()

    /** The settings as they are now */
    suspend fun current(): Settings = settings.first()

    /** Saves [Settings.favoritesSort] */
    suspend fun setFavoritesSort(sortBy: SortBy) = save(Preference.FAVORITES_SORT, sortBy.name)
    /** Saves [Settings.popularSort] */
    suspend fun setPopularSort(sortBy: SortBy) = save(Preference.POPULAR_SORT, sortBy.name)
    /** Saves [Settings.playlistSort] */
    suspend fun setPlaylistSort(sortBy: PlaylistsSortBy) = save(Preference.PLAYLIST_SORT, sortBy.name)
    /** Saves [Settings.autoscrollSpeed], a slider position from 0 to 1 */
    suspend fun setAutoscrollSpeed(sliderPosition: Float) = save(Preference.AUTOSCROLL_DELAY, sliderPosition.toString())
    /** Saves [Settings.instrument] */
    suspend fun setInstrument(instrument: Instrument) = save(Preference.INSTRUMENT, instrument.name)
    /** Saves [Settings.useFlats] */
    suspend fun setUseFlats(useFlats: Boolean) = save(Preference.USE_FLATS, useFlats.toString())
    /** Saves [Settings.chordNotation] */
    suspend fun setChordNotation(notation: ChordNotation) = save(Preference.CHORD_NOTATION, notation.name)
    /** Saves [Settings.appTheme] */
    suspend fun setAppTheme(theme: ThemeSelection) = save(Preference.APP_THEME, theme.name)
    /** Saves [Settings.pinChords] */
    suspend fun setPinChords(pinChords: Boolean) = save(Preference.PIN_CHORDS, pinChords.toString())
    /** Saves [Settings.pinChordsInLandscape] */
    suspend fun setPinChordsInLandscape(pinChords: Boolean) = save(Preference.PIN_CHORDS_LANDSCAPE, pinChords.toString())
    /** Saves [Settings.pinnedChordColumns], at least 1 */
    suspend fun setPinnedChordColumns(columns: Int) = save(Preference.PINNED_CHORD_COLUMNS, columns.coerceAtLeast(1).toString())
    /** Saves [Settings.pinnedChordRows], at least 1 */
    suspend fun setPinnedChordRows(rows: Int) = save(Preference.PINNED_CHORD_ROWS, rows.coerceAtLeast(1).toString())
    /** Saves [Settings.fontStyle] */
    suspend fun setFontStyle(style: FontStyle) = save(Preference.FONT_STYLE, style.name)
    /** Saves [Settings.songColumns] */
    suspend fun setSongColumns(columns: SongColumns) = save(Preference.SONG_COLUMNS, columns.name)
    /** Saves [Settings.compactSpacing] */
    suspend fun setCompactSpacing(compact: Boolean) = save(Preference.COMPACT_SPACING, compact.toString())
    /** Saves [Settings.fitSongOnPage] */
    suspend fun setFitSongOnPage(fit: Boolean) = save(Preference.FIT_SONG_ON_PAGE, fit.toString())
    /** Saves [Settings.tabViewMode] */
    suspend fun setTabViewMode(mode: TabViewMode) = save(Preference.TAB_VIEW_MODE, mode.name)
    /** Saves [Settings.pageTurnerMode] */
    suspend fun setPageTurnerMode(mode: PageTurnerMode) = save(Preference.PAGE_TURNER_MODE, mode.name)
    /** Saves [Settings.autoscrollMode] */
    suspend fun setAutoscrollMode(mode: AutoscrollMode) = save(Preference.AUTOSCROLL_MODE, mode.name)
    /** Saves [Settings.autoscrollButtonOpacity], clamped to 0 to 1 */
    suspend fun setAutoscrollButtonOpacity(opacity: Float) =
        save(Preference.AUTOSCROLL_BUTTON_OPACITY, opacity.coerceIn(0f, 1f).toString())
    /** Saves [Settings.immersiveMode] */
    suspend fun setImmersiveMode(mode: ImmersiveMode) = save(Preference.IMMERSIVE_MODE, mode.name)
    /** Saves [Settings.volumeKeysSetSpeed] */
    suspend fun setVolumeKeysSetSpeed(on: Boolean) = save(Preference.VOLUME_KEYS_SET_SPEED, on.toString())
    /** Saves [Settings.volumeKeysTipShown] */
    suspend fun setVolumeKeysTipShown(shown: Boolean) = save(Preference.VOLUME_KEYS_TIP_SHOWN, shown.toString())
    /** Saves [Settings.tunerTuningId] */
    suspend fun setTunerTuningId(tuningId: String) = save(Preference.TUNER_TUNING_ID, tuningId)
    /** Saves [Settings.tunerMode] */
    suspend fun setTunerMode(mode: TunerMode) = save(Preference.TUNER_MODE, mode.name)
    /** Saves [Settings.tunerA4Hz], clamped to [Note.MIN_A4_HZ] to [Note.MAX_A4_HZ] */
    suspend fun setTunerA4Hz(hz: Double) = save(Preference.TUNER_A4, hz.coerceIn(Note.MIN_A4_HZ, Note.MAX_A4_HZ).toString())
    /** Saves [Settings.tunerHaptics] */
    suspend fun setTunerHaptics(enabled: Boolean) = save(Preference.TUNER_HAPTICS, enabled.toString())
    /** Saves [Settings.customTunings] */
    suspend fun setCustomTunings(tunings: List<Tuning>) =
        save(Preference.TUNER_CUSTOM_TUNINGS, Json.encodeToString(tunings.map { it.toStored() }))
    /** Saves [Settings.favoriteTuningIds] */
    suspend fun setFavoriteTuningIds(ids: List<String>) = save(Preference.TUNER_FAVORITE_TUNINGS, Json.encodeToString(ids))

    /** Saves [Settings.searchTabTypes]; throws if [types] is empty */
    suspend fun setSearchTabTypes(types: Set<TabType>) {
        require(types.isNotEmpty()) { "Search needs at least one tab type" }
        save(Preference.SEARCH_TAB_TYPES, TabType.entries.filter { it in types }.joinToString(",") { it.name })
    }

    /** Saves [Settings.chordFollowCalibration] */
    suspend fun setChordFollowCalibration(calibration: ChordFollowCalibration) =
        save(Preference.CHORD_FOLLOW_CALIBRATION, Json.encodeToString(calibration))

    /** Saves [Settings.chordSimplifyCustom] */
    suspend fun setChordSimplifyCustom(enabled: Boolean) = save(Preference.CHORD_SIMPLIFY_CUSTOM, enabled.toString())

    /** Sets the simplify slider [level] and the changes to it together, so chords never show one without the other */
    suspend fun setChordSimplify(level: Int, customization: ChordCustomization) = dataAccess.upsertPreferences(
        listOf(
            simplifyLevelRow(level),
            Preference(Preference.CHORD_SIMPLIFY_CUSTOMIZATION, Json.encodeToString(customization)),
        ),
    )

    /** The row that saves [level], clamped to 0 to [ChordProfile.ORIGINAL_LEVEL] */
    private fun simplifyLevelRow(level: Int) = Preference(Preference.CHORD_SIMPLIFY_LEVEL, level.coerceIn(0, ChordProfile.ORIGINAL_LEVEL).toString())

    /** Saves [Settings.importTabFormatsDismissed] */
    suspend fun setImportTabFormatsDismissed(dismissed: Boolean) = save(Preference.IMPORT_TAB_FORMATS_DISMISSED, dismissed.toString())

    /** Saves [Settings.tabGuideCardDismissed] */
    suspend fun setTabGuideCardDismissed(dismissed: Boolean) = save(Preference.TAB_GUIDE_CARD_DISMISSED, dismissed.toString())

    /** Saves [Settings.chordFollowTapTipShown] */
    suspend fun setChordFollowTapTipShown(shown: Boolean) = save(Preference.CHORD_FOLLOW_TAP_TIP_SHOWN, shown.toString())

    /** Saves [Settings.savedAppleTvs] */
    suspend fun setSavedAppleTvs(tvs: List<SavedTv>) = save(Preference.SAVED_APPLE_TVS, Json.encodeToString(tvs))

    /** Saves [Settings.adminMode] */
    suspend fun setAdminMode(on: Boolean) = save(Preference.ADMIN_MODE, on.toString())

    /** Saves [Settings.recentlyPlayedAdded] */
    suspend fun setRecentlyPlayedAdded(added: Boolean) = save(Preference.RECENTLY_PLAYED_ADDED, added.toString())

    /** Saves [Settings.savesNotesOnDevice] */
    suspend fun setSavesNotesOnDevice(on: Boolean) = save(Preference.SAVES_NOTES_ON_DEVICE, on.toString())

    /** Saves [Settings.reviewNotifications] */
    suspend fun setReviewNotifications(on: Boolean) = save(Preference.REVIEW_NOTIFICATIONS, on.toString())

    /** Saves [Settings.savedSearchesExplained] */
    suspend fun setSavedSearchesExplained(explained: Boolean) = save(Preference.SAVED_SEARCHES_EXPLAINED, explained.toString())

    /** Saves [Settings.keepPlayHistory] */
    suspend fun setKeepPlayHistory(on: Boolean) = save(Preference.KEEP_PLAY_HISTORY, on.toString())

    /** Saves [tuning] as the one its instrument's chords are shown in */
    suspend fun setChordTuning(tuning: ChordTuning) {
        val tunings = current().chordTunings + (tuning.instrument to tuning.notes)
        save(Preference.CHORD_TUNINGS, Json.encodeToString(tunings.mapKeys { it.key.name }))
    }

    /** Stores [value] under the preference [name] */
    private suspend fun save(name: String, value: String) = dataAccess.upsert(Preference(name, value))
}
