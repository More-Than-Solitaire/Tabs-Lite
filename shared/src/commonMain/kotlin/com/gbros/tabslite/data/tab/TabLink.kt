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
     * Links shared by older versions of the app use the plain numeric ID of tabs from
     * ultimate-guitar.com, which are now stored with a prefix ([Tab.UG_ID_PREFIX]).
     */
    fun normalizeTabId(tabId: String): String =
        if (tabId.isNotEmpty() && tabId.all { it.isDigit() }) Tab.UG_ID_PREFIX + tabId else tabId
}
