package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gbros.tabslite.data.Converters

/**
 * A tab (one version of a song's chords or tab), as stored in the database. Tabs found in search
 * results are stored without their [content], which is downloaded when the tab is opened.
 */
@Entity(tableName = "tabs")
data class Tab(
    @PrimaryKey @ColumnInfo(name = "id") val tabId: String,
    @ColumnInfo(name = "song_id") val songId: String = "",
    @ColumnInfo(name = "song_name") val songName: String = "",
    @ColumnInfo(name = "song_genre") val songGenre: String = "",

    /**
     * The author of the original song (not the person who wrote up these chords, that's [contributorUserName])
     */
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

    /**
     * The key of the song (e.g. 'Am')
     */
    @ColumnInfo(name = "tonality_name") val tonalityName: String = "",
    @ColumnInfo(name = "version_description") val versionDescription: String = "",
    @ColumnInfo(name = "verified") val isVerified: Boolean = false,
    @ColumnInfo(name = "is_tab_ml") val isTabMl: Boolean = false,
    @ColumnInfo(name = "versions_count") val versionsCount: Int = 1,
    @ColumnInfo(name = "recommended") val recommended: ArrayList<String> = ArrayList(0),
    @ColumnInfo(name = "difficulty") val difficulty: String = "novice",
    @ColumnInfo(name = "tuning") val tuning: String = "E A D G B E",
    @ColumnInfo(name = "capo") val capo: Int = 0,
    @ColumnInfo(name = "contributor_user_id") val contributorUserId: String = "0",

    /**
     * The author of the chord sheet (not the author of the song, that's [artistName])
     */
    @ColumnInfo(name = "contributor_user_name") val contributorUserName: String = "Unregistered",
    @ColumnInfo(name = "content") val content: String = "",
) {
    override fun toString() = "$songName by $artistName"

    /**
     * The names of the chords used in this tab, each once
     */
    fun getAllChordNames(): List<String> =
        Regex("\\{ch:(.*?)\\}").findAll(content).map { it.groupValues[1] }.distinct().toList()

    /**
     * Whether this tab was taken down for legal reasons (usually at the copyright holder's request).
     * Its content was removed from the server, but a copy already downloaded to this device is kept.
     */
    fun isTakenDown(): Boolean = status == TAKEDOWN_STATUS

    /**
     * This tab's values in [COLUMNS] order, for writing tabs with raw SQL
     * ([com.gbros.tabslite.data.AppDatabase.upsertTabs]).
     */
    fun toBindArgs(): List<Any> = listOf(
        tabId, songId, songName, songGenre, artistName, artistId, type, part, version, votes, rating,
        date, status, tabAccessType, tonalityName, versionDescription, if (isVerified) 1 else 0,
        if (isTabMl) 1 else 0, versionsCount, converters.arrayListToJson(recommended), difficulty,
        tuning, capo, contributorUserId, contributorUserName, content,
    )

    companion object {
        /**
         * The status of a tab taken down for legal reasons. The server keeps its details, so it can
         * be listed as removed, but not its content.
         */
        const val TAKEDOWN_STATUS = "takedown"

        /**
         * Every column of the tabs table, in [toBindArgs] order. When adding a field to this class,
         * add it to both, or [com.gbros.tabslite.data.AppDatabase.upsertTabs] will reset it to its
         * default value.
         */
        val COLUMNS = listOf(
            "id", "song_id", "song_name", "song_genre", "artist_name", "artist_id", "type", "part",
            "version", "votes", "rating", "date", "status", "tab_access_type", "tonality_name",
            "version_description", "verified", "is_tab_ml", "versions_count", "recommended",
            "difficulty", "tuning", "capo", "contributor_user_id", "contributor_user_name", "content",
        )

        private val converters = Converters()
    }
}

/**
 * A tab with the transposition saved with it, or null if none is saved
 */
data class TabWithTranspose(
    @Embedded val tab: Tab,
    @ColumnInfo(name = "transpose") val transpose: Int?,
)
