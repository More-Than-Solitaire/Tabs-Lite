package com.gbros.tabslite.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingTest {
    @Test
    fun suggestsTitleAndArtistTogetherThenEachAlone() {
        assertEquals(listOf("Wonderwall Oasis", "Wonderwall", "Oasis"), NowPlaying("Wonderwall", "Oasis").suggestions())
    }

    @Test
    fun withoutAnArtistOnlyTheTitleIsSuggested() {
        assertEquals(listOf("Wonderwall"), NowPlaying("Wonderwall", null).suggestions())
        assertEquals(listOf("Wonderwall"), NowPlaying.of("Wonderwall", "  ")!!.suggestions())
    }

    @Test
    fun aSongNamedAfterItsArtistIsSuggestedOnce() {
        assertEquals(listOf("Weezer weezer", "Weezer"), NowPlaying("Weezer", "weezer").suggestions())
    }

    @Test
    fun aTrackNeedsATitle() {
        assertNull(NowPlaying.of(null, "Oasis"))
        assertNull(NowPlaying.of(" ", "Oasis"))
        assertEquals(NowPlaying("Wonderwall", "Oasis"), NowPlaying.of(" Wonderwall ", "Oasis "))
    }

    @Test
    fun suggestionsMatchingTheQueryIgnoringCase() {
        val track = NowPlaying("Wonderwall", "Oasis")
        assertEquals(track.suggestions(), track.suggestionsFor(" "))
        assertEquals(listOf("Wonderwall Oasis", "Wonderwall"), track.suggestionsFor("WONDER"))
        assertEquals(emptyList<String>(), track.suggestionsFor("creep"))
    }
}
