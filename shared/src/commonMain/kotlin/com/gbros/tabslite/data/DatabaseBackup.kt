package com.gbros.tabslite.data

import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.gbros.tabslite.data.tag.TagColor
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A small place for one text that the system never empties, unlike the database's folder on an Apple TV */
interface BackupStorage {
    /** The text saved last, or null if there's none */
    fun read(): String?

    /** Replaces the saved text */
    fun write(text: String)
}

/** What can't be downloaded again if the database is lost: Favorites, the user's playlists and tags, and the settings */
@Serializable
data class SavedData(
    /** Favorites, then the user's playlists */
    val playlists: List<SavedPlaylist> = emptyList(),
    /** The [Preference] rows, by name */
    val preferences: Map<String, String> = emptyMap(),
    /** The user's tags for songs */
    val tags: List<SavedTag> = emptyList(),
) {
    /** A [com.gbros.tabslite.data.tag.SongTag] with the songs that have it */
    @Serializable
    data class SavedTag(
        /** [com.gbros.tabslite.data.tag.SongTag.syncId], which matches it up with the account's copy again */
        val syncId: String,
        /** [com.gbros.tabslite.data.tag.SongTag.name] */
        val name: String,
        /** [com.gbros.tabslite.data.tag.SongTag.color] */
        val color: String = TagColor.DEFAULT_HEX,
        /** [com.gbros.tabslite.data.tag.SongTag.dateCreated] */
        val created: Long = 0,
        /** The songs, first tagged first */
        val entries: List<SavedEntry> = emptyList(),
        /** As [SavedPlaylist.syncedHash] */
        val syncedHash: String? = null,
    )

    /** A [Playlist] with its entries in order */
    @Serializable
    data class SavedPlaylist(
        /** [Playlist.syncId], which matches it up with the account's copy again */
        val syncId: String,
        /** [Playlist.title] */
        val title: String,
        /** [Playlist.description] */
        val description: String = "",
        /** [Playlist.dateCreated] */
        val created: Long = 0,
        /** [Playlist.dateModified] */
        val modified: Long = 0,
        /** The hash it had when it last matched the account's copy, or null if it hasn't been synced */
        val syncedHash: String? = null,
        /** Its songs, in order */
        val entries: List<SavedEntry> = emptyList(),
    )

    /** A song in a playlist or with a tag. Short names, as there may be thousands: [t] its tab ID, [s] its transposition, [d] when it was added (ms) */
    @Serializable
    data class SavedEntry(val t: String, val s: Int = 0, val d: Long = 0)
}

/**
 * Keeps a copy of the user's data for a device that may delete the database while the app is closed, and puts it back
 * when that happened. Call [restoreIfEmptied] before the default rows are inserted.
 */
class DatabaseBackup(
    /** The database to copy */
    private val dataAccess: DataAccess,
    /** Where the copy is kept */
    private val storage: BackupStorage,
    /** The longest text [storage] takes */
    private val maxLength: Int = MAX_LENGTH,
) {
    /** Reads what this version wrote and what newer ones add to it */
    private val json = Json { ignoreUnknownKeys = true }

    /** So an older copy is never written over a newer one */
    private val mutex = Mutex()

    /** Whether the copy may be replaced: only once the database is known to have what's in it */
    private var restored = false

    /** Puts the copy back if the database is new, and returns whether it did; a failure is reported */
    suspend fun restoreIfEmptied(): Boolean = mutex.withLock {
        try {
            val text = storage.read()
            val didRestore = text != null && dataAccess.restoreIfNew(json.decodeFromString<SavedData>(text))
            if (didRestore) AppLog.i(TAG, "The system had emptied the database; restored it from its copy")
            restored = true
            didRestore
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't restore the database from its copy", ex, "data.restore_copy")
            false
        }
    }

    /** Updates the copy a moment after each change, for as long as it's collected */
    @OptIn(FlowPreview::class)
    suspend fun keepUpdated() {
        dataAccess.observeSavedDataChanges().debounce(CHANGE_DEBOUNCE_MS).collect { update() }
    }

    /** Updates the copy now, if it has changed; does nothing until [restoreIfEmptied] has succeeded */
    suspend fun update() = mutex.withLock {
        if (!restored) return@withLock
        try {
            val text = encode(dataAccess.getSavedData())
            if (text != storage.read()) storage.write(text)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't copy the user's data", ex, "data.write_copy")
        }
    }

    /** [data] as text of at most [maxLength], leaving out the last tags and then the last playlists if it would be longer */
    private fun encode(data: SavedData): String {
        var kept = data
        var text = json.encodeToString(kept)
        while (text.length > maxLength && (kept.playlists.isNotEmpty() || kept.tags.isNotEmpty())) {
            kept = if (kept.tags.isNotEmpty()) kept.copy(tags = kept.tags.dropLast(1)) else kept.copy(playlists = kept.playlists.dropLast(1))
            text = json.encodeToString(kept)
        }
        val playlistsLeft = data.playlists.size - kept.playlists.size
        val tagsLeft = data.tags.size - kept.tags.size
        if (playlistsLeft > 0 || tagsLeft > 0) AppLog.w(TAG, "The copy of the user's data has no room for $playlistsLeft playlists and $tagsLeft tags")
        return text
    }

    companion object {
        /** Well under the 500 KB tvOS lets an app keep, with room for text that takes several bytes a letter */
        const val MAX_LENGTH = 400_000

        /** How long changes must settle before they're copied, in milliseconds */
        private const val CHANGE_DEBOUNCE_MS = 1_000L
    }
}
