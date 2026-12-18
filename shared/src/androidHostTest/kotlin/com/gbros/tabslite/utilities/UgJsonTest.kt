package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.tab.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The expected values were captured from the old Gson code with the same JSON files, so the tabs the app shows stay the same */
class UgJsonTest {
    /** The text of the test file [name] in `src/androidHostTest/resources/ug` */
    private fun resource(name: String) = File("src/androidHostTest/resources/ug/$name").readText()

    /** The fields of [t] these tests compare, joined with `|` */
    private fun dump(t: Tab) = listOf(
        t.tabId, t.songId, t.songName, t.artistName, t.artistId, t.type, t.instrument, t.part, t.version, t.votes, t.rating, t.date,
        t.status, t.tabAccessType, t.tonalityName, t.versionDescription, t.isVerified, t.versionsCount,
    ).joinToString("|")

    /** The expected [dump] of the Wonderwall chords tab `7567-2165047` */
    private val wonderwall1 = "7567-2165047|7567-12658|Wonderwall|Oasis|7567-1146|Chords|||13|4521|4.81457|1121731200|approved|public|F#m|Capo 2 & <strum> 'pattern'|true|2"
    /** The expected [dump] of the Wonderwall intro tab `7567-2165048` */
    private val wonderwall2 = "7567-2165048|7567-12658|Wonderwall|Oasis|7567-1146|Tabs||intro|2|12|4.0|1131731200|approved|public|||false|2"
    /** The expected [dump] of a pending ukulele tab (UG's "Ukulele Chords", split into type and instrument) whose song and artist names have non-ASCII characters and quotes */
    private val senorita = "7567-99|7567-7|Señorita – 日本|Ünïcode \"Band\"|7567-8|Chords|ukulele||1|0|0.0|0|pending|public|C||false|1"

    @Test
    fun aSearchPageReadsAsGsonReadIt() {
        val page = UgJson.searchPage(resource("search.json"))
        assertEquals(listOf(wonderwall1, wonderwall2, senorita), page.getTabsInOrder().map(::dump))
        assertEquals(listOf(wonderwall1, senorita), page.getSongs().map(::dump))
        assertTrue(page.didYouMean.isNullOrBlank())
    }

    @Test
    fun aDidYouMeanAnswerIsASuggestedSearch() {
        val page = UgJson.searchPage("\"wonderwal\"")
        assertEquals("wonderwal", page.didYouMean)
        assertEquals(emptyList<Tab>(), page.getTabsInOrder())
    }

    @Test
    fun topTabsReadAsGsonReadThem() {
        assertEquals(
            listOf(
                "7567-1|7567-2|Hallelujah|Jeff Buckley|7567-3|Chords|||2|900|4.9|1300000000|approved|public|C||true|1",
                "7567-4|7567-5|Perfect|Ed Sheeran|7567-6|Chords|||1|10|4.5|1500000000|approved|public|G|Capo 1|false|1",
            ),
            UgJson.topTabs(resource("top.json")).map { dump(it.toTab()) },
        )
    }

    @Test
    fun suggestionsAndTheServerTimeRead() {
        assertEquals(listOf("wonderwall", "wonder"), UgJson.searchSuggestions("""{"suggestions":["wonderwall","wonder"],"x":1}"""))
        assertEquals(1_796_799_909L, UgJson.serverTimestamp("""{"timestamp":1796799909,"x":"y"}""").timestamp)
    }

    @Test
    fun missingFieldsGetDefaults() {
        // Gson left missing text fields null, so building the tab failed; defaults are used now
        val page = UgJson.searchPage("""{"tabs":[{"id":5,"song_id":6,"song_name":"X","artist_id":7,"artist_name":"Y"}],"artists":[]}""")
        assertEquals(listOf("7567-5|7567-6|X|Y|7567-7||||0|0|0.0|0|||||false|1"), page.getTabsInOrder().map(::dump))
        assertNull(UgJson.searchPage("""{"tabs":[],"artists":[]}""").didYouMean)
    }

    @Test
    fun nullValuesKeepTheirDefaults() {
        val tab = UgJson.topTabs("""[{"id":1,"song_id":2,"song_name":"A","artist_id":3,"artist_name":"B","type":null,"votes":null,"date":null}]""").single().toTab()
        assertEquals("", tab.type)
        assertEquals(0, tab.votes)
        assertEquals(0L, tab.date)
    }
}
