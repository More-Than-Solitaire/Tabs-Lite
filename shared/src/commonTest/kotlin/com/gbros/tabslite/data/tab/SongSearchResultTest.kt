package com.gbros.tabslite.data.tab

import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.Preference
import kotlin.test.assertEquals
import kotlin.test.Test

/** Tests of [SongSearchResult.groupBySong] */
class SongSearchResultTest {
    /** A tab [id] of [type] for song [songId], named `Song <songId>` */
    private fun tab(id: String, songId: String, type: String) = Tab(tabId = id, songId = songId, songName = "Song $songId", type = type)

    @Test
    fun songsKeepTheOrderTheyFirstAppearIn() {
        val results = SongSearchResult.groupBySong(listOf(
            tab("1", "b", "Tabs"),
            tab("2", "a", "Chords"),
            tab("3", "b", "Chords"),
            tab("4", "b", "Chords"),
        ))

        assertEquals(listOf("b", "a"), results.map { it.song.songId })
        // counts are in TabType order, not the order the tabs came in
        assertEquals(listOf(TabType.Chords to 2, TabType.Tabs to 1), results[0].typeCounts.toList())
        assertEquals(TabType.Chords, results[0].firstType)
    }

    @Test
    fun typesTheAppCantShowAreLeftOut() {
        val results = SongSearchResult.groupBySong(listOf(
            tab("1", "a", "Guitar Pro"),
            tab("2", "b", "Pro"),
            tab("3", "b", "Ukulele Chords"),
        ))

        assertEquals(listOf("b"), results.map { it.song.songId })
        assertEquals(mapOf(TabType.Ukulele to 1), results.single().typeCounts)
    }

    @Test
    fun theSameTabIsCountedOnce() {
        val results = SongSearchResult.groupBySong(listOf(tab("1", "a", "Chords"), tab("1", "a", "Chords")))

        assertEquals(mapOf(TabType.Chords to 1), results.single().typeCounts)
    }

    @Test
    fun theSearchTypesSettingIgnoresUnknownNames() {
        assertEquals(TabType.DEFAULT_SEARCH_TYPES, Settings.fromPreferences(emptyMap()).searchTabTypes)
        assertEquals(setOf(TabType.Tabs, TabType.Bass), Settings.fromPreferences(mapOf(Preference.SEARCH_TAB_TYPES to "Tabs,Harmonica,Bass")).searchTabTypes)
        assertEquals(TabType.DEFAULT_SEARCH_TYPES, Settings.fromPreferences(mapOf(Preference.SEARCH_TAB_TYPES to "Harmonica")).searchTabTypes)
    }
}
