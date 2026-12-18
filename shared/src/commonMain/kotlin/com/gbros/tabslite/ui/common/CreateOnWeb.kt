package com.gbros.tabslite.ui.common

import io.ktor.http.encodeURLParameter

/** The website reads these paths and parameters, so they change together. */
object CreateOnWeb {
    private const val ORIGIN = "https://tabslite.com"

    const val CREATE = "$ORIGIN/create"

    fun create(songQuery: String = ""): String =
        if (songQuery.isBlank()) CREATE else "$CREATE?q=${songQuery.trim().encodeURLParameter()}"

    fun newVersion(songId: String, tabId: String): String =
        "$ORIGIN/create/tab?song=${songId.encodeURLParameter()}&from=${tabId.encodeURLParameter()}"

    fun suggestFix(songId: String, tabId: String): String =
        "$ORIGIN/create/tab?song=${songId.encodeURLParameter()}&fix=${tabId.encodeURLParameter()}"
}
