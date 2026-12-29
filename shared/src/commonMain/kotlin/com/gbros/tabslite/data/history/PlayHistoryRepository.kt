package com.gbros.tabslite.data.history

import androidx.sqlite.SQLiteException
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Which tabs were opened and played on this device, and when. It's never sent anywhere, and isn't in backup files. */
class PlayHistoryRepository(
    /** Stores the history */
    private val dataAccess: DataAccess,
    /** Says whether the user wants a history kept */
    private val settings: SettingsRepository,
    /** For writes that outlive the screen they're from */
    private val scope: CoroutineScope,
    /** The time */
    private val clock: Clock,
    /** Waits until [clock] reaches the time given */
    private val waitUntil: suspend (Instant) -> Unit,
    /** Whether this device keeps a history at all; not on one that has nowhere to show it */
    private val available: Boolean = true,
) {
    /** Whether anything is in the history */
    val hasHistory: Flow<Boolean> get() = dataAccess.observeHasPlayHistory().distinctUntilChanged()

    /** The tabs last opened or played, newest first and each one once */
    fun recentTabs(recent: Recent): Flow<List<RecentTab>> = when (recent) {
        Recent.Opened -> dataAccess.observeOpenedTabs()
        Recent.Played -> dataAccess.observePlayedTabs()
    }

    /** Whether tabs are being added to the history: the user wants one, and this device has one */
    val keepsHistory: Flow<Boolean> get() = settings.observe { available && it.keepPlayHistory }

    /** When songs were last played, and how often */
    val songPlays: Flow<SongPlays> get() = dataAccess.observePlaysOfTabs().map { SongPlays(it.toSet()) }.distinctUntilChanged()

    /** Forgets everything that was opened or played */
    suspend fun clear() = dataAccess.clearPlayHistory()

    /** Forgets that a tab was opened or played, with every other version of its song that was, since they're shown as one */
    fun forget(tab: Tab) {
        scope.launch {
            storing("data.forget_play") {
                val versions = if (tab.songId.isBlank() || tab.songId == "0") emptyList() else dataAccess.getTabIdsOfSong(tab.songId)
                dataAccess.removeFromPlayHistory((versions + tab.tabId).distinct())
            }
        }
    }

    /** Forgets what was last opened longer ago than [KEPT_FOR], in the background */
    fun start() {
        scope.launch { storing("data.prune_play_history") { dataAccess.deletePlaysBefore((clock.now() - KEPT_FOR).toEpochMilliseconds()) } }
    }

    /** Records one tab screen's tab for as long as [screenScope] lasts */
    fun newRecorder(screenScope: CoroutineScope): PlayRecorder = PlayRecorder(this, screenScope, clock, waitUntil)

    /** Records that [tabId] was opened now. Returns the ID to record it as played with, or null if no history is kept. */
    internal suspend fun recordOpened(tabId: String): Int? = scope.async {
        storing("data.record_opened") {
            if (!isKept()) return@storing null
            val now = clock.now().toEpochMilliseconds()
            dataAccess.recordOpened(tabId, now, continuesAfter = now - SAME_VISIT.inWholeMilliseconds)
        }
    }.await()

    /** Records that the tab opened as [playId] is being played now, unless the history was cleared or turned off since */
    internal suspend fun recordPlayed(playId: Int) = scope.async {
        storing("data.record_played") { if (isKept()) dataAccess.setPlayed(playId, clock.now().toEpochMilliseconds()) }
    }.await()

    /** Whether to write to the history now */
    private suspend fun isKept(): Boolean = available && settings.current().keepPlayHistory

    /** What [write] returns, or null if the database can't be written: a full disk mustn't break the tab being opened */
    private suspend fun <T> storing(what: String, write: suspend () -> T): T? = try {
        write()
    } catch (ex: SQLiteException) {
        ErrorReports.unexpected(TAG, "Couldn't write the play history: ${ex.message}", ex, what)
        null
    }

    companion object {
        /** How long the history goes back */
        val KEPT_FOR: Duration = 365.days

        /** Opening a tab again within this is the same time playing it, as after a look at another version */
        val SAME_VISIT: Duration = 30.minutes
    }
}
