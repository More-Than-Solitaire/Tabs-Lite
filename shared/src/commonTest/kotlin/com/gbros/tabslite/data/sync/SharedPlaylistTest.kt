package com.gbros.tabslite.data.sync

import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of [SharedPlaylist] links */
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
