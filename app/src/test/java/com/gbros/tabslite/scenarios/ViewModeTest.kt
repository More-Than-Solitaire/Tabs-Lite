package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.tab.TabViewMode
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Picking how much of a tab is shown, from the tab screen's menu. */
@RunWith(RobolectricTestRunner::class)
class ViewModeTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Tab content with lyrics and chords. */
    private val content = "[Verse]\n[tab]{ch:G}Paper {ch:D}lanterns[/tab]\n[tab]{ch:Em}on the {ch:C}water[/tab]"

    @Test
    fun theViewModeIsUsedForEveryTab() = app.scenario {
        val tab = backend.addTab(songName = "Paper Lanterns", content = content)
        val other = backend.addTab(songName = "Hold the Light", content = content)
        val screen = newTabScreen(tab.tabId)
        assertEquals(TabViewMode.Default, screen.state.shown().viewMode)

        screen.onViewModeChange(TabViewMode.LyricsOnly)
        settle()
        assertEquals(listOf("[Verse]", "Paper lanterns", "on the water"), screen.state.shown().content.map { it.content.text })
        assertEquals(TabViewMode.LyricsOnly, newTabScreen(other.tabId).state.shown().viewMode)
    }

    @Test
    fun hidingTheChordsHidesTheirControlsAndScrollsSlower() = app.scenario {
        val tab = backend.addTab(songName = "Paper Lanterns", content = content)
        val screen = newTabScreen(tab.tabId)
        val usualDelay = screen.state.shown().autoscroll.shownDelayMs!!
        assertTrue(screen.state.shown().showsChords)

        screen.onViewModeChange(TabViewMode.LyricsOnly)
        settle()
        assertFalse(screen.state.shown().showsChords)
        assertTrue(screen.state.shown().autoscroll.shownDelayMs!! > usualDelay)
        // the chords are still there to follow
        assertEquals(listOf("G", "D", "Em", "C"), screen.state.shown().chordSequence.events.map { it.name })
    }

    @Test
    fun aTabWithNothingToShowInTheViewModeIsShownWhole() = app.scenario {
        val tab = backend.addTab(songName = "Solo", content = "[Solo]\n[tab]e|--------3-0----|\nB|-1-0-1---------|[/tab]")
        val screen = newTabScreen(tab.tabId)
        screen.onViewModeChange(TabViewMode.LyricsOnly)
        settle()
        assertEquals(TabViewMode.Default, screen.state.shown().viewMode)
        assertEquals(setOf(TabViewMode.Default), screen.state.shown().availableViewModes)
        assertEquals(2, screen.state.shown().content.count { it.content.text.isNotEmpty() })
    }

    @Test
    fun chordsCantBeFollowedInTheChordMap() = app.scenario {
        signIn("player")
        val tab = backend.addTab(songName = "Paper Lanterns", content = content)
        val screen = newTabScreen(tab.tabId)
        assertTrue(screen.state.shown().autoscroll.canFollowChords)

        screen.onViewModeChange(TabViewMode.ChordMap)
        settle()
        assertFalse(screen.state.shown().autoscroll.canFollowChords)
        assertTrue(screen.state.shown().showsChords)
    }
}
