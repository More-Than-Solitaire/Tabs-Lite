package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.ImmersiveMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.ui.settings.AdvancedSettingsUiState
import com.gbros.tabslite.data.ThemeSelection
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.PlaylistsSortBy
import com.gbros.tabslite.ui.common.SortBy
import com.gbros.tabslite.ui.common.UserMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Settings: their defaults, that changes are remembered and reach every tab, and which need Pro. */
@RunWith(RobolectricTestRunner::class)
class SettingsScenarioTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun aFreshInstallStartsWithTheDefaultSettings() = app.scenario {
        val home = newHome()
        assertEquals(SortBy.DateAdded, home.state.shown().favorites.sortBy)
        assertEquals(SortBy.Popularity, home.state.shown().popular.sortBy)
        assertEquals(PlaylistsSortBy.Name, home.state.shown().playlistsSortBy)
        assertEquals(FontStyle.Modern, home.state.shown().fontStyle)

        val advanced = newAdvancedSettings()
        assertEquals(ThemeSelection.System, advanced.state.shown().appTheme)
        assertEquals(AutoscrollMode.Timed, advanced.state.shown().autoscrollMode)

        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        assertEquals(Instrument.Guitar, tab.state.shown().chords.instrument)
        assertEquals(false, tab.state.shown().chords.useFlats)
        assertEquals(false, tab.state.shown().chords.isPinned(landscape = false))
        assertEquals(true, tab.state.shown().chords.isPinned(landscape = true))
    }

    @Test
    fun changedSettingsAreRemembered() = app.scenario {
        newHome().sortFavorites(SortBy.ArtistName)
        newAdvancedSettings().chooseTheme(ThemeSelection.ForceDark)
        newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
            .onInstrumentSelected(Instrument.Ukulele)
        settle()

        assertEquals(ThemeSelection.ForceDark, newAdvancedSettings().state.shown().appTheme)
        val home = newHome()
        // the iOS app applies the theme from the home state
        assertEquals(ThemeSelection.ForceDark, home.state.shown().appTheme)
        assertEquals(SortBy.ArtistName, home.state.shown().favorites.sortBy)
        assertEquals(SortBy.Popularity, home.state.shown().popular.sortBy)

        // the chord instrument applies to every tab, not just the one it was chosen on
        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead").tabId)
        assertEquals(Instrument.Ukulele, otherTab.state.shown().chords.instrument)
    }

    @Test
    fun smartScrollTurnedOnInAdvancedSettingsAppliesToTabs() = app.scenario {
        signIn("player")
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[tab]{ch:C}Hey there {ch:G}Delilah[/tab]\n[tab]{ch:Am}What's it {ch:F}like[/tab]").tabId)
        val advanced = newAdvancedSettings()
        assertEquals(AutoscrollMode.Timed, tab.state.shown().autoscroll.mode)

        advanced.chooseAutoscrollMode(AutoscrollMode.FollowChords)
        settle()
        assertEquals(AutoscrollMode.FollowChords, advanced.state.shown().autoscrollMode)
        assertEquals(AutoscrollMode.FollowChords, tab.state.shown().autoscroll.mode)
    }

    @Test
    fun importTabSaysWhichFilesItReadsUntilToldNotTo() = app.scenario {
        val home = newHome()
        assertEquals(true, home.state.shown().showImportTabFormats)

        home.dontShowImportTabFormatsAgain()
        settle()

        assertEquals(false, home.state.shown().showImportTabFormats)
        assertEquals(false, newHome().state.shown().showImportTabFormats)
    }

    @Test
    fun theAutoscrollButtonOpacityAppliesToTabs() = app.scenario {
        signInWithPro("pro-user")
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        val advanced = newAdvancedSettings()
        assertEquals(0.5f, advanced.state.shown().autoscrollButtonOpacity)
        assertEquals(0.5f, tab.state.shown().autoscroll.buttonOpacity)

        advanced.setAutoscrollButtonOpacity(0f)
        settle()

        assertEquals(0f, advanced.state.shown().autoscrollButtonOpacity)
        assertEquals(0f, tab.state.shown().autoscroll.buttonOpacity)
    }

    @Test
    fun thePageTurnerModeChosenInAdvancedSettingsAppliesToTabs() = app.scenario {
        signInWithPro("pro-user")
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        val advanced = newAdvancedSettings()
        // with Pro the page turner starts out controlling autoscroll
        assertEquals(PageTurnerMode.Autoscroll, advanced.state.shown().pageTurnerMode)
        assertEquals(PageTurnerMode.Autoscroll, tab.state.shown().pageTurnerMode)

        advanced.setPageTurnerMode(PageTurnerMode.LineDown)
        settle()

        assertEquals(PageTurnerMode.LineDown, advanced.state.shown().pageTurnerMode)
        assertEquals(PageTurnerMode.LineDown, tab.state.shown().pageTurnerMode)
    }

    @Test
    fun theBarsAreHiddenWhileAutoscrollingWithoutPro() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        val advanced = newAdvancedSettings()
        assertEquals(ImmersiveMode.WhileAutoscrolling, advanced.state.shown().immersiveMode)
        assertEquals(false, tab.state.shown().hidesSystemBars)

        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(true, tab.state.shown().hidesSystemBars)
        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(false, tab.state.shown().hidesSystemBars)

        // turning it off is free too
        advanced.setImmersiveMode(ImmersiveMode.Off)
        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(false, tab.state.shown().autoscroll.paused)
        assertEquals(false, tab.state.shown().hidesSystemBars)
    }

    @Test
    fun withProTheBarsCanAlwaysBeHiddenOnEveryTab() = app.scenario {
        signInWithPro("pro-user")
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        newAdvancedSettings().setImmersiveMode(ImmersiveMode.Always)
        settle()
        assertEquals(true, tab.state.shown().autoscroll.paused)
        assertEquals(true, tab.state.shown().hidesSystemBars)
        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead").tabId)
        assertEquals(true, otherTab.state.shown().hidesSystemBars)
    }

    @Test
    fun anEditionWithoutProDoesntOfferToAlwaysHideTheBars() {
        assertEquals(listOf(ImmersiveMode.Off, ImmersiveMode.WhileAutoscrolling), AdvancedSettingsUiState(proAvailable = false).immersiveModes)
        assertEquals(ImmersiveMode.entries.toList(), AdvancedSettingsUiState(proAvailable = true).immersiveModes)
    }

    @Test
    fun theAutoscrollButtonOpacityAndAlwaysHidingTheBarsNeedPro() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        val advanced = newAdvancedSettings()
        assertEquals(false, advanced.state.shown().isPlus)

        // without Pro changing them does nothing
        advanced.setAutoscrollButtonOpacity(0f)
        advanced.setImmersiveMode(ImmersiveMode.Always)
        settle()
        assertEquals(0.5f, advanced.state.shown().autoscrollButtonOpacity)
        assertEquals(ImmersiveMode.WhileAutoscrolling, advanced.state.shown().immersiveMode)
        assertEquals(0.5f, tab.state.shown().autoscroll.buttonOpacity)
        assertEquals(ImmersiveMode.WhileAutoscrolling, tab.state.shown().immersiveMode)

        // chosen with Pro, then the subscription ends: the tab is back to the defaults
        signInWithPro("pro-user")
        advanced.setAutoscrollButtonOpacity(0f)
        advanced.setImmersiveMode(ImmersiveMode.Always)
        settle()
        assertEquals(0f, tab.state.shown().autoscroll.buttonOpacity)
        assertEquals(ImmersiveMode.Always, tab.state.shown().immersiveMode)
        losePro()
        assertEquals(0.5f, advanced.state.shown().autoscrollButtonOpacity)
        assertEquals(ImmersiveMode.WhileAutoscrolling, advanced.state.shown().immersiveMode)
        assertEquals(0.5f, tab.state.shown().autoscroll.buttonOpacity)
        assertEquals(ImmersiveMode.WhileAutoscrolling, tab.state.shown().immersiveMode)

        // and they're back with Pro
        signInWithPro("pro-user")
        assertEquals(0f, tab.state.shown().autoscroll.buttonOpacity)
        assertEquals(ImmersiveMode.Always, tab.state.shown().immersiveMode)
    }

    @Test
    fun autoscrollPausesWhenTheUserLeavesTheApp() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(false, tab.state.shown().autoscroll.paused)

        tab.leaveApp()
        settle()
        assertEquals(true, tab.state.shown().autoscroll.paused)

        // coming back leaves it paused until the user starts it again
        tab.onAutoscrollButtonClick()
        settle()
        assertEquals(false, tab.state.shown().autoscroll.paused)
    }

    @Test
    fun aPageTurnerPressWithoutProSaysItNeedsPro() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        val advanced = newAdvancedSettings()
        // on by default, but a press only says it's a Pro feature
        assertEquals(PageTurnerMode.Autoscroll, advanced.state.shown().pageTurnerMode)
        assertEquals(PageTurnerMode.Off, tab.state.shown().pageTurnerMode)
        tab.pressPageTurnerWithoutPro()
        settle()
        assertEquals(Message.PageTurnerProNeeded, tab.state.shown().userMessage?.message)
        assertEquals(true, tab.state.shown().autoscroll.paused)
        tab.onUserMessageShown()

        // the modes that need Pro can't be chosen, but it can be turned off and on again
        advanced.setPageTurnerMode(PageTurnerMode.LineDown)
        settle()
        assertEquals(PageTurnerMode.Autoscroll, advanced.state.shown().pageTurnerMode)
        tab.pressPageTurnerWithoutPro()
        settle()
        tab.onUserMessageAction(UserMessage.Action.TurnOffPageTurner)
        tab.onUserMessageShown()
        settle()
        assertEquals(PageTurnerMode.Off, advanced.state.shown().pageTurnerMode)
        assertEquals(false, tab.state.shown().pageTurnerNeedsPro)
        advanced.setPageTurnerMode(PageTurnerMode.Autoscroll)
        settle()
        assertEquals(true, tab.state.shown().pageTurnerNeedsPro)
    }

    @Test
    fun thePageTurnerModeIsKeptWhenProEnds() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        val advanced = newAdvancedSettings()
        signInWithPro("pro-user")
        advanced.setPageTurnerMode(PageTurnerMode.LineDown)
        settle()
        assertEquals(PageTurnerMode.LineDown, tab.state.shown().pageTurnerMode)
        assertEquals(false, tab.state.shown().pageTurnerNeedsPro)

        losePro()
        assertEquals(PageTurnerMode.LineDown, advanced.state.shown().pageTurnerMode)
        assertEquals(PageTurnerMode.Off, tab.state.shown().pageTurnerMode)
        assertEquals(true, tab.state.shown().pageTurnerNeedsPro)
    }

    @Test
    fun theWidthOfThePinnedChordsAppliesToEveryTab() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        assertEquals(null, tab.state.shown().chords.pinnedColumns)
        tab.onPinnedChordColumnsChange(columns = 3)
        settle()

        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead").tabId)
        assertEquals(3, otherTab.state.shown().chords.pinnedColumns)
    }

    @Test
    fun songsAreInOneColumnUntilChosenThenInAsManyInEveryTab() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        assertEquals(SongColumns.One, tab.state.shown().songColumns)
        tab.onSongColumnsChange(SongColumns.Auto)
        settle()

        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead").tabId)
        assertEquals(SongColumns.Auto, otherTab.state.shown().songColumns)
    }

    @Test
    fun compactSpacingAppliesToEveryTabAndSlowsAutoscrollForTheShorterSong() = app.scenario {
        val content = "[tab]{ch:G}Paper boats[/tab]\n\n[tab]{ch:D}on the gutter line[/tab]"
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = content).tabId)
        settle()
        assertEquals(false, tab.state.shown().compactSpacing)
        assertEquals(1f, tab.state.shown().autoscroll.heightRatio)
        tab.onCompactSpacingChange(true)
        settle()

        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead", content = content).tabId)
        settle()
        assertEquals(true, otherTab.state.shown().compactSpacing)
        assertTrue(otherTab.state.shown().autoscroll.heightRatio < 1f)
    }

    @Test
    fun theHeightOfThePortraitPinnedChordsAppliesToEveryTabButNotTheirWidth() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        assertEquals(null, tab.state.shown().chords.pinnedRows)
        tab.onPinnedChordRowsChange(rows = 2)
        settle()

        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead").tabId)
        assertEquals(2, otherTab.state.shown().chords.pinnedRows)
        assertEquals(null, otherTab.state.shown().chords.pinnedColumns)
    }

    @Test
    fun portraitAndLandscapeRememberPinnedChordsApart() = app.scenario {
        val tab = newTabScreen(backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId)
        tab.onChordsPinnedToggled(pinChords = false, landscape = true)
        settle()
        assertEquals(false, tab.state.shown().chords.isPinned(landscape = true))
        assertEquals(false, tab.state.shown().chords.isPinned(landscape = false))

        tab.onChordsPinnedToggled(pinChords = true, landscape = false)
        settle()
        val otherTab = newTabScreen(backend.addTab(songName = "Creep", artistName = "Radiohead").tabId)
        assertEquals(true, otherTab.state.shown().chords.isPinned(landscape = false))
        assertEquals(false, otherTab.state.shown().chords.isPinned(landscape = true))
    }
}
