package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.TABSLITE_ORIGIN

/**
 * Tab links (`https://tabslite.com/tab/{tabId}`), which the app shares and opens
 */
object TabLink {
    private const val LINK_PREFIX = "$TABSLITE_ORIGIN/tab/"

    /**
     * The deep link pattern for a tab, with `{tabId}` as the placeholder
     */
    const val LINK_PATTERN = "$LINK_PREFIX{tabId}"

    /**
     * The deep link pattern for a tab with an optional invite to a private tab
     * ([com.gbros.tabslite.data.sync.SharingRules.inviteLink]), with `{tabId}` and `{invite}` as
     * the placeholders
     */
    const val INVITE_LINK_PATTERN = "$LINK_PATTERN?invite={invite}"

    /**
     * The link that opens a tab
     */
    fun link(tabId: String): String = LINK_PREFIX + tabId

    /**
     * The tab ID in a plain tab link (`https://tabslite.com/tab/{tabId}`, also with `www.` or `http`), not
     * yet [normalized][normalizeTabId], or null for any other link. A link with a query (an invite to a
     * private tab) is null too, since only the deep link handles those.
     */
    fun tabIdFromLink(uri: String): String? {
        val path = TAB_LINK_PREFIXES.firstNotNullOfOrNull { prefix -> uri.takeIf { it.startsWith(prefix, ignoreCase = true) }?.substring(prefix.length) }
            ?: return null
        val tabId = path.substringBefore('#').removeSuffix("/")
        return tabId.takeIf { it.isNotEmpty() && it.none { c -> c == '/' || c == '?' } }
    }

    private val TAB_LINK_PREFIXES = listOf("https://", "http://").flatMap { scheme ->
        listOf("tabslite.com/tab/", "www.tabslite.com/tab/").map { scheme + it }
    }

    /**
     * The tab ID to load for an ID from a link. Links shared by older versions of the app use the
     * plain numeric ID of tabs from ultimate-guitar.com, which are now stored with a prefix
     * ([Tab.UG_ID_PREFIX]).
     */
    fun normalizeTabId(tabId: String): String =
        if (tabId.isNotEmpty() && tabId.all { it.isDigit() }) Tab.UG_ID_PREFIX + tabId else tabId
}
