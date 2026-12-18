package com.gbros.tabslite.data.tab

import kotlin.test.assertEquals
import kotlin.test.assertNull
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

    @Test
    fun tabIdIsReadFromTabLinks() {
        assertEquals("7567-1052518", TabLink.tabIdFromLink("https://tabslite.com/tab/7567-1052518"))
        assertEquals("aBcD123", TabLink.tabIdFromLink("https://www.tabslite.com/tab/aBcD123/"))
        assertEquals("1052518", TabLink.tabIdFromLink("http://TabsLite.com/tab/1052518#top"))
    }

    @Test
    fun otherLinksHaveNoTabId() {
        assertNull(TabLink.tabIdFromLink("https://tabslite.com/tab/aBcD123?invite=secret"))
        assertNull(TabLink.tabIdFromLink("https://tabslite.com/tab/"))
        assertNull(TabLink.tabIdFromLink("https://tabslite.com/playlist/abc"))
        assertNull(TabLink.tabIdFromLink("https://example.com/tab/123"))
        assertNull(TabLink.tabIdFromLink("https://tabslite.com.example.com/tab/123"))
    }
}
