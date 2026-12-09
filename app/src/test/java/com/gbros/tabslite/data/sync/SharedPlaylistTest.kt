package com.gbros.tabslite.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedPlaylistTest {
    @Test
    fun linkOpensTheSharedPlaylistPage() {
        assertEquals("https://tabslite.com/playlist/abc123", SharedPlaylist.link("abc123"))
    }

    @Test
    fun linkPatternMatchesLinks() {
        assertEquals(SharedPlaylist.link("abc123"), SharedPlaylist.LINK_PATTERN.replace("{shareId}", "abc123"))
    }
}
