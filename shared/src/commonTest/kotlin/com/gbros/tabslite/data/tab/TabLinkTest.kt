package com.gbros.tabslite.data.tab

import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of [TabLink] */
class TabLinkTest {
    @Test
    fun linkUsesTheWebsiteTabPath() {
        assertEquals("https://tabslite.com/tab/7567-1052518", TabLink.link("7567-1052518"))
        assertEquals("https://tabslite.com/tab/{tabId}", TabLink.LINK_PATTERN)
    }

    @Test
    fun numericIdsFromOldLinksGetThePrefix() {
        assertEquals("7567-1052518", TabLink.normalizeTabId("1052518"))
    }

    @Test
    fun currentIdsAreUnchanged() {
        assertEquals("7567-1052518", TabLink.normalizeTabId("7567-1052518"))
        assertEquals("aBcD123", TabLink.normalizeTabId("aBcD123"))
        assertEquals("", TabLink.normalizeTabId(""))
    }
}
