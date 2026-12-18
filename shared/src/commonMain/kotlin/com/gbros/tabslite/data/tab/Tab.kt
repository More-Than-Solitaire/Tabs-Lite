package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gbros.tabslite.data.Converters

/** Tabs found in search results are stored without their [content], which is downloaded when the tab is opened. */
@Entity(tableName = "tabs")
data class Tab(
    @PrimaryKey @ColumnInfo(name = "id") val tabId: String,
    @ColumnInfo(name = "song_id") val songId: String = "",
    @ColumnInfo(name = "song_name") val songName: String = "",
    @ColumnInfo(name = "song_genre") val songGenre: String = "",

    /** The author of the original song (not the person who wrote up these chords, that's [contributorUserName]) */
    @ColumnInfo(name = "artist_name") val artistName: String = "",
    @ColumnInfo(name = "artist_id") val artistId: String = "",
    @ColumnInfo(name = "type") val type: String = "",
    @ColumnInfo(name = "part") val part: String = "",
    @ColumnInfo(name = "version") val version: Int = 0,
    @ColumnInfo(name = "votes") val votes: Int = 0,
    @ColumnInfo(name = "rating") val rating: Double = 0.0,
    @ColumnInfo(name = "date") val date: Long = 0,
    @ColumnInfo(name = "status") val status: String = "",
    @ColumnInfo(name = "tab_access_type") val tabAccessType: String = "public",

    /** The key of the song (e.g. 'Am') */
    @ColumnInfo(name = "tonality_name") val tonalityName: String = "",
    @ColumnInfo(name = "version_description") val versionDescription: String = "",
    @ColumnInfo(name = "verified") val isVerified: Boolean = false,
    @ColumnInfo(name = "is_tab_ml") val isTabMl: Boolean = false,
    @ColumnInfo(name = "versions_count") val versionsCount: Int = 1,
    @ColumnInfo(name = "recommended") val recommended: ArrayList<String> = ArrayList(0),
    @ColumnInfo(name = "difficulty") val difficulty: String = TabDifficulty.novice.name,
    @ColumnInfo(name = "tuning") val tuning: String = TabTuning.Standard.notes,
    @ColumnInfo(name = "capo") val capo: Int = 0,
    @ColumnInfo(name = "contributor_user_id") val contributorUserId: String = "0",

    /** The author of the chord sheet (not the author of the song, that's [artistName]) */
    @ColumnInfo(name = "contributor_user_name") val contributorUserName: String = "Unregistered",
    @ColumnInfo(name = "content") val content: String = "",

    /**
     * Who can read this tab while it's private ([STATUS_PRIVATE]): the uids of its author and the
     * people it's shared with.
     */
    @ColumnInfo(name = "readers", defaultValue = "'[]'") val readers: List<String> = emptyList(),

    /** The shared playlists whose members may add themselves to [readers]. Only the author sets it. */
    @ColumnInfo(name = "shared_via", defaultValue = "'[]'") val sharedVia: List<String> = emptyList(),
) {
    override fun toString() = "$songName by $artistName"

    /** Only its [readers] can see it: it's never in search, and can't go in a playlist shared with a link */
    val isPrivate: Boolean get() = status == STATUS_PRIVATE

    val isSharedWithOthers: Boolean get() = readers.size > 1

    /**
     * Versions up to 5.0.0 stored every tab as novice and in standard tuning, whatever it was, so the
     * database migration cleared its tuning and difficulty. They're known again once it's downloaded again.
     */
    val hasUnknownDetails: Boolean get() = tuning.isBlank()

    fun isWrittenBy(uid: String?): Boolean = uid != null && contributorUserId == uid

    /** Approved tabs only change through a suggested fix. */
    fun isEditableBy(uid: String?): Boolean = isWrittenBy(uid) && (status == STATUS_PRIVATE || status == STATUS_PENDING)

    /** In [COLUMNS] order, for writing tabs with raw SQL ([com.gbros.tabslite.data.AppDatabase.upsertTabs]) */
    fun toBindArgs(): List<Any> = listOf(
        tabId, songId, songName, songGenre, artistName, artistId, type, part, version, votes, rating,
        date, status, tabAccessType, tonalityName, versionDescription, if (isVerified) 1 else 0,
        if (isTabMl) 1 else 0, versionsCount, converters.arrayListToJson(recommended), difficulty,
        tuning, capo, contributorUserId, contributorUserName, content, converters.fromList(readers),
        converters.fromList(sharedVia),
    )

    companion object {
        /**
         * In [toBindArgs] order. When adding a field to this class, add it to both, or
         * [com.gbros.tabslite.data.AppDatabase.upsertTabs] will reset it to its default value.
         */
        val COLUMNS = listOf(
            "id", "song_id", "song_name", "song_genre", "artist_name", "artist_id", "type", "part",
            "version", "votes", "rating", "date", "status", "tab_access_type", "tonality_name",
            "version_description", "verified", "is_tab_ml", "versions_count", "recommended",
            "difficulty", "tuning", "capo", "contributor_user_id", "contributor_user_name", "content",
            "readers", "shared_via",
        )

        /** The start of the IDs of tabs, songs and artists from ultimate-guitar.com, whose own IDs are plain numbers */
        const val UG_ID_PREFIX = "7567-"

        fun ugId(number: Int): String = "$UG_ID_PREFIX$number"

        /** The status of a tab a moderator approved, which search and song pages list */
        const val STATUS_APPROVED = "approved"

        /** The status of a tab only its [readers] can see */
        const val STATUS_PRIVATE = "private"

        /** The status of a tab waiting for a moderator's review, which anyone with its link can see */
        const val STATUS_PENDING = "pending"

        /** The status of a tab taken down for legal reasons, which only its signed-in author can see */
        const val STATUS_TAKEDOWN = "takedown"

        private val converters = Converters()
    }
}

/** [transpose] is null if none is saved */
data class TabWithTranspose(
    @Embedded val tab: Tab,
    @ColumnInfo(name = "transpose") val transpose: Int?,
)
