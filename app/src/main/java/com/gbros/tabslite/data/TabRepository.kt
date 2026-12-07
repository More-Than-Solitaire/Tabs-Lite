package com.gbros.tabslite.data

import android.content.res.Resources.NotFoundException
import android.util.Log
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend

/**
 * Gets tabs, downloading them when they aren't stored yet
 */
class TabRepository(private val dataAccess: DataAccess, private val backend: TabsBackend) {
    /**
     * Make sure the full tab (not just the part shown in search results) is stored, downloading it
     * if its content hasn't been downloaded yet, or if [forceDownload].
     *
     * @return the stored tab
     */
    suspend fun load(tabId: String, forceDownload: Boolean = false): Tab {
        return if (forceDownload || !dataAccess.existsWithContent(tabId)) {
            Log.d(TAG, "Fetching tab $tabId from internet (force = $forceDownload)")
            backend.fetchTab(tabId).also { dataAccess.upsert(it) }
        } else {
            dataAccess.getTabInstance(tabId)
        }
    }

    /**
     * Download the tabs in a playlist (or in every playlist, if [playlistId] is null) whose content
     * hasn't been downloaded yet, one at a time. Stops at the first tab that fails for lack of
     * internet; other failures skip that tab.
     */
    suspend fun downloadMissingPlaylistTabs(playlistId: Int? = null, onProgressChange: (progress: Float) -> Unit = {}) {
        val emptyTabs: List<String> = if (playlistId == null) dataAccess.getEmptyPlaylistTabIds() else dataAccess.getEmptyPlaylistTabIds(playlistId)
        Log.d(TAG, "Found ${emptyTabs.size} empty playlist tabs (filter by playlist id: $playlistId) to fetch")
        var numFetchedTabs = 0f
        emptyTabs.forEach { tabId ->
            try {
                onProgressChange(++numFetchedTabs / emptyTabs.size.toFloat())
                dataAccess.upsert(backend.fetchTab(tabId))
            } catch (ex: TabsBackend.NoInternetException) {
                Log.i(TAG, "Not connected to the internet during empty tab fetch for tab $tabId for playlist $playlistId: ${ex.message}. Skipping the rest of the tabs in this playlist.")
                throw ex  // exit the fetch if we're not connected to the internet
            } catch (ex: TabsBackend.UnavailableForLegalReasonsException) { // must be before catch for NotFoundException since this is a type of NotFoundException
                Log.i(TAG, "Tab $tabId unavailable for legal reasons.")
            } catch (ex: NotFoundException) {
                Log.e(TAG, "Tab NOT FOUND during fetch of empty tab $tabId for playlist $playlistId")
            } catch (ex: Exception) {
                Log.w(TAG, "Fetch of empty tab $tabId for playlist $playlistId failed: ${ex.message}", ex)
            }
        }
        onProgressChange(1f)
        Log.i(TAG, "Done fetching ${emptyTabs.size} empty tabs")
    }
}
