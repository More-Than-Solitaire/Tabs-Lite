package com.gbros.tabslite.data

import org.junit.Assert.assertTrue
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.Executor

/**
 * When the device storage is full, the app runs on an in-memory copy of the saved database
 */
@RunWith(RobolectricTestRunner::class)
class SavedDataCopyTest {
    /** The app context, whose database folder holds the saved database */
    private val context = ApplicationProvider.getApplicationContext<Context>()
    /** Runs Room's queries and transactions on the calling thread */
    private val inline = Executor { it.run() }

    /** Builds the database from [builder], allowing queries on the main thread and running them on the calling thread */
    private fun build(builder: androidx.room.RoomDatabase.Builder<AppDatabase>) = builder
        .allowMainThreadQueries()
        .setQueryExecutor(inline)
        .setTransactionExecutor(inline)
        .build()

    @Test
    fun playlistsTheirTabsAndSettingsAreCopied() = runBlocking {
        val file = context.getDatabasePath("saved-copy-test.db")
        val saved = build(Room.databaseBuilder(context, AppDatabase::class.java, file.path))
        saved.dataAccess().run {
            DefaultData.insert(this)
            upsert(Tab(tabId = "1", songName = "Wonderwall", content = "[ch]Em7[/ch] Today"))
            upsert(Tab(tabId = "2", songName = "Viewed once", content = "[ch]G[/ch] Cached"))
            appendToPlaylist(Playlist.FAVORITES_PLAYLIST_ID, "1", transpose = 2)
            val setlist = insert(Playlist(title = "Setlist", userCreated = true, description = "", dateCreated = 0, dateModified = 0)).toInt()
            appendToPlaylist(setlist, "1", transpose = 0)
            upsert(Tab(tabId = "3", songName = "Tagged", content = "[ch]C[/ch]"))
            insert(SavedSearch(name = "My Oasis", query = "oasis", dateCreated = 0))
            changeTags(listOf("3"), emptySet(), emptySet(), listOf(TagRepository.NewTag("Campfire", "#123ABC")), now = 0)
            upsert(Preference(Preference.DEVICE_ID, "0123456789abcdef"))
            saveTabDraft(TabDraft("new", "half a tab"))
        }
        saved.close()

        val copy = build(Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java))
        copy.copySavedData(file)

        copy.dataAccess().run {
            val favorites = observePlaylistEntries(Playlist.FAVORITES_PLAYLIST_ID).first()
            assertEquals(listOf("Wonderwall"), favorites.map { it.tab?.songName })
            assertEquals("[ch]Em7[/ch] Today", favorites.single().tab?.content)
            assertEquals(2, favorites.single().entry.transpose)
            assertEquals(listOf("Setlist"), getPlaylists().map { it.title })
            assertEquals("0123456789abcdef", getPreferenceValue(Preference.DEVICE_ID))
            assertEquals("half a tab", getTabDraft("new")?.draft)
            assertEquals(listOf("My Oasis"), getSavedSearches().map { it.name })
            assertEquals(listOf("Campfire" to "#123ABC"), getTags().map { it.name to it.color })
            assertEquals(listOf("3"), getTaggedTabs().map { it.tabId })
            assertTrue(existsWithContent("3"))
            // tabs that aren't in a playlist or tagged are only a cache, so they're left behind
            assertFalse(existsWithContent("2"))
        }
        copy.close()
    }

    @Test
    fun everyPlaylistIsCopiedFromBeforePlaylistsHadSyncIds() = runBlocking {
        val file = context.getDatabasePath("saved-copy-old-test.db")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE playlist (id INTEGER PRIMARY KEY NOT NULL, user_created INTEGER NOT NULL, title TEXT NOT NULL, date_created INTEGER NOT NULL, date_modified INTEGER NOT NULL, description TEXT NOT NULL)")
            for ((id, title) in listOf(1 to "Setlist", 2 to "Campfire")) db.execSQL("INSERT INTO playlist VALUES ($id, 1, '$title', 0, 0, '')")
        }

        val copy = build(Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java))
        copy.copySavedData(file)

        assertEquals(setOf("Setlist", "Campfire"), copy.dataAccess().getPlaylists().map { it.title }.toSet())
        copy.close()
    }

    @Test
    fun withNoSavedDatabaseNothingIsCopied() {
        val copy = build(Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java))
        assertEquals(0, copy.copySavedData(context.getDatabasePath("missing.db")))
        copy.close()
    }
}
