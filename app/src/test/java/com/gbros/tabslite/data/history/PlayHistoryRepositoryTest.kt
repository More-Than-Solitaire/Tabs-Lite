package com.gbros.tabslite.data.history

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.Executor
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** When a tab counts as played, to the second, and when opening it again is the same time playing it */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlayHistoryRepositoryTest {
    /** Runs Room's queries and transactions on the calling thread */
    private val inline = Executor { it.run() }

    /** An empty database */
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries().setQueryExecutor(inline).setTransactionExecutor(inline).build()

    /** The time, moved on by [pass] */
    private val time = MutableStateFlow(Instant.fromEpochSeconds(1_800_000_000))

    /** Reads [time] */
    private val clock = object : Clock {
        override fun now(): Instant = time.value
    }

    /** Closes the database after each test */
    @After
    fun close() = database.close()

    /** Lets [duration] pass */
    private fun pass(duration: Duration) {
        time.value += duration
    }

    /** The history, writing in [scope] */
    private fun history(scope: CoroutineScope) = PlayHistoryRepository(
        database.dataAccess(), SettingsRepository(database.dataAccess()), scope, clock, waitUntil = { until -> time.first { it >= until } },
    )

    /** Runs [test] with a history whose work is done at once */
    private fun withHistory(test: suspend TestScope.(PlayHistoryRepository) -> Unit) = runTest(UnconfinedTestDispatcher()) { test(history(backgroundScope)) }

    /** How many tabs were played */
    private suspend fun PlayHistoryRepository.played(): Int = recentTabs(Recent.Played).first().size

    @Test
    fun playedAfterSixtySecondsAndNotBefore() = withHistory { history ->
        val recorder = history.newRecorder(backgroundScope)
        recorder.onShown(true)
        recorder.onLoaded("1")

        pass(59.seconds)
        assertEquals(0, history.played())
        pass(1.seconds)
        assertEquals(1, history.played())
    }

    @Test
    fun theTimeOnScreenAddsUpAcrossBreaks() = withHistory { history ->
        val recorder = history.newRecorder(backgroundScope)
        recorder.onLoaded("1")
        recorder.onShown(true)
        pass(40.seconds)
        recorder.onShown(false)
        pass(10.minutes)
        recorder.onShown(true)

        pass(19.seconds)
        assertEquals(0, history.played())
        pass(1.seconds)
        assertEquals(1, history.played())
    }

    @Test
    fun openingAgainWithinHalfAnHourIsTheSameTime() = withHistory { history ->
        val first = openTab(history, "1")
        pass(29.minutes)
        assertEquals(first, openTab(history, "1"))
        // counted from the last time it was opened
        pass(29.minutes)
        assertEquals(first, openTab(history, "1"))
        pass(31.minutes)
        assertNotEquals(first, openTab(history, "1"))
        assertEquals(1, history.recentTabs(Recent.Opened).first().size)
    }

    /** Opens the tab [tabId] on a new screen, and returns the ID of its row in the history */
    private suspend fun TestScope.openTab(history: PlayHistoryRepository, tabId: String): Int? {
        history.newRecorder(backgroundScope).onLoaded(tabId)
        return database.dataAccess().getPlayAfter(tabId, after = 0)?.id
    }

    @Test
    fun aDeviceWithNowhereToShowItKeepsNone() = runTest(UnconfinedTestDispatcher()) {
        val history = PlayHistoryRepository(
            database.dataAccess(), SettingsRepository(database.dataAccess()), backgroundScope, clock, waitUntil = {}, available = false,
        )
        assertNull(openTab(history, "1"))
        assertEquals(false, history.hasHistory.first())
    }
}
