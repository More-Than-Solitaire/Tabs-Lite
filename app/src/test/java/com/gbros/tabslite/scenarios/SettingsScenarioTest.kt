package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.view.playlists.PlaylistsSortBy
import com.gbros.tabslite.view.songlist.SortBy
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsScenarioTest {
    @get:Rule
    val app = TestApp()

    @Test
    fun aFreshInstallStartsWithTheDefaultSettings() = app.scenario {
        val home = newHome()
        assertEquals(SortBy.DateAdded, home.favorites.sortBy.shown())
        assertEquals(SortBy.Popularity, home.popular.sortBy.shown())
        assertEquals(PlaylistsSortBy.Name, home.playlistsSortBy.shown())
        assertEquals(ThemeSelection.System, home.selectedAppTheme.shown())
        assertEquals(FontStyle.Modern, home.selectedFontStyle.shown())
        assertEquals(PageTurnerMode.Autoscroll, home.selectedPageTurnerMode.shown())

        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        assertEquals(Instrument.Guitar, tab.chordInstrument.shown())
        assertEquals(false, tab.useFlats.shown())
        assertEquals(false, tab.chordsPinned.shown())
    }

    @Test
    fun changedSettingsAreRemembered() = app.scenario {
        newHome().apply {
            chooseTheme(ThemeSelection.ForceDark)
            sortFavorites(SortBy.ArtistName)
        }
        newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
            .chooseInstrument(Instrument.Ukulele)
        settle()

        val home = newHome()
        assertEquals(ThemeSelection.ForceDark, home.selectedAppTheme.shown())
        assertEquals(SortBy.ArtistName, home.favorites.sortBy.shown())
        assertEquals(SortBy.Popularity, home.popular.sortBy.shown())

        // the chord instrument applies to every tab, not just the one it was chosen on
        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead").tabId)
        assertEquals(Instrument.Ukulele, otherTab.chordInstrument.shown())
    }

    @Test
    fun theAutoscrollButtonOpacityAppliesToTabs() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        val advanced = newAdvancedSettings()
        assertEquals(0.5f, advanced.state.shown().autoscrollButtonOpacity)
        assertEquals(0.5f, tab.autoscrollButtonOpacity.shown())

        advanced.setAutoscrollButtonOpacity(0f)
        settle()

        assertEquals(0f, advanced.state.shown().autoscrollButtonOpacity)
        assertEquals(0f, tab.autoscrollButtonOpacity.shown())
    }
}
