package com.gbros.tabslite.data

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of telling the website's home page from its other links */
class TabsLiteSiteTest {
    @Test
    fun onlyTheHomePageOpensHome() {
        for (link in listOf("https://tabslite.com", "https://tabslite.com/", "https://tabslite.com/?utm_source=x", "https://tabslite.com/#top")) {
            assertTrue(isSiteHomeLink(link), link)
        }
        for (link in listOf("https://tabslite.com/tab/abc", "https://tabslite.com/tv", "https://tabslite.com.example.com/", "https://example.com/")) {
            assertFalse(isSiteHomeLink(link), link)
        }
    }
}
