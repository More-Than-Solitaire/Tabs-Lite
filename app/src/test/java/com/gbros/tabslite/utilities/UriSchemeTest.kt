package com.gbros.tabslite.utilities

import org.junit.Assert.assertEquals
import org.junit.Test

/** [uriScheme] keeps only a link's scheme, or "unknown" if it has none */
class UriSchemeTest {
    @Test
    fun onlyTheSchemeIsKept() {
        assertEquals("mailto", "mailto:support@example.com?subject=Feedback&body=account%201234abcd".uriScheme())
        assertEquals("https", "https://tabslite.com/playlist/abc?invite=secret".uriScheme())
    }

    @Test
    fun somethingWithoutASchemeIsUnknown() {
        assertEquals("unknown", "support@example.com".uriScheme())
        assertEquals("unknown", "".uriScheme())
        assertEquals("unknown", "not a scheme:secret".uriScheme())
    }
}
