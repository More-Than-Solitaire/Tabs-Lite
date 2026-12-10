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
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    @After
    fun close() = database.close()

    @Test
    fun everyFieldOfATabIsWritten() = runBlocking {
        val tab = Tab(
            tabId = "tab-1",
            songName = "Secret Song",
            status = Tab.STATUS_PRIVATE,
            recommended = arrayListOf("tab-2"),
            contributorUserId = "alice",
            content = "[ch]G[/ch]",
            readers = listOf("alice", "bob"),
            sharedVia = listOf("playlist-1"),
        )

        database.upsertTabs(listOf(tab))

        assertEquals(tab, database.dataAccess().getTabInstance("tab-1"))
        assertEquals(Tab.COLUMNS.size, tab.toBindArgs().size)
    }
}
