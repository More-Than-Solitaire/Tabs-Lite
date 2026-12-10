package com.gbros.tabslite.data.tab

/**
 * Tab links (`https://tabslite.com/tab/{tabId}`), which the app shares and opens
 */
object TabLink {
    private const val LINK_PREFIX = "https://tabslite.com/tab/"

    /**
     * The deep link pattern for a tab, with `{tabId}` as the placeholder
     */
    const val LINK_PATTERN = "$LINK_PREFIX{tabId}"

    /**
     * The link that opens a tab
     */
    fun link(tabId: String): String = LINK_PREFIX + tabId

    /**
     * The tab ID to load for an ID from a link. Links shared by older versions of the app use the
     * plain numeric ID of tabs from the original tabs database, which are now stored with a
     * `7567-` prefix.
     */
    fun normalizeTabId(tabId: String): String =
        if (tabId.isNotEmpty() && tabId.all { it.isDigit() }) "7567-$tabId" else tabId
}
