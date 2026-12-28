package com.gbros.tabslite.data.filter

import com.gbros.tabslite.data.filter.FilterValue.InPlaylist
import com.gbros.tabslite.data.filter.FilterValue.InTuning
import com.gbros.tabslite.data.filter.FilterValue.OfDifficulty
import com.gbros.tabslite.data.filter.FilterValue.OfKind
import com.gbros.tabslite.data.filter.FilterValue.WithCapo
import com.gbros.tabslite.data.filter.FilterValue.WithTag
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabType
import kotlin.test.Test
import kotlin.test.assertEquals

class SongFilterTest {
    private val wonderwall = song("Wonderwall", "Oasis", difficulty = "novice", capo = 2, content = "[ch]Em[/ch]Today is [ch]G[/ch]gonna be the day")
    private val hurt = song("Hurt", "Johnny Cash", difficulty = "intermediate")
    private val blackbird = song("Blackbird", "The Beatles", type = "Tabs", difficulty = "advanced", tuning = "D G D G B D")
    private val riptide = song("Riptide", "Vance Joy", type = "Chords", instrument = "ukulele", difficulty = "", tuning = "")
    private val songs = listOf(wonderwall, hurt, blackbird, riptide)

    /** Wonderwall and Hurt are in playlist 1, and Hurt in 2 */
    private val playlists = mapOf(1 to setOf("Wonderwall", "Hurt"), 2 to setOf("Hurt"))

    private fun song(
        name: String, artist: String, type: String = "Chords", instrument: String = "", difficulty: String, capo: Int = 0,
        tuning: String = "E A D G B E", content: String = "",
    ) = Tab(tabId = name, songName = name, artistName = artist, type = type, instrument = instrument, difficulty = difficulty, capo = capo, tuning = tuning, content = content)

    /** The names of the songs [filter] leaves */
    private fun left(filter: SongFilter) = songs.filterSongs(filter, playlists) { it }.songs.map { it.songName }

    private fun left(vararg values: FilterValue) = left(SongFilter(picked = values.toSet()))

    /** The values of [group] offered with [filter], and their counts */
    private fun options(group: FilterGroup, filter: SongFilter = SongFilter()) =
        songs.filterSongs(filter, playlists) { it }.options[group]?.associate { it.value to it.count }

    @Test
    fun noFilterLeavesEverySong() {
        assertEquals(songs.map { it.songName }, left(SongFilter()))
        assertEquals(songs.map { it.songName }, left(SongFilter(text = " artist:")))
    }

    @Test
    fun anyPickedValueOfAGroupWillDo() {
        assertEquals(listOf("Wonderwall", "Hurt"), left(OfDifficulty(TabDifficulty.novice), OfDifficulty(TabDifficulty.intermediate)))
        assertEquals(listOf("Blackbird", "Riptide"), left(OfKind(TabType.Tabs), OfKind(TabType.Ukulele)))
    }

    @Test
    fun everyPickedPlaylistMustHaveTheSong() {
        assertEquals(listOf("Wonderwall", "Hurt"), left(InPlaylist(1)))
        assertEquals(listOf("Hurt"), left(InPlaylist(1), InPlaylist(2)))
    }

    @Test
    fun everyGroupAndTheTextMustMatch() {
        assertEquals(listOf("Wonderwall"), left(InPlaylist(1), WithCapo(2)))
        assertEquals(emptyList(), left(OfKind(TabType.Tabs), WithCapo(2)))
        assertEquals(listOf("Hurt"), left(SongFilter("cash", setOf(InPlaylist(1)))))
    }

    @Test
    fun lyricsAreFoundWithoutTheirChords() {
        assertEquals(listOf("Wonderwall"), left(SongFilter("lyrics:\"today is gonna\"")))
        assertEquals(emptyList(), left(SongFilter("lyrics:em")))
    }

    @Test
    fun aNameStoredWithoutItsPunctuationIsStillFound() {
        assertEquals(listOf("Hurt"), left(SongFilter("hurt!")))
    }

    @Test
    fun countsSayHowManySongsAPickWouldLeave() {
        val novice = SongFilter(picked = setOf(OfDifficulty(TabDifficulty.novice)))
        // the other difficulties still count their own songs, as any of them will do
        assertEquals(mapOf<FilterValue, Int>(OfDifficulty(TabDifficulty.novice) to 1, OfDifficulty(TabDifficulty.intermediate) to 1, OfDifficulty(TabDifficulty.advanced) to 1), options(FilterGroup.Difficulty, novice))
        assertEquals(mapOf<FilterValue, Int>(OfKind(TabType.Chords) to 1), options(FilterGroup.Kind, novice))
        assertEquals(mapOf<FilterValue, Int>(InPlaylist(1) to 1, InPlaylist(2) to 1), options(FilterGroup.Playlists, SongFilter(picked = setOf(InPlaylist(2)))))
    }

    @Test
    fun aPickedValueStaysOfferedWhenNoSongHasItNow() {
        assertEquals(0, options(FilterGroup.Capo, SongFilter("hurt", setOf(WithCapo(2))))?.get(WithCapo(2)))
    }

    @Test
    fun aGroupThatCannotNarrowTheListIsLeftOut() {
        val same = listOf(hurt, hurt.copy(tabId = "2")).filterSongs(SongFilter(), emptyMap()) { it }
        assertEquals(emptySet(), same.options.keys)
    }

    @Test
    fun unknownTuningsAndDifficultiesAreNotOffered() {
        assertEquals(mapOf<FilterValue, Int>(InTuning("E A D G B E") to 2, InTuning("D G D G B D") to 1), options(FilterGroup.Tuning))
        assertEquals(3, options(FilterGroup.Difficulty)?.size)
    }

    @Test
    fun everyPickedTagMustBeOnTheSong() {
        val tags = mapOf(1 to setOf("Wonderwall", "Riptide"), 2 to setOf("Riptide"))
        fun tagged(vararg values: FilterValue) = songs.filterSongs(SongFilter(picked = values.toSet()), playlists, tags) { it }
        assertEquals(listOf("Wonderwall", "Riptide"), tagged(WithTag(1)).songs.map { it.songName })
        assertEquals(listOf("Riptide"), tagged(WithTag(1), WithTag(2)).songs.map { it.songName })
        assertEquals(emptyList(), tagged(WithTag(2), InPlaylist(1)).songs)
        assertEquals(mapOf<FilterValue, Int>(WithTag(1) to 1, WithTag(2) to 1), tagged(WithTag(2)).options[FilterGroup.Tags]?.associate { it.value to it.count })
    }
}
