package com.gbros.tabslite.data

import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend

/** Downloads tabs into the database. Every downloaded tab with content is stored through here, so one that's blank on the server never replaces its last copy. */
internal class TabDownloader(
    /** Where the tabs are stored */
    private val database: AppDatabase,
    /** Where the tabs are downloaded from */
    private val backend: TabsBackend,
) {
    /**
     * The tabs with [tabIds] as the server has them now, without storing them; ones the user can't read are left out.
     * @throws TabsBackend.NoInternetException if the server can't be reached
     */
    suspend fun fetch(tabIds: Collection<String>): List<Tab> = inChunks(tabIds) { it }

    /**
     * Downloads the tabs with [tabIds] again, whatever is stored, and returns them as [store] does; ones the user can't read are left out.
     * @throws TabsBackend.NoInternetException if the server can't be reached, with what was downloaded until then stored
     */
    suspend fun fetchAndStore(tabIds: Collection<String>): List<Tab> = inChunks(tabIds) { store(it) }

    /** Fetches the tabs with [tabIds] and returns what [use] makes of each chunk of them, called before the next is fetched */
    private suspend fun inChunks(tabIds: Collection<String>, use: suspend (List<Tab>) -> List<Tab>): List<Tab> =
        tabIds.distinct().chunked(TabsBackend.MAX_TABS_PER_FETCH).flatMap { chunk ->
            val fetched = try {
                backend.fetchTabs(chunk)
            } catch (ex: NotFoundException) {
                AppLog.i(TAG, "None of ${chunk.size} tabs to download are readable", ex)
                emptyList()
            }
            use(fetched)
        }

    /** Stores [fetched] and returns them as stored: with the content already here where the server's is blank, as this may be the last copy */
    suspend fun store(fetched: List<Tab>): List<Tab> {
        val blankIds = fetched.filter { it.content.isBlank() }.map { it.tabId }
        val storedContent = if (blankIds.isEmpty()) emptyMap() else database.dataAccess().getTabs(blankIds).associate { it.tabId to it.content }
        val tabs = fetched.map { tab -> storedContent[tab.tabId]?.takeIf { it.isNotBlank() }?.let { tab.copy(content = it) } ?: tab }
        database.upsertTabs(tabs)
        return tabs
    }

    /** [store] for one tab */
    suspend fun store(fetched: Tab): Tab = store(listOf(fetched)).single()
}
