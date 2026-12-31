package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gbros.tabslite.data.Converters

/** Tabs found in search results are stored without their [content], which is downloaded when the tab is opened. */
@Entity(tableName = "tabs")
data class Tab(
    /** The tab's ID; ones from ultimate-guitar.com start with [UG_ID_PREFIX] */
    @PrimaryKey @ColumnInfo(name = "id") val tabId: String,
    /** The ID of the song this is a version of */
    @ColumnInfo(name = "song_id") val songId: String = "",
    /** The song's name */
    @ColumnInfo(name = "song_name") val songName: String = "",
    /** The song's genre, as text */
    @ColumnInfo(name = "song_genre") val songGenre: String = "",

    /** The author of the original song (not the person who wrote up these chords, that's [contributorUserName]) */
    @ColumnInfo(name = "artist_name") val artistName: String = "",
    /** The ID of the song's artist */
    @ColumnInfo(name = "artist_id") val artistId: String = "",
    /** The tab's form ("Chords" or "Tabs"; older tabs may have a combined name like "Ukulele Chords"), which [tabType] reads */
    @ColumnInfo(name = "type") val type: String = "",
    /** The instrument the tab is written for, as in [instrumentId]; empty for guitar */
    @ColumnInfo(name = "instrument", defaultValue = "''") val instrument: String = "",
    /** Shown after the version's number in a song's list of versions, when it isn't blank */
    @ColumnInfo(name = "part") val part: String = "",
    /** The version's number, shown as its title in a song's list of versions */
    @ColumnInfo(name = "version") val version: Int = 0,
    /** How many ratings [rating] averages */
    @ColumnInfo(name = "votes") val votes: Int = 0,
    /** The average star rating, as the server sent it */
    @ColumnInfo(name = "rating") val rating: Double = 0.0,
    /** The tab's date; a tab created in the app gets its creation time, in epoch milliseconds */
    @ColumnInfo(name = "date") val date: Long = 0,
    /** The tab's status, such as [STATUS_APPROVED] */
    @ColumnInfo(name = "status") val status: String = "",
    /** The backend's `tab_access_type`, kept as it's sent */
    @ColumnInfo(name = "tab_access_type") val tabAccessType: String = "public",

    /** The key of the song (e.g. 'Am') */
    @ColumnInfo(name = "tonality_name") val tonalityName: String = "",
    /** The description the author wrote for this version */
    @ColumnInfo(name = "version_description") val versionDescription: String = "",
    /** Whether the backend's `verified` field is 1 */
    @ColumnInfo(name = "verified") val isVerified: Boolean = false,
    /** The backend's `is_tab_ml` flag, kept as it's sent */
    @ColumnInfo(name = "is_tab_ml") val isTabMl: Boolean = false,
    /** How many versions the song has, as last fetched (a search counts only those on its page), so it can be out of date */
    @ColumnInfo(name = "versions_count") val versionsCount: Int = 1,
    /** Kept for its database column; tabs the app downloads leave it empty */
    @ColumnInfo(name = "recommended") val recommended: ArrayList<String> = ArrayList(0),
    /** The tab's difficulty, normally a [TabDifficulty] name; can be blank */
    @ColumnInfo(name = "difficulty") val difficulty: String = TabDifficulty.novice.name,
    /** The tuning's notes (`E A D G B E` for standard); blank when they aren't known ([hasUnknownDetails]) */
    @ColumnInfo(name = "tuning") val tuning: String = TabTuning.Standard.notes,
    /** The fret the capo goes on, 0 for none */
    @ColumnInfo(name = "capo") val capo: Int = 0,
    /** The uid of the chord sheet's author, or [NO_AUTHOR] when it has no signed-in author */
    @ColumnInfo(name = "contributor_user_id") val contributorUserId: String = NO_AUTHOR,

    /** The author of the chord sheet (not the author of the song, that's [artistName]) */
    @ColumnInfo(name = "contributor_user_name") val contributorUserName: String = "Unregistered",
    /** The tab's text in the app's markup ([TabMarkupSyntax]); empty until it's downloaded */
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

    /** Whether more than one person is in [readers], so it's shared beyond its author */
    val isSharedWithOthers: Boolean get() = readers.size > 1

    /**
     * Versions up to 5.0.0 stored every tab as novice and in standard tuning, whatever it was, so the
     * database migration cleared its tuning and difficulty. They're known again once it's downloaded again.
     */
    val hasUnknownDetails: Boolean get() = tuning.isBlank()

    /** Whether the user with [uid] wrote this tab; false for a null [uid] */
    fun isWrittenBy(uid: String?): Boolean = uid != null && contributorUserId == uid

    /** Whether the user with [uid] can change it in place, which submits a declined one again. Approved tabs only change through a suggested fix. */
    fun isEditableBy(uid: String?): Boolean = isWrittenBy(uid) && status in listOf(STATUS_PRIVATE, STATUS_PENDING, STATUS_REJECTED)

    /** Whether the account with [uid] wrote it and it isn't approved, so its status may have changed on the server since it was stored */
    fun isUnpublishedBy(uid: String?): Boolean = isEditableBy(uid) || (isWrittenBy(uid) && status == STATUS_GONE)

    /** In [COLUMNS] order, for writing tabs with raw SQL ([com.gbros.tabslite.data.AppDatabase.upsertTabs]) */
    fun toBindArgs(): List<Any> = listOf(
        tabId, songId, songName, songGenre, artistName, artistId, type, instrument, part, version, votes, rating,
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
            "id", "song_id", "song_name", "song_genre", "artist_name", "artist_id", "type", "instrument", "part",
            "version", "votes", "rating", "date", "status", "tab_access_type", "tonality_name",
            "version_description", "verified", "is_tab_ml", "versions_count", "recommended",
            "difficulty", "tuning", "capo", "contributor_user_id", "contributor_user_name", "content",
            "readers", "shared_via",
        )

        /** The start of the IDs of tabs, songs and artists from ultimate-guitar.com, whose own IDs are plain numbers */
        const val UG_ID_PREFIX = "7567-"

        /** The song ID of a tab whose song isn't known, unless it's blank */
        private const val NO_SONG = "0"

        /** Whether [songId] says which song a tab is of */
        fun isKnownSong(songId: String?): Boolean = !songId.isNullOrBlank() && songId != NO_SONG

        /** The author of tabs submitted without an account (from version 4.2.0 or older) or whose author deleted theirs, and of imported ones */
        const val NO_AUTHOR = "0"

        /** The status of a tab an admin approved, which search and song pages list */
        const val STATUS_APPROVED = "approved"

        /** The status of a tab only its [readers] can see */
        const val STATUS_PRIVATE = "private"

        /** The status of a tab waiting for an admin's review, which anyone with its link can see */
        const val STATUS_PENDING = "pending"

        /** The status of a tab taken down for legal reasons, which only its signed-in author can see */
        const val STATUS_TAKEDOWN = "takedown"

        /** The status of a tab moderators declined, which only its signed-in author can see, change and submit again */
        const val STATUS_REJECTED = "rejected"

        /** On this device only: the user's own tab that the server doesn't have any more, so this copy may be the last */
        const val STATUS_GONE = "gone"

        /** Writes the list columns for [toBindArgs] */
        private val converters = Converters()
    }
}

/** [transpose] is null if none is saved */
data class TabWithTranspose(
    /** The tab */
    @Embedded val tab: Tab,
    /** The saved transposition, or null if none is saved */
    @ColumnInfo(name = "transpose") val transpose: Int?,
)
