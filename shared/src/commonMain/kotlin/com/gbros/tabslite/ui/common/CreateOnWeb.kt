package com.gbros.tabslite.ui.common

import io.ktor.http.encodeURLParameter

/** The website reads these paths and parameters, so they change together. */
object CreateOnWeb {
    /** The website's origin, which every URL here starts with */
    private const val ORIGIN = "https://tabslite.com"

    /** The page for creating a tab, starting with picking its song */
    const val CREATE = "$ORIGIN/create"

    /** [CREATE] with its song picker starting from [songQuery], or just [CREATE] if that's blank */
    fun create(songQuery: String = ""): String =
        if (songQuery.isBlank()) CREATE else "$CREATE?q=${songQuery.trim().encodeURLParameter()}"

    /** The page for writing a new version of song [songId], starting from the content of tab [tabId] */
    fun newVersion(songId: String, tabId: String): String =
        "$ORIGIN/create/tab?song=${songId.encodeURLParameter()}&from=${tabId.encodeURLParameter()}"

    /** The page for suggesting a fix to tab [tabId] of song [songId] */
    fun suggestFix(songId: String, tabId: String): String =
        "$ORIGIN/create/tab?song=${songId.encodeURLParameter()}&fix=${tabId.encodeURLParameter()}"
}
