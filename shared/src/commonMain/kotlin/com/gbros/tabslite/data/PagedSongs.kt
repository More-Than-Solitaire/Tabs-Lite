package com.gbros.tabslite.data

import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.playlist.PlaylistTab
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.tab.Tab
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/**
 * A list of songs the server ranks, fetched a page at a time (Popular, Newly added). At most its first page is stored as a playlist, to
 * show offline: the content of every tab in a stored playlist is downloaded, which would be a billed read for each song scrolled past.
 */
class PagedSongs(
    /** Where the songs' tabs are stored, and the first page if it is */
    private val database: AppDatabase,
    /** Fetches a page, counted from 1 */
    private val fetchPage: suspend (page: Int) -> SearchRequestType,
    /** The songs of the first page in order, stored as [Playlist.TOP_TABS_PLAYLIST_ID]; null to store none */
    private val storedFirstPage: Flow<List<PlaylistTab>>?,
    /** The entry ID of the first song that isn't stored; the next ones go down from it, so two lists need ranges that never meet */
    firstEntryId: Int = -1,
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

    /** What's loaded of the list */
    data class Loaded(
        /** In the server's order. The entries that aren't stored have negative IDs. */
        val songs: List<PlaylistTab>,
        /** Whether there are more songs to fetch */
        val nextPage: NextPage,
    )

    /** The pages that aren't stored, and how many are loaded in all */
    private data class UnstoredPages(val songs: List<PlaylistTab>, val loadedPages: Int, val next: NextPage)

    /** The songs of the stored first page, or none */
    private val firstPage: Flow<List<PlaylistTab>> = storedFirstPage ?: flowOf(emptyList())

    /** The pages fetched since the first page was last replaced */
    private val unstored = MutableStateFlow(UnstoredPages(emptyList(), loadedPages = if (storedFirstPage == null) 0 else 1, NextPage.Ready))

    /** Held while fetching, so a page isn't added to a first page it doesn't follow */
    private val fetching = Mutex()

    /** Goes down and is never reused, or a song picked by its entry would turn into another after a refresh */
    private var nextEntryId = firstEntryId

    /** What's loaded, each song once */
    val loaded: Flow<Loaded> = combine(firstPage, unstored) { first, unstored ->
        // the ranking changes, so a song can be on two pages
        val songIds = first.mapTo(HashSet()) { it.tab.songId }
        Loaded(first + unstored.songs.filter { it.tab.songId !in songIds }, unstored.next)
    }

    /** Replaces the list with the current first page, or throws and leaves it as it is */
    suspend fun refresh() = fetching.withLock {
        val page = fetchPage(1)
        val songs = page.getSongs()
        if (songs.isEmpty()) {
            // don't overwrite with an empty list
            throw NotFoundException("The song list was empty")
        }

        val entries = if (storedFirstPage == null) {
            unstoredEntries(songs)
        } else {
            database.replaceTopTabs(songs)
            emptyList()
        }
        unstored.value = UnstoredPages(entries, loadedPages = 1, next = if (page.hasMore) NextPage.Ready else NextPage.None)
        AppLog.i(TAG, "Song list fetched successfully.")
    }

    /** Loads the first page if none is loaded, as [loadMore] does */
    suspend fun loadFirst() {
        if (unstored.value.loadedPages == 0) loadMore()
    }

    /** Adds the next page with songs that aren't in the list yet. A failure shows in [loaded], and calling this again tries again. */
    suspend fun loadMore() = fetching.withLock {
        if (unstored.value.next == NextPage.None) return@withLock
        unstored.update { it.copy(next = NextPage.Loading) }
        try {
            val known = (firstPage.first() + unstored.value.songs).mapTo(HashSet()) { it.tab.songId }
            do {
                val pageNumber = unstored.value.loadedPages + 1
                val page = fetchPage(pageNumber)
                val songs = unstoredEntries(page.getSongs().filter { known.add(it.songId) })
                if (known.isEmpty()) throw NotFoundException("The song list was empty")
                val next = when {
                    !page.hasMore -> NextPage.None
                    songs.isEmpty() -> NextPage.Loading
                    else -> NextPage.Ready
                }
                unstored.update { UnstoredPages(it.songs + songs, pageNumber, next) }
            } while (next == NextPage.Loading)
        } catch (ex: CancellationException) {
            unstored.update { it.copy(next = NextPage.Ready) }
            throw ex
        } catch (ex: TabsBackend.NoInternetException) {
            AppLog.i(TAG, "Fetching more of a song list failed due to no internet connection.", ex)
            unstored.update { it.copy(next = NextPage.Offline) }
        } catch (ex: NotFoundException) {
            // not reported, since every device that asks before the server has the list would
            AppLog.w(TAG, "The server doesn't have this song list: ${ex.message}", ex)
            unstored.update { it.copy(next = NextPage.Failed) }
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Unexpected exception fetching more of a song list: ${ex.message}", ex, "playlist.top_tabs")
            unstored.update { it.copy(next = NextPage.Failed) }
        }
    }

    /** New entries for [tabs], which are stored without their content if they aren't yet, so they can be opened */
    private suspend fun unstoredEntries(tabs: List<Tab>): List<PlaylistTab> {
        database.dataAccess().insertTabsIfMissing(tabs)
        val now = Clock.System.now().toEpochMilliseconds()
        return tabs.map { tab ->
            PlaylistTab(tab, PlaylistEntry(nextEntryId--, Playlist.TOP_TABS_PLAYLIST_ID, tab.tabId, nextEntryId = null, prevEntryId = null, dateAdded = now, transpose = 0))
        }
    }
}
