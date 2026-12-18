package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.TABSLITE_ORIGIN

/** Links to tabs on tabslite.com, which the app shares and opens */
object TabLink {
    /** What a tab's link is before its ID */
    private const val LINK_PREFIX = "$TABSLITE_ORIGIN/tab/"

    /** A tab's link, with `{tabId}` in place of its ID */
    const val LINK_PATTERN = "$LINK_PREFIX{tabId}"

    /** With an optional invite to a private tab ([com.gbros.tabslite.data.sync.SharingRules.inviteLink]) */
    const val INVITE_LINK_PATTERN = "$LINK_PATTERN?invite={invite}"

    /** The link to the tab with [tabId] */
    fun link(tabId: String): String = LINK_PREFIX + tabId

    /**
     * The tab ID in a plain tab link (`https://tabslite.com/tab/{tabId}`, also with `www.` or `http`), not yet
     * [normalized][normalizeTabId]; null for any other link, or one with a query (an invite), which only the deep link handles.
     */
    fun tabIdFromLink(uri: String): String? {
        val path = TAB_LINK_PREFIXES.firstNotNullOfOrNull { prefix -> uri.takeIf { it.startsWith(prefix, ignoreCase = true) }?.substring(prefix.length) }
            ?: return null
        val tabId = path.substringBefore('#').removeSuffix("/")
        return tabId.takeIf { it.isNotEmpty() && it.none { c -> c == '/' || c == '?' } }
    }

    /** The starts of the links [tabIdFromLink] reads a tab ID from */
    private val TAB_LINK_PREFIXES = listOf("https://", "http://").flatMap { scheme ->
        listOf("tabslite.com/tab/", "www.tabslite.com/tab/").map { scheme + it }
    }

    /**
     * The tab ID to load for an ID from a link: older app versions shared the plain numeric ID of ultimate-guitar.com
     * tabs, which are now stored with a prefix ([Tab.UG_ID_PREFIX]).
     */
    fun normalizeTabId(tabId: String): String =
        if (tabId.isNotEmpty() && tabId.all { it.isDigit() }) Tab.UG_ID_PREFIX + tabId else tabId
}
