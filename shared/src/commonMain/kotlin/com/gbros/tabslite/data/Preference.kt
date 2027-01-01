package com.gbros.tabslite.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** One stored value by name: a user setting (read through [Settings], saved through [SettingsRepository]) or something this install remembers */
@Entity(tableName = "preferences")
data class Preference(
    /** One of the names in the companion object */
    @PrimaryKey @ColumnInfo(name = "name") val name: String,
    /** The value as text (e.g. "true" or an enum constant's name) */
    @ColumnInfo(name = "value") val value: String = "",
) {
    companion object {
        /** Stores [Settings.favoritesSort] */
        const val FAVORITES_SORT: String = "FAVORITES_SORT"
        /** Stores [Settings.popularSort] */
        const val POPULAR_SORT: String = "POPULAR_SORT"
        /** Stores [Settings.playlistSort] */
        const val PLAYLIST_SORT: String = "PLAYLIST_SORT"

        /** The autoscroll speed slider's position, from 0 to 1 (not a delay, despite the name) */
        const val AUTOSCROLL_DELAY: String = "AUTOSCROLL_DELAY"

        /** Stores [Settings.instrument] */
        const val INSTRUMENT: String = "INSTRUMENT"
        /** Stores [Settings.useFlats] */
        const val USE_FLATS: String = "USE_FLATS"
        /** Stores [Settings.chordNotation] */
        const val CHORD_NOTATION: String = "CHORD_NOTATION"
        /** Stores [Settings.appTheme] */
        const val APP_THEME: String = "APP_THEME"

        /** In portrait */
        const val PIN_CHORDS: String = "PIN_CHORDS"

        /** Stores [Settings.pinChordsInLandscape] */
        const val PIN_CHORDS_LANDSCAPE: String = "PIN_CHORDS_LANDSCAPE"

        /** Missing until the user chooses */
        const val PINNED_CHORD_COLUMNS: String = "PINNED_CHORD_COLUMNS"

        /** Stores [Settings.pinnedChordRows]; missing until the user chooses */
        const val PINNED_CHORD_ROWS: String = "PINNED_CHORD_ROWS"

        /** Stores [Settings.fontStyle] */
        const val FONT_STYLE: String = "FONT_STYLE"

        /** Stores [Settings.songColumns] */
        const val SONG_COLUMNS: String = "SONG_COLUMNS"

        /** Stores [Settings.compactSpacing] */
        const val COMPACT_SPACING: String = "COMPACT_SPACING"

        /** Stores [Settings.fitSongOnPage] */
        const val FIT_SONG_ON_PAGE: String = "FIT_SONG_ON_PAGE"

        /** Stores [Settings.tabViewMode] */
        const val TAB_VIEW_MODE: String = "TAB_VIEW_MODE"
        /** Stores [Settings.pageTurnerMode] */
        const val PAGE_TURNER_MODE: String = "PAGE_TURNER_MODE"
        /** Stores [Settings.autoscrollMode] */
        const val AUTOSCROLL_MODE: String = "AUTOSCROLL_MODE"

        /** 0 to 1 */
        const val AUTOSCROLL_BUTTON_OPACITY: String = "AUTOSCROLL_BUTTON_OPACITY"

        /** Stores [Settings.immersiveMode], under the name from when it was only on or off, so what people chose is kept */
        const val IMMERSIVE_MODE: String = "AUTOSCROLL_HIDE_SYSTEM_BARS"

        /** Stores [Settings.volumeKeysSetSpeed] */
        const val VOLUME_KEYS_SET_SPEED: String = "VOLUME_KEYS_SET_SPEED"

        /** Stores [Settings.volumeKeysTipShown] */
        const val VOLUME_KEYS_TIP_SHOWN: String = "VOLUME_KEYS_TIP_SHOWN"

        /**
         * So the link can finish signing in when it opens the app. Empty when no sign-in is
         * pending.
         */
        const val PENDING_SIGN_IN_EMAIL: String = "PENDING_SIGN_IN_EMAIL"

        /** What the user was doing when they were asked to sign in, as JSON, until they have ([AccountActions]); missing if there's nothing */
        const val PENDING_ACCOUNT_ACTION: String = "PENDING_ACCOUNT_ACTION"

        /**
         * When a different account signs in, the sync state is reset so this device merges with that
         * account instead of treating playlists missing from it as deleted.
         */
        const val SYNC_ACCOUNT_UID: String = "SYNC_ACCOUNT_UID"

        /** As [SYNC_ACCOUNT_UID], for the user's tags, which sync by themselves */
        const val TAG_SYNC_ACCOUNT_UID: String = "TAG_SYNC_ACCOUNT_UID"

        /** As [SYNC_ACCOUNT_UID], for the searches the user saved, which sync by themselves */
        const val SEARCH_SYNC_ACCOUNT_UID: String = "SEARCH_SYNC_ACCOUNT_UID"

        /** The client ID ultimate-guitar.com's search needed; no longer used, but old databases and backups still have it */
        const val DEVICE_ID: String = "DEVICE_ID"

        /** In ms since the epoch. Not a user setting, so it isn't in [Settings]. */
        const val LAST_TAB_CACHE_CLEAR: String = "LAST_TAB_CACHE_CLEAR"

        /** A UTC day (`2026-12-31`). Not a user setting, so it isn't in [Settings]. */
        const val LAST_ACTIVE_REPORT_DAY: String = "LAST_ACTIVE_REPORT_DAY"

        /** Stores [Settings.tunerTuningId] */
        const val TUNER_TUNING_ID: String = "TUNER_TUNING_ID"
        /** Stores [Settings.tunerMode] */
        const val TUNER_MODE: String = "TUNER_MODE"

        /** In Hz */
        const val TUNER_A4: String = "TUNER_A4"

        /** Stores [Settings.tunerHaptics] */
        const val TUNER_HAPTICS: String = "TUNER_HAPTICS"

        /** A JSON list of [com.gbros.tabslite.data.tuner.StoredCustomTuning] */
        const val TUNER_CUSTOM_TUNINGS: String = "TUNER_CUSTOM_TUNINGS"

        /** A JSON list of tuning IDs */
        const val TUNER_FAVORITE_TUNINGS: String = "TUNER_FAVORITE_TUNINGS"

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

        /** JSON of a [com.gbros.tabslite.audio.ChordFollowCalibration], fitted to this device's microphone */
        const val CHORD_FOLLOW_CALIBRATION: String = "CHORD_FOLLOW_CALIBRATION"

        /** Stores [Settings.importTabFormatsDismissed] */
        const val IMPORT_TAB_FORMATS_DISMISSED: String = "IMPORT_TAB_FORMATS_DISMISSED"

        /** Stores [Settings.tabGuideCardDismissed] */
        const val TAB_GUIDE_CARD_DISMISSED: String = "TAB_GUIDE_CARD_DISMISSED"

        /** Stores [Settings.chordFollowTapTipShown] */
        const val CHORD_FOLLOW_TAP_TIP_SHOWN: String = "CHORD_FOLLOW_TAP_TIP_SHOWN"

        /** Comma-separated IDs of the [Sponsorship]s the notice about who sponsors Pro has shown */
        const val SPONSORS_SHOWN: String = "SPONSORS_SHOWN"

        /** The name typed for sponsoring Pro, until the purchase has been linked; empty or missing if there's none */
        const val SPONSOR_NAME: String = "SPONSOR_NAME"

        /** The purchase token of the last sponsorship linked, so one that renews isn't linked on every start */
        const val SPONSOR_PURCHASE_LINKED: String = "SPONSOR_PURCHASE_LINKED"

        /** Stores [Settings.adminMode] */
        const val ADMIN_MODE: String = "ADMIN_MODE"

        /** Stores [Settings.recentlyPlayedAdded] */
        const val RECENTLY_PLAYED_ADDED: String = "RECENTLY_PLAYED_ADDED"

        /** Stores [Settings.reviewNotifications] */
        const val REVIEW_NOTIFICATIONS: String = "REVIEW_NOTIFICATIONS"

        /** The Firebase installation ID the backend may send this device's push messages to; missing if there's none */
        const val PUSH_DEVICE: String = "PUSH_DEVICE"

        /** Stores [Settings.savesNotesOnDevice] */
        const val SAVES_NOTES_ON_DEVICE: String = "SAVES_NOTES_ON_DEVICE"

        /** Stores [Settings.savedSearchesExplained] */
        const val SAVED_SEARCHES_EXPLAINED: String = "SAVED_SEARCHES_EXPLAINED"

        /** Stores [Settings.keepPlayHistory] */
        const val KEEP_PLAY_HISTORY: String = "KEEP_PLAY_HISTORY"

        /** Stores [Settings.savedAppleTvs] as JSON */
        const val SAVED_APPLE_TVS: String = "SAVED_APPLE_TVS"

        /**
         * Comma-separated IDs of the tabs with no author that were saved here when the app was upgraded from 4.2.0 or
         * older, until the first account to sign in claims them; missing if there are none
         */
        const val OLD_TABS_TO_CLAIM: String = "OLD_TABS_TO_CLAIM"

        /** Comma-separated `key=day`: when [ProMetrics] last reported each step to Pro and each Pro feature used, as `2026-12-30` */
        const val PRO_REPORT_DAYS: String = "PRO_REPORT_DAYS"

        /** `feature=day`: the last locked Pro feature the user ran into ([ProFeature.value]) and when, for [ProMetrics] */
        const val LAST_PRO_PROMPT: String = "LAST_PRO_PROMPT"

        /** `plan=feature` of a Pro purchase that waits for its payment, for [ProMetrics]; blank or missing if there's none */
        const val PENDING_PRO_PURCHASE: String = "PENDING_PRO_PURCHASE"

        /**
         * Preferences that are only true of one device, so they're forgotten when a backup is restored onto another
         * (its client ID, the address of a sign-in under way and what it was for, a sponsorship bought on it, what led to Pro there, what it last reported and cleared, and its microphone's calibration).
         */
        val DEVICE_SPECIFIC: List<String> = listOf(
            DEVICE_ID,
            PENDING_SIGN_IN_EMAIL,
            PENDING_ACCOUNT_ACTION,
            LAST_ACTIVE_REPORT_DAY,
            LAST_TAB_CACHE_CLEAR,
            CHORD_FOLLOW_CALIBRATION,
            SPONSOR_NAME,
            SPONSOR_PURCHASE_LINKED,
            PRO_REPORT_DAYS,
            LAST_PRO_PROMPT,
            PENDING_PRO_PURCHASE,
        )
    }
}
