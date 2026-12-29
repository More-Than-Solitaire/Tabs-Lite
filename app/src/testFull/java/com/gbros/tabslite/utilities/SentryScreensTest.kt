package com.gbros.tabslite.utilities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The screen names [SentryScreens] reports and which screens it treats as private */
class SentryScreensTest {
    @Test
    fun routeNamesLeaveOutArguments() {
        assertEquals("HomeRoute", SentryScreens.routeName("com.gbros.tabslite.ui.home.HomeRoute"))
        assertEquals("TabRoute", SentryScreens.routeName("com.gbros.tabslite.ui.tab.TabRoute/{tabId}?transpose={transpose}"))
        assertEquals("SearchRoute", SentryScreens.routeName("com.gbros.tabslite.ui.search.SearchRoute?query={query}"))
        assertEquals("TunerRoute", SentryScreens.routeName("com.gbros.tabslite.ui.tuner.TunerRoute"))
        assertNull(SentryScreens.routeName(null))
        assertNull(SentryScreens.routeName(""))
    }

    @Test
    fun theAccountScreenIsPrivate() {
        assertTrue(SentryScreens.isPrivate("AccountRoute"))
        assertFalse(SentryScreens.isPrivate("TabRoute"))
        assertFalse(SentryScreens.isPrivate(null))
        // what someone searches for isn't personal data
        assertFalse(SentryScreens.isPrivate("SearchRoute"))
    }

    @Test
    fun anyScreenIsPrivateWhileADialogWithPersonalDataIsShown() {
        PrivateContent.add()
        try {
            assertTrue(SentryScreens.isPrivate("TabRoute"))
            assertTrue(SentryScreens.isPrivate(null))
        } finally {
            PrivateContent.remove()
        }
        assertFalse(SentryScreens.isPrivate("TabRoute"))
    }
}
