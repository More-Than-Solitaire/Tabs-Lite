package com.gbros.tabslite.ui.common

import io.ktor.http.encodeURLParameter

/**
 * The tabslite.com pages for creating and editing tabs, which an edition without accounts
 * ([com.gbros.tabslite.Edition.FOSS]) opens instead of its own create screens. The website reads these
 * paths and parameters in `web/src/views/CreateTabPage.tsx`, so they change together.
 */
object CreateOnWeb {
    private const val ORIGIN = "https://tabslite.com"

    /**
     * Creating a tab, starting with picking its song
     */
    const val CREATE = "$ORIGIN/create"

    /**
     * Creating a tab, starting with a search for its song named [songQuery]
     */
    fun create(songQuery: String = ""): String =
        if (songQuery.isBlank()) CREATE else "$CREATE?q=${songQuery.trim().encodeURLParameter()}"

    /**
     * Writing a new version of the song with [songId], starting from the content of the tab with [tabId]
     */
    fun newVersion(songId: String, tabId: String): String =
        "$ORIGIN/create/tab?song=${songId.encodeURLParameter()}&from=${tabId.encodeURLParameter()}"

    /**
     * Suggesting a fix to the tab with [tabId] of the song with [songId], which replaces it once approved
     */
    fun suggestFix(songId: String, tabId: String): String =
        "$ORIGIN/create/tab?song=${songId.encodeURLParameter()}&fix=${tabId.encodeURLParameter()}"
}
