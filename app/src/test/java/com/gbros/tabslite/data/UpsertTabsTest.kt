package com.gbros.tabslite.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.tab.Tab
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [AppDatabase.upsertTabs] writes tabs with raw SQL from [Tab.COLUMNS] and [Tab.toBindArgs], so a
 * field missing from either would be reset to its default
 */
@RunWith(RobolectricTestRunner::class)
class UpsertTabsTest {
    /** An in-memory database for each test */
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    /** Closes the database after each test */
    @After
    fun close() = database.close()

    @Test
    fun everyFieldOfATabIsWritten() = runBlocking {
        // every column set to a non-default value
        val tab = Tab(
            tabId = "tab-1",
            songId = "song-1",
            songName = "Secret Song",
            songGenre = "Folk",
            artistName = "Alice",
            artistId = "artist-1",
            type = "Chords",
            part = "Intro",
            version = 3,
            votes = 17,
            rating = 4.5,
            date = 1_700_000_000L,
            status = Tab.STATUS_PRIVATE,
            tabAccessType = "private",
            tonalityName = "Am",
            versionDescription = "Acoustic",
            isVerified = true,
            isTabMl = true,
            versionsCount = 5,
            recommended = arrayListOf("tab-2"),
            difficulty = "advanced",
            tuning = "D A D G B E",
            capo = 2,
            contributorUserId = "alice",
            contributorUserName = "Alice A.",
            content = "[ch]G[/ch]",
            readers = listOf("alice", "bob"),
            sharedVia = listOf("playlist-1"),
        )

        database.upsertTabs(listOf(tab))

        assertEquals(tab, database.dataAccess().getTabInstance("tab-1"))
        assertEquals(Tab.COLUMNS.size, tab.toBindArgs().size)
    }
}
