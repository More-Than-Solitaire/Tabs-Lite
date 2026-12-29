package com.gbros.tabslite.data

import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/**
 * The Popular list. Only its first page is stored as a playlist, to show offline: the content of every tab in a stored
 * playlist is downloaded, which would be a billed read for each song scrolled past.
 */
class PopularSongs(
    /** Where the first page is stored */
    private val database: AppDatabase,
    /** Fetches the pages */
    private val backend: TabsBackend,
    /** The songs of the stored first page, in order */
    private val firstPage: Flow<List<PlaylistTab>>,
) {
    /** Where fetching the next page stands */
    enum class NextPage {
        /** There may be one, which [loadMore] fetches */
        Ready,

        /** It's being fetched */
        Loading,

        /** It couldn't be fetched, for lack of internet */
        Offline,

        /** It couldn't be fetched, for another reason */
        Failed,

        /** The last page is loaded */
        None,
    }

    /** What's loaded of Popular */
    data class Loaded(
        /** Most popular first. The entries after the first page aren't stored, and have negative IDs. */
        val songs: List<PlaylistTab>,
        /** Whether there are more songs to fetch */
        val nextPage: NextPage,
    )

    /** The pages after the first */
    private data class LaterPages(val songs: List<PlaylistTab> = emptyList(), val loadedPages: Int = 1, val next: NextPage = NextPage.Ready)

    /** The pages fetched since the first page was last replaced */
    private val later = MutableStateFlow(LaterPages())

    /** Held while fetching, so a page isn't added to a first page it doesn't follow */
    private val fetching = Mutex()

    /** Goes down and is never reused, or a song picked by its entry would turn into another after a refresh */
    private var nextEntryId = -1

    /** What's loaded of Popular, each song once */
    val loaded: Flow<Loaded> = combine(firstPage, later) { first, later ->
        // the ranking changes, so a song can be on two pages
        val songIds = first.mapTo(HashSet()) { it.tab.songId }
        Loaded(first + later.songs.filter { it.tab.songId !in songIds }, later.next)
    }

    /** Replaces the list with the current first page, or throws and leaves it as it is */
    suspend fun refresh() = fetching.withLock {
        val page = backend.fetchTopTabs(page = 1)
        val songs = page.getSongs()
        if (songs.isEmpty()) {
            // don't overwrite with an empty list
            throw NotFoundException("Top tabs result was empty")
        }

        database.replaceTopTabs(songs)
        later.value = LaterPages(next = if (page.hasMore) NextPage.Ready else NextPage.None)
        AppLog.i(TAG, "Top tabs fetched successfully.")
    }

    /** Adds the next page with songs that aren't in the list yet. A failure shows in [loaded], and calling this again tries again. */
    suspend fun loadMore() = fetching.withLock {
        if (later.value.next == NextPage.None) return@withLock
        later.update { it.copy(next = NextPage.Loading) }
        try {
            val known = (firstPage.first() + later.value.songs).mapTo(HashSet()) { it.tab.songId }
            do {
                val pageNumber = later.value.loadedPages + 1
                val page = backend.fetchTopTabs(pageNumber)
                val tabs = page.getSongs().filter { known.add(it.songId) }
                database.dataAccess().insertTabsIfMissing(tabs)
                val now = Clock.System.now().toEpochMilliseconds()
                val songs = tabs.map { tab ->
                    val entry = PlaylistEntry(nextEntryId--, Playlist.TOP_TABS_PLAYLIST_ID, tab.tabId, nextEntryId = null, prevEntryId = null, dateAdded = now, transpose = 0)
                    PlaylistTab(tab, entry)
                }
                val next = when {
                    !page.hasMore -> NextPage.None
                    songs.isEmpty() -> NextPage.Loading
                    else -> NextPage.Ready
                }
                later.update { LaterPages(it.songs + songs, pageNumber, next) }
            } while (next == NextPage.Loading)
        } catch (ex: CancellationException) {
            later.update { it.copy(next = NextPage.Ready) }
            throw ex
        } catch (ex: TabsBackend.NoInternetException) {
            AppLog.i(TAG, "Fetching more top tabs failed due to no internet connection.", ex)
            later.update { it.copy(next = NextPage.Offline) }
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Unexpected exception fetching more top tabs: ${ex.message}", ex, "playlist.top_tabs")
            later.update { it.copy(next = NextPage.Failed) }
        }
    }
}
