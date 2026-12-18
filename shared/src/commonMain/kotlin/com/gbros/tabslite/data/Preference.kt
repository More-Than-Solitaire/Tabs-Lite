package com.gbros.tabslite.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "preferences")
data class Preference(
    @PrimaryKey @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "value") val value: String = "",
) {
    companion object {
        const val FAVORITES_SORT: String = "FAVORITES_SORT"
        const val POPULAR_SORT: String = "POPULAR_SORT"
        const val PLAYLIST_SORT: String = "PLAYLIST_SORT"

        /** The autoscroll speed slider's position, from 0 to 1 (not a delay, despite the name) */
        const val AUTOSCROLL_DELAY: String = "AUTOSCROLL_DELAY"

        const val INSTRUMENT: String = "INSTRUMENT"
        const val USE_FLATS: String = "USE_FLATS"
        const val CHORD_NOTATION: String = "CHORD_NOTATION"
        const val APP_THEME: String = "APP_THEME"

        /** In portrait */
        const val PIN_CHORDS: String = "PIN_CHORDS"

        const val PIN_CHORDS_LANDSCAPE: String = "PIN_CHORDS_LANDSCAPE"

        /** Missing until the user chooses */
        const val PINNED_CHORD_COLUMNS: String = "PINNED_CHORD_COLUMNS"

        const val FONT_STYLE: String = "FONT_STYLE"
        const val PAGE_TURNER_MODE: String = "PAGE_TURNER_MODE"
        const val AUTOSCROLL_MODE: String = "AUTOSCROLL_MODE"

        /** 0 to 1 */
        const val AUTOSCROLL_BUTTON_OPACITY: String = "AUTOSCROLL_BUTTON_OPACITY"

        const val AUTOSCROLL_HIDE_SYSTEM_BARS: String = "AUTOSCROLL_HIDE_SYSTEM_BARS"

        /**
         * So the link can finish signing in when it opens the app. Empty when no sign-in is
         * pending.
         */
        const val PENDING_SIGN_IN_EMAIL: String = "PENDING_SIGN_IN_EMAIL"

        /**
         * When a different account signs in, the sync state is reset so this device merges with that
         * account instead of treating playlists missing from it as deleted.
         */
        const val SYNC_ACCOUNT_UID: String = "SYNC_ACCOUNT_UID"

        /** Not a user setting, so it isn't in [Settings] */
        const val DEVICE_ID: String = "DEVICE_ID"

        /** In ms since the epoch. Not a user setting, so it isn't in [Settings]. */
        const val LAST_TAB_CACHE_CLEAR: String = "LAST_TAB_CACHE_CLEAR"

        /** A UTC day (`2026-12-31`). Not a user setting, so it isn't in [Settings]. */
        const val LAST_ACTIVE_REPORT_DAY: String = "LAST_ACTIVE_REPORT_DAY"

        const val TUNER_TUNING_ID: String = "TUNER_TUNING_ID"
        const val TUNER_MODE: String = "TUNER_MODE"

        /** In Hz */
        const val TUNER_A4: String = "TUNER_A4"

        const val TUNER_HAPTICS: String = "TUNER_HAPTICS"

        /** A JSON list of [com.gbros.tabslite.data.tuner.StoredCustomTuning] */
        const val TUNER_CUSTOM_TUNINGS: String = "TUNER_CUSTOM_TUNINGS"

        /** Comma-separated [com.gbros.tabslite.data.tab.TabType] names */
        const val SEARCH_TAB_TYPES: String = "SEARCH_TAB_TYPES"

        /** From 0 (majors only) to 4 (every chord as written) */
        const val CHORD_SIMPLIFY_LEVEL: String = "CHORD_SIMPLIFY_LEVEL"

        /** Only applies with Tabs Lite Pro */
        const val CHORD_SIMPLIFY_CUSTOM: String = "CHORD_SIMPLIFY_CUSTOM"

        /** JSON of a [com.gbros.tabslite.data.chord.ChordCustomization] */
        const val CHORD_SIMPLIFY_CUSTOMIZATION: String = "CHORD_SIMPLIFY_CUSTOMIZATION"

        /**
         * JSON of a map from [com.gbros.tabslite.data.chord.Instrument] name to the tuning's notes. An
         * instrument that isn't in it uses its standard tuning.
         */
        const val CHORD_TUNINGS: String = "CHORD_TUNINGS"

        const val IMPORT_TAB_FORMATS_DISMISSED: String = "IMPORT_TAB_FORMATS_DISMISSED"

        /**
         * Forgotten when a backup is restored onto a device: a new device makes up its own client ID,
         * and the sign-in email shouldn't outlive the sign-in it was for.
         */
        val DEVICE_SPECIFIC: List<String> = listOf(
            DEVICE_ID,
            PENDING_SIGN_IN_EMAIL,
            LAST_ACTIVE_REPORT_DAY,
            LAST_TAB_CACHE_CLEAR,
        )
    }
}
