package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Filtering search results and a song's versions by tab type (chords, tabs, bass, ...). */
@RunWith(RobolectricTestRunner::class)
class SearchByTypeTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun searchShowsOnlyChordsUntilTheUserPicksOtherTypes() = app.scenario {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Chords")
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Tabs")
        backend.addTab(songName = "Wonderwall", artistName = "Paul Anka", type = "Tabs")

        val search = newSearch("Wonderwall")

        assertEquals(setOf(TabType.Chords), search.state.shown().selectedTypes)
        val results = search.state.shown().results
        assertEquals(listOf("Oasis"), results.map { it.song.artistName })
        assertEquals(mapOf(TabType.Chords to 1), results.single().typeCounts)
    }

    @Test
    fun pickingAnotherTypeAddsItsVersions() = app.scenario {
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Chords")
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Chords", version = 2)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Tabs")
        backend.addTab(songName = "Wonderwall", artistName = "Paul Anka", type = "Tabs")

        val search = newSearch("Wonderwall")
        search.tapTypeChip(TabType.Tabs)

        assertEquals(setOf(TabType.Chords, TabType.Tabs), search.state.shown().selectedTypes)
        val results = search.state.shown().results
        assertEquals(listOf("Oasis", "Paul Anka"), results.map { it.song.artistName })
        assertEquals(mapOf(TabType.Chords to 2, TabType.Tabs to 1), results[0].typeCounts)
        assertEquals(mapOf(TabType.Tabs to 1), results[1].typeCounts)
    }

    @Test
    fun leavingOutChordsShowsOnlyTheOtherTypes() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", type = "Chords")
        backend.addTab(songName = "Creep", artistName = "Radiohead", type = "Bass Tabs")

        val search = newSearch("Creep")
        search.tapTypeChip(TabType.Bass)
        search.tapTypeChip(TabType.Chords)

        assertEquals(mapOf(TabType.Bass to 1), search.state.shown().results.single().typeCounts)
    }

    @Test
    fun theLastTypeCantBeLeftOut() = app.scenario {
        backend.addTab(songName = "Creep", artistName = "Radiohead", type = "Chords")

        val search = newSearch("Creep")
        search.tapTypeChip(TabType.Chords)

        assertEquals(setOf(TabType.Chords), search.state.shown().selectedTypes)
        assertEquals(1, search.state.shown().results.size)
    }

    @Test
    fun thePickedTypesAreRememberedForTheNextSearch() = app.scenario {
        newSearch("anything").apply {
            tapTypeChip(TabType.Ukulele)
            tapTypeChip(TabType.Chords)
        }

        assertEquals(setOf(TabType.Ukulele), newSearch("something else").state.shown().selectedTypes)
    }

    @Test
    fun aSongWithOnlyTabsIsFoundBySearchingAllTypes() = app.scenario {
        backend.addTab(songName = "Frankenstein", artistName = "The Edgar Winter Group", type = "Tabs")

        val search = newSearch("Frankenstein")
        assertEquals(emptyList<String>(), search.state.shown().results.map { it.song.artistName })
        assertEquals(true, search.state.shown().canSearchAllTypes)

        search.searchAllTypes()

        assertEquals(listOf("The Edgar Winter Group"), search.state.shown().results.map { it.song.artistName })
        assertEquals(TabType.entries.toSet(), search.state.shown().selectedTypes)
        assertEquals(false, search.state.shown().canSearchAllTypes)
        // it was for that search only
        assertEquals(setOf(TabType.Chords), newSearch("something else").state.shown().selectedTypes)
    }

    @Test
    fun aSongsVersionsAreShownOneTypeAtATime() = app.scenario {
        val chords = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Chords", votes = 5)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Chords", version = 2, votes = 9)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Tabs", version = 1)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Guitar Pro", version = 1)

        val versions = newSongVersions(chords.songId)
        var state = versions.state.shown()

        assertEquals(mapOf(TabType.Chords to 2, TabType.Tabs to 1), state.typeCounts)
        assertEquals(TabType.Chords, state.selectedType)
        assertEquals(listOf(2, 1), state.versions.map { it.version })

        versions.chooseType(TabType.Tabs)
        state = versions.state.shown()
        assertEquals(TabType.Tabs, state.selectedType)
        assertEquals(listOf("Tabs"), state.versions.map { it.type })
    }

    @Test
    fun aSongOpenedFromSearchShowsTheTypeItWasFoundAs() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Paul Anka", type = "Tabs")
        backend.addTab(songName = "Wonderwall", artistName = "Paul Anka", type = "Chords")

        assertEquals(TabType.Tabs, newSongVersions(tab.songId, TabType.Tabs).state.shown().selectedType)
    }

    @Test
    fun aSongWithoutVersionsOfTheRequestedTypeShowsItsFirstType() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Paul Anka", type = "Tabs")

        assertEquals(TabType.Tabs, newSongVersions(tab.songId, TabType.Chords).state.shown().selectedType)
    }

    @Test
    fun aUkuleleTabIsLabeledUkuleleButShowsChordsForTheUsersInstrument() = app.scenario {
        val ukulele = backend.addTab(songName = "Riptide", artistName = "Vance Joy", type = "Chords", instrument = "ukulele")
        val oldShape = backend.addTab(songName = "Riptide", artistName = "Vance Joy", type = "Ukulele Chords", version = 2)

        val screen = newTabScreen(ukulele.tabId)
        assertEquals(TabType.Ukulele, screen.state.shown().tab?.tabType)
        assertEquals(Instrument.Guitar, screen.state.shown().chords.instrument)
        assertEquals(Instrument.Guitar, newTabScreen(oldShape.tabId).state.shown().chords.instrument)

        // the instrument the user picks applies to every tab, whatever it's written for
        newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead").tabId).onInstrumentSelected(Instrument.Banjo)
        settle()
        assertEquals(Instrument.Banjo, newTabScreen(ukulele.tabId).state.shown().chords.instrument)
    }

    @Test
    fun oldAndNewShapedTabsOfOneKindAreGroupedTogether() = app.scenario {
        val old = backend.addTab(songName = "Riptide", artistName = "Vance Joy", type = "Ukulele Chords", version = 1)
        backend.addTab(songName = "Riptide", artistName = "Vance Joy", type = "Chords", instrument = "ukulele", version = 2)
        backend.addTab(songName = "Riptide", artistName = "Vance Joy", type = "Tabs", instrument = "bass", version = 1)
        backend.addTab(songName = "Riptide", artistName = "Vance Joy", type = "Chords", instrument = "guitar", version = 1)

        val state = newSongVersions(old.songId, TabType.Ukulele).state.shown()

        assertEquals(mapOf(TabType.Chords to 1, TabType.Ukulele to 2, TabType.Bass to 1), state.typeCounts)
        assertEquals(listOf(2, 1), state.versions.map { it.version }.sortedDescending())
    }

    @Test
    fun aTabsVersionPickerListsVersionsOfItsTypeFirst() = app.scenario {
        val chords = backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Chords", version = 1)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Chords", version = 2)
        backend.addTab(songName = "Wonderwall", artistName = "Oasis", type = "Bass Tabs", version = 1)
        newSongVersions(chords.songId).state.shown()  // stores every version

        assertEquals(listOf(TabType.Chords, TabType.Chords, TabType.Bass), newTabScreen(chords.tabId).state.shown().versionGroups.flatMap { it.versions }.map { it.tabType })
    }

    @Test
    fun tabsWithoutChordsDontShowTheChordTools() = app.scenario {
        val bass = backend.addTab(songName = "Seven Nation Army", artistName = "The White Stripes", type = "Bass Tabs", content = "[tab]G|-----7-7-10-7-5-3-2-|[/tab]")
        val chords = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n{ch:G}Some lyrics")

        assertEquals(false, newTabScreen(bass.tabId).state.shown().hasChords)
        assertEquals(true, newTabScreen(chords.tabId).state.shown().hasChords)
    }
}
