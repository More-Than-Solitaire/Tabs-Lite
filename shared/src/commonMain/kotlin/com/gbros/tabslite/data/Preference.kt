package com.gbros.tabslite.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One stored value by name: a user setting (read and written through [Settings]) or something
 * this install remembers
 */
@Entity(tableName = "preferences")
data class Preference(
    /**
     * One of the names in the companion object
     */
    @PrimaryKey @ColumnInfo(name = "name") val name: String,

    /**
     * The value as text (e.g. "true" or an enum constant's name)
     */
    @ColumnInfo(name = "value") val value: String = "",
) {
    companion object {
        /** The order the Favorites playlist is shown in */
        const val FAVORITES_SORT: String = "FAVORITES_SORT"

        /** The order the Popular playlist is shown in */
        const val POPULAR_SORT: String = "POPULAR_SORT"

        /** The order the user's playlists are listed in */
        const val PLAYLIST_SORT: String = "PLAYLIST_SORT"

        /**
         * The autoscroll speed slider's position, from 0 to 1 (not a delay, despite the name)
         */
        const val AUTOSCROLL_DELAY: String = "AUTOSCROLL_DELAY"

        /** The instrument chords are shown for */
        const val INSTRUMENT: String = "INSTRUMENT"

        /** Whether chords are spelled with flats rather than sharps */
        const val USE_FLATS: String = "USE_FLATS"

        /** The [com.gbros.tabslite.data.chord.ChordNotation] chord and note names are shown in */
        const val CHORD_NOTATION: String = "CHORD_NOTATION"

        /** The [ThemeSelection] */
        const val APP_THEME: String = "APP_THEME"

        /** Whether chord fingerings are pinned to the top of the tab screen */
        const val PIN_CHORDS: String = "PIN_CHORDS"

        /**
         * How many chords wide the user made the pinned chords down the side of the tab in
         * landscape. Missing until they choose.
         */
        const val PINNED_CHORD_COLUMNS: String = "PINNED_CHORD_COLUMNS"

        /** The [FontStyle] tabs are shown in */
        const val FONT_STYLE: String = "FONT_STYLE"

        /**
         * The [PageTurnerMode]: what a Bluetooth page turner or foot pedal press does on the tab
         * screen
         */
        const val PAGE_TURNER_MODE: String = "PAGE_TURNER_MODE"

        /** The [AutoscrollMode]: scroll at a set speed, or follow the chords being played */
        const val AUTOSCROLL_MODE: String = "AUTOSCROLL_MODE"

        /** How opaque the autoscroll button is while autoscroll runs (0 to 1) */
        const val AUTOSCROLL_BUTTON_OPACITY: String = "AUTOSCROLL_BUTTON_OPACITY"

        /** Whether the status and navigation bars are hidden on the tab screen while autoscroll runs */
        const val AUTOSCROLL_HIDE_SYSTEM_BARS: String = "AUTOSCROLL_HIDE_SYSTEM_BARS"

        /**
         * The email address a passwordless sign-in link was last sent to, so the link can finish
         * signing in when it opens the app. Empty when no sign-in is pending.
         */
        const val PENDING_SIGN_IN_EMAIL: String = "PENDING_SIGN_IN_EMAIL"

        /**
         * The uid of the account playlists were last synced with. When a different account signs
         * in, the sync state is reset so this device merges with that account instead of treating
         * playlists missing from it as deleted.
         */
        const val SYNC_ACCOUNT_UID: String = "SYNC_ACCOUNT_UID"

        /**
         * The client ID this install sends to ultimate-guitar.com (see [DeviceId]). Not a user
         * setting, so it isn't in [Settings].
         */
        const val DEVICE_ID: String = "DEVICE_ID"

        /**
         * When (ms since the epoch) cached tabs were last cleared because storage was low (see
         * [TabCacheCleaner]). Not a user setting, so it isn't in [Settings].
         */
        const val LAST_TAB_CACHE_CLEAR: String = "LAST_TAB_CACHE_CLEAR"

        /**
         * The last day (UTC, `2026-12-31`) the app reported that it was used (see [UsageReporter]).
         * Not a user setting, so it isn't in [Settings].
         */
        const val LAST_ACTIVE_REPORT_DAY: String = "LAST_ACTIVE_REPORT_DAY"

        /**
         * The id of the tuning selected in the tuner (see [com.gbros.tabslite.data.tuner.TuningPresets])
         */
        const val TUNER_TUNING_ID: String = "TUNER_TUNING_ID"

        /**
         * The [com.gbros.tabslite.data.tuner.TunerMode] the tuner was last used in
         */
        const val TUNER_MODE: String = "TUNER_MODE"

        /**
         * The tuner's reference pitch for A4 in Hz (a Pro feature; 440 by default)
         */
        const val TUNER_A4: String = "TUNER_A4"

        /**
         * Whether the tuner vibrates when a string reaches the right pitch
         */
        const val TUNER_HAPTICS: String = "TUNER_HAPTICS"

        /**
         * The user's custom tunings, as a JSON list of [com.gbros.tabslite.data.tuner.StoredCustomTuning]
         */
        const val TUNER_CUSTOM_TUNINGS: String = "TUNER_CUSTOM_TUNINGS"

        /**
         * Which kinds of tab search shows, as comma-separated [com.gbros.tabslite.data.tab.TabType] names
         */
        const val SEARCH_TAB_TYPES: String = "SEARCH_TAB_TYPES"

        /**
         * How far chords are simplified, from 0 (majors only) to 4 (every chord as written)
         */
        const val CHORD_SIMPLIFY_LEVEL: String = "CHORD_SIMPLIFY_LEVEL"

        /**
         * Whether the user's changes to the simplify level's chords are on. They only apply with
         * Tabs Lite Pro.
         */
        const val CHORD_SIMPLIFY_CUSTOM: String = "CHORD_SIMPLIFY_CUSTOM"

        /**
         * The user's changes to the simplify level's chords, as JSON of a
         * [com.gbros.tabslite.data.chord.ChordCustomization]
         */
        const val CHORD_SIMPLIFY_CUSTOMIZATION: String = "CHORD_SIMPLIFY_CUSTOMIZATION"

        /**
         * The tuning chosen for each instrument's chord diagrams, as JSON of a map from
         * [com.gbros.tabslite.data.chord.Instrument] name to the tuning's notes
         * ([com.gbros.tabslite.data.chord.ChordTuning.notes]). An instrument that isn't in it uses
         * its standard tuning.
         */
        const val CHORD_TUNINGS: String = "CHORD_TUNINGS"

        /**
         * Whether the search bar suggests the song another app is playing
         */
        const val SEARCH_SUGGEST_NOW_PLAYING: String = "SEARCH_SUGGEST_NOW_PLAYING"

        /**
         * Whether the user has closed the search bar's banner offering to suggest the song that's playing
         */
        const val NOW_PLAYING_BANNER_DISMISSED: String = "NOW_PLAYING_BANNER_DISMISSED"

        /**
         * Whether the user asked not to be told again which files Import tab reads before it opens the file picker
         */
        const val IMPORT_TAB_FORMATS_DISMISSED: String = "IMPORT_TAB_FORMATS_DISMISSED"

        /**
         * The rows that belong to this install rather than to the user, which are forgotten when a
         * backup is restored onto a device: the client ID sent to ultimate-guitar.com (a new
         * device makes up its own), the email a sign-in link was sent to (the restored device
         * isn't signed in, and the email shouldn't outlive the sign-in it was for), and when this
         * device last reported use or cleared its cache for low storage.
         */
        val DEVICE_SPECIFIC: List<String> = listOf(
            DEVICE_ID,
            PENDING_SIGN_IN_EMAIL,
            LAST_ACTIVE_REPORT_DAY,
            LAST_TAB_CACHE_CLEAR,
        )
    }
}
