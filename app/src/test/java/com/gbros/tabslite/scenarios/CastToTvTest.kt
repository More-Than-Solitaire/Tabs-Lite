package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.ui.tab.SignInReason
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastDevice
import com.gbros.tabslite.data.cast.CastDeviceKind
import com.gbros.tabslite.data.cast.CastProtocol
import com.gbros.tabslite.data.cast.CastUiState
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestTabScreen
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.tab.phoneMayHaveTab
import com.gbros.tabslite.ui.tab.toCastState
import com.gbros.tabslite.ui.cast.CastBarUiState
import com.gbros.tabslite.ui.cast.CastCodeError
import com.gbros.tabslite.utilities.UsageMetrics.TabSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Casting a tab to a TV: the phone as a remote, the cast bar, and the tab screen on the TV. */
@RunWith(RobolectricTestRunner::class)
class CastToTvTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Connects to the fake TV and lets the app settle. */
    private fun TestApp.connectToTv() {
        runBlocking { cast.connect("tv-1") }
        settle()
    }

    /** The TV sends [message] to the phone. */
    private fun TestApp.tvSays(message: CastTvMessage) {
        runBlocking { castTransport.tvSends(message) }
        settle()
    }

    /** The TV answers before the phone stops waiting to hear what it shows. */
    private fun TestApp.tvSaysBeforeSettling(message: CastTvMessage) {
        dispatcher.scheduler.advanceTimeBy(100)
        tvSays(message)
    }

    @Test
    fun theCastButtonIsForProOnly() = app.scenario {
        val tab = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signIn("free-user")
        assertFalse(newTabScreen(tab).state.shown().cast.available)

        signInWithPro("pro-user")
        assertTrue(newTabScreen(tab).state.shown().cast.available)
    }

    @Test
    fun anEditionWithoutCastingHasNoButton() {
        val foss = TestApp(Edition.FOSS)
        // the foss edition has no accounts, so no Pro either; the transport is what hides it
        assertFalse(foss.cast.available)
    }

    @Test
    fun connectingShowsTheTabOnTheTvAndTurnsTheScreenIntoARemote() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        assertNull(tab.state.shown().cast.remote)

        connectToTv()

        // asked to open the tab, until the TV says it has
        val open = castTransport.commands.filterIsInstance<CastCommand.OpenTab>().first()
        assertEquals(tabId, open.tabId)
        assertEquals(0, open.transpose)
        assertEquals("Living room TV", tab.state.shown().cast.remote?.tvName)
        assertNull(tab.state.shown().cast.remote?.tv)

        tvSays(CastTvMessage.State(tabId = tabId, title = "Creep", progress = 0.25f, transpose = 0))
        assertEquals(0.25f, tab.state.shown().cast.remote?.tv?.progress)
    }

    @Test
    fun theRemoteOpensWhileTheTvAppIsStillOpening() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        castTransport.holdNextConnect = true
        connectToTv()

        // right after picking the TV, before its app has opened
        val remote = tab.state.shown().cast.remote
        assertEquals("Living room TV", remote?.tvName)
        assertTrue(remote?.connecting == true)
        assertFalse(remote?.ready == true)
        // nothing can reach the TV before its app has opened
        assertEquals(emptyList<CastCommand>(), castTransport.commands)

        castTransport.tvAppOpens()
        settle()
        assertFalse(tab.state.shown().cast.remote?.connecting == true)
        assertEquals(tabId, castTransport.commands.filterIsInstance<CastCommand.OpenTab>().first().tabId)
    }

    @Test
    fun theRemoteSendsWhatYouDoToTheTv() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, transpose = 11, fontSizeSp = 20f))
        castTransport.sent.clear()

        tab.onCastTranspose(1)
        tab.onCastAutoscroll(true)
        tab.onCastScrollPage(forward = true)
        settle()

        // the TV's own transposition is the one that's changed, wrapping around the octave
        assertEquals(
            listOf(CastCommand.Transpose(0), CastCommand.Autoscroll(running = true), CastCommand.ScrollBy(pages = 0.45f)),
            castTransport.commands,
        )
    }

    @Test
    fun scrollingThePhonesTabMovesTheTvToTheSameLines() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId))
        castTransport.sent.clear()

        tab.remoteScrolledTo(position = 3.5f, percent = 0.4f)
        settle()

        assertEquals(listOf<CastCommand>(CastCommand.SeekTo(0.4f, position = 3.5f)), castTransport.commands)
    }

    @Test
    fun whileCastingTheAutoscrollButtonRunsTheTvs() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, autoscroll = false))
        castTransport.sent.clear()

        tab.onAutoscrollButtonClick()
        settle()

        assertEquals(listOf<CastCommand>(CastCommand.Autoscroll(running = true)), castTransport.commands)
        // the phone follows the TV, rather than scrolling by itself
        assertTrue(tab.state.shown().autoscroll.paused)
    }

    @Test
    fun theChordsOnTheRemoteAreTheOnesTheTvShows() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you {ch:B}were here").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        tab.onInstrumentSelected(Instrument.Piano)
        fun chordsShown() = tab.state.shown().chords.pinnedPianoChords.map { it.chordId }
        assertEquals(listOf("G", "B"), chordsShown())
        connectToTv()

        // transposed on the TV, and spelled with flats there
        tvSays(CastTvMessage.State(tabId = tabId, transpose = 1, useFlats = true, chords = listOf("Ab", "C")))
        assertEquals(listOf("Ab", "C"), chordsShown())

        // back on the phone, its own again
        castTransport.tvDisconnects()
        settle()
        assertEquals(listOf("G", "B"), chordsShown())
    }

    @Test
    fun theTvTellsThePhoneItsChords() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When {ch:B}you {ch:G}were").tabId
        val onTv = newTabScreen(tabId, from = TabSource.REMOTE)
        onTv.phoneSends(CastCommand.Transpose(1))
        onTv.phoneSends(CastCommand.UseFlats(true))
        settle()

        val said = onTv.state.shown().toCastState(progress = 0f)
        assertEquals(listOf("Ab", "C"), said.chords)
        assertEquals(true, said.useFlats)

        onTv.phoneSends(CastCommand.UseFlats(false))
        settle()
        assertEquals(listOf("G#", "C"), onTv.state.shown().toCastState(progress = 0f).chords)
    }

    @Test
    fun flatsChangedOnThePhoneChangeOnTheTv() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, useFlats = false))
        castTransport.sent.clear()

        tab.setUseFlats(true)
        settle()

        assertEquals(listOf<CastCommand>(CastCommand.UseFlats(true)), castTransport.commands)
    }

    @Test
    fun theNextTabKeepsWhatWasChangedOnTheRemote() = app.scenario {
        val first = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        val second = backend.addTab(songName = "Wonderwall", content = "{ch:Em7}Today").tabId
        signInWithPro("pro-user")
        val behind = newTabScreen(first)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = first, simplify = true, useFlats = true))
        castTransport.sent.clear()

        behind.leaveApp()
        newTabScreen(second)
        settle()

        val open = castTransport.commands.filterIsInstance<CastCommand.OpenTab>().first()
        assertEquals(second, open.tabId)
        assertTrue(open.simplify)
        assertEquals(true, open.useFlats)
    }

    @Test
    fun stoppingGivesTheTabBackToThePhone() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId))

        tab.onCastStop()
        settle()

        assertEquals(CastCommand.Stop, castTransport.commands.last())
        assertTrue(castTransport.tvAppStopped)
        assertNull(tab.state.shown().cast.remote)
    }

    /** The IDs of the tabs the phone has asked the TV to open, in order. */
    private fun TestApp.openedOnTv() = castTransport.commands.filterIsInstance<CastCommand.OpenTab>().map { it.tabId }

    @Test
    fun onlyTheTabInFrontIsOpenedOnTheTv() = app.scenario {
        val first = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        val second = backend.addTab(songName = "Wonderwall", content = "{ch:Em}Today").tabId
        signInWithPro("pro-user")
        val behind = newTabScreen(first)
        behind.leaveApp()
        newTabScreen(second)

        connectToTv()

        assertEquals(setOf(second), openedOnTv().toSet())
    }

    @Test
    fun goingBackToATabOpensItOnTheTvAgain() = app.scenario {
        val first = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        val second = backend.addTab(songName = "Wonderwall", content = "{ch:Em}Today").tabId
        signInWithPro("pro-user")
        connectToTv()
        val behind = newTabScreen(first)
        tvSays(CastTvMessage.State(tabId = first))
        behind.leaveApp()
        val front = newTabScreen(second)
        tvSays(CastTvMessage.State(tabId = second))
        castTransport.sent.clear()

        close(front)
        behind.comeToFront()
        settle()

        assertEquals(first, openedOnTv().first())
    }

    @Test
    fun aLinkThatComesBackFollowsTheTvInsteadOfResettingIt() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, transpose = 3))
        castTransport.sent.clear()

        castTransport.linkDrops()
        settle()
        assertEquals(true, tab.state.shown().cast.remote?.reconnecting)

        castTransport.linkReturns()
        tvSaysBeforeSettling(CastTvMessage.State(tabId = tabId, transpose = 3))

        assertEquals(emptyList<String>(), openedOnTv())
        assertEquals(3, tab.state.shown().cast.remote?.tv?.transpose)
    }

    @Test
    fun aTabPickedOnTheTvStaysWhenYouComeBackToThePhone() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId))
        tvSays(CastTvMessage.State(tabId = "picked-on-tv"))
        castTransport.sent.clear()

        tab.leaveApp()
        settle()
        tab.comeToFront()
        settle()

        assertEquals(emptyList<String>(), openedOnTv())
    }

    @Test
    fun aTvThatDoesntOpenTheTabSaysSoAndCanBeAskedAgain() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        dispatcher.scheduler.advanceTimeBy(60_000)
        settle()
        assertEquals(Message.CastTabNotShown, tab.state.shown().cast.remote?.problem)
        castTransport.sent.clear()

        tab.onCastRetry()
        dispatcher.scheduler.advanceTimeBy(2_000)
        assertEquals(tabId, openedOnTv().first())
        tvSays(CastTvMessage.State(tabId = tabId))
        assertNull(tab.state.shown().cast.remote?.problem)
    }

    /** Casts [tabId], which the TV opens at once. */
    private fun TestApp.castShowing(tabId: String) {
        runBlocking { cast.connect("tv-1") }
        tvSaysBeforeSettling(CastTvMessage.State(tabId = tabId))
        castTransport.sent.clear()
    }

    @Test
    fun closingTheTabOnTheTvGivesItBackToThePhone() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        castShowing(tabId)

        tvSays(CastTvMessage.State())

        assertNull(tab.state.shown().cast.remote)
        assertEquals("Creep", tab.state.shown().tab?.songName)
        // whoever closed it may still be using Tabs Lite on the TV
        assertEquals(emptyList<CastCommand>(), castTransport.commands)
        assertFalse(castTransport.tvAppStopped)

        // casting again shows it there again
        connectToTv()
        assertEquals(tabId, openedOnTv().first())
    }

    @Test
    fun aTabClosedOnTheTvWhileTheLinkWasDownIsntOpenedAgain() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        castShowing(tabId)
        castTransport.linkDrops()
        settle()

        castTransport.linkReturns()
        tvSaysBeforeSettling(CastTvMessage.State())

        assertNull(tab.state.shown().cast.remote)
        assertEquals(emptyList<String>(), openedOnTv())
    }

    @Test
    fun theKeySetOnTheRemoteIsSavedWithThePlaylistEntry() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        newHome().createPlaylist("Gig")
        newTabScreen(tabId).apply {
            onFavoriteButtonClick()
            settle()
            addToPlaylist(newHome().state.shown().playlists.single())
            settle()
            close(this)
        }
        val gig = newHome().state.shown().playlists.single().playlistId
        val entryId = newPlaylistScreen(gig).state.shown().songs.single().entry.entryId
        val tab = newPlaylistEntryScreen(entryId)
        castShowing(tabId)

        tab.onCastTranspose(1)
        settle()
        close(tab)

        assertEquals(listOf<CastCommand>(CastCommand.Transpose(1)), castTransport.commands)
        castTransport.tvDisconnects()
        assertEquals(1, newPlaylistEntryScreen(entryId).state.shown().transpose)
        assertEquals(0, newTabScreen(tabId).state.shown().transpose)
    }

    @Test
    fun quickTapsOnTheKeyAddUp() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        castShowing(tabId)
        tab.onCastTranspose(1)
        tab.onCastTranspose(1)
        settle()
        assertEquals(listOf<CastCommand>(CastCommand.Transpose(1), CastCommand.Transpose(2)), castTransport.commands)

        // the TV has it, and somebody then changes it there
        tvSays(CastTvMessage.State(tabId = tabId, transpose = 2))
        tvSays(CastTvMessage.State(tabId = tabId, transpose = 7))
        tab.onCastTranspose(1)
        settle()
        assertEquals(CastCommand.Transpose(8), castTransport.commands.last())
    }

    @Test
    fun theKeyOfAnotherTabPickedOnTheTvIsntSavedHere() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        castShowing(tabId)
        tvSays(CastTvMessage.State(tabId = "picked-on-tv", transpose = 4))

        tab.onCastTranspose(1)
        settle()

        assertEquals(listOf<CastCommand>(CastCommand.Transpose(5)), castTransport.commands)
        assertEquals(0, tab.state.shown().transpose)
    }

    @Test
    fun aPauseRightAfterAPlayFromThePhonePausesTheTv() = app.scenario {
        val onTv = newTabScreen(backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId, from = TabSource.REMOTE)
        onTv.state.shown()

        // both arrive before the TV's screen has shown either
        onTv.phoneSends(CastCommand.Autoscroll(running = true))
        onTv.phoneSends(CastCommand.Autoscroll(running = false))
        assertTrue(onTv.state.shown().autoscroll.paused)
        onTv.phoneSends(CastCommand.Autoscroll(running = true))
        onTv.phoneSends(CastCommand.Autoscroll(running = true))
        assertFalse(onTv.state.shown().autoscroll.paused)
    }

    @Test
    fun aPhoneDoesntChangeTheKeyInTheTvsFavorites() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        newTabScreen(tabId).apply {
            onFavoriteButtonClick()
            settle()
            onTransposeUpClick()
            settle()
            close(this)
        }
        val onTv = newTabScreen(tabId, from = TabSource.REMOTE)
        onTv.phoneSends(CastCommand.Transpose(5))
        settle()
        assertEquals(5, onTv.state.shown().transpose)
        onTv.onTransposeUpClick()
        settle()
        assertEquals(6, onTv.state.shown().transpose)
        close(onTv)

        // also if the tab was already open on the TV
        val opened = newTabScreen(tabId)
        assertEquals(1, opened.state.shown().transpose)
        opened.phoneSends(CastCommand.Transpose(5))
        settle()
        close(opened)
        assertEquals(1, newTabScreen(tabId).state.shown().transpose)
    }

    @Test
    fun thePhonesSimplifyLevelIsSent() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        tab.onSimplifyLevelChange(0)
        connectToTv()
        val open = castTransport.commands.filterIsInstance<CastCommand.OpenTab>().first()
        assertTrue(open.simplify)
        assertEquals(0, open.simplifyLevel)
    }

    @Test
    fun theRemotePicksHowFarTheTvSimplifies() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        castTransport.sent.clear()

        tab.onCastSimplifyLevel(1)
        tab.onCastSimplifyLevel(ChordProfile.ORIGINAL_LEVEL)
        settle()
        assertEquals(listOf(CastCommand.Simplify(true, level = 1), CastCommand.Simplify(false)), castTransport.commands)
    }

    @Test
    fun theTvSaysHowFarItSimplifies() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:Gm7}When {ch:B}you").tabId
        val onTv = newTabScreen(tabId, from = TabSource.REMOTE)
        onTv.phoneSends(CastCommand.Simplify(true, level = 1))
        settle()
        assertEquals(1, onTv.state.shown().toCastState(0f).simplifyLevel)
        onTv.phoneSends(CastCommand.Simplify(false))
        settle()
        assertNull(onTv.state.shown().toCastState(0f).simplifyLevel)
    }

    @Test
    fun aPhoneSimplifiesTheTabOnTheTvButNotTheTvsSetting() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:Gm7}When {ch:B}you").tabId
        val own = newTabScreen(tabId)
        own.onSimplifyLevelChange(1)
        settle()
        close(own)
        val onTv = newTabScreen(tabId, from = TabSource.REMOTE)
        fun chordsShown() = onTv.state.shown().chordNames

        onTv.phoneSends(CastCommand.Simplify(false))
        settle()
        assertEquals(listOf("Gm7", "B"), chordsShown())
        assertFalse(onTv.state.shown().chords.simplify.active)

        onTv.phoneSends(CastCommand.Simplify(true, level = 0))
        settle()
        assertEquals(listOf("G", "B"), chordsShown())
        assertEquals(1, newTabScreen(tabId).state.shown().chords.simplify.level)

        // until it's changed on the TV itself
        onTv.onSimplifyLevelChange(1)
        settle()
        assertEquals(listOf("Gm", "B"), chordsShown())
    }

    @Test
    fun aTvWithoutTheAppSaysSoAtOnceAndIsntAskedAgain() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        runBlocking { cast.connect("tv-1") }
        dispatcher.scheduler.advanceTimeBy(1_500)
        assertEquals(listOf(tabId), openedOnTv())

        tvSays(CastTvMessage.NotInstalled)

        val remote = tab.state.shown().cast.remote
        assertEquals(Message.CastAppMissing, remote?.problem)
        assertEquals(false, remote?.canRetry)
        assertEquals(listOf(tabId), openedOnTv())
    }

    @Test
    fun theBarShowsWhatsOnTheTvAwayFromTheRemote() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val bar = viewModels.castBar()
        assertFalse(bar.state.shown().visible)
        val tab = newTabScreen(tabId)
        castShowing(tabId)
        tvSays(CastTvMessage.State(tabId = tabId, title = "Creep"))
        assertFalse(bar.state.shown().visible)

        close(tab)
        assertEquals(CastBarUiState(visible = true, tvName = "Living room TV", title = "Creep", tabId = tabId), bar.state.shown())

        // somebody picks another tab there
        tvSays(CastTvMessage.State(tabId = "picked-on-tv", title = "Yesterday"))
        assertEquals("picked-on-tv", bar.state.shown().tabId)

        castTransport.linkDrops()
        assertTrue(bar.state.shown().reconnecting)
        castTransport.tvDisconnects()
        assertFalse(bar.state.shown().visible)
    }

    @Test
    fun theBarSaysItsConnectingAwayFromTheRemote() = app.scenario {
        signInWithPro("pro-user")
        val bar = viewModels.castBar()
        castTransport.holdNextConnect = true
        connectToTv()
        assertEquals(CastBarUiState(visible = true, tvName = "Living room TV", connecting = true), bar.state.shown())

        castTransport.tvAppOpens()
        settle()
        assertFalse(bar.state.shown().connecting)
    }

    @Test
    fun theBarGoesBackToThePlaylistTheTabWasOpenedFrom() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        newHome().createPlaylist("Gig")
        newTabScreen(tabId).apply {
            addToPlaylist(newHome().state.shown().playlists.single())
            settle()
            close(this)
        }
        val gig = newHome().state.shown().playlists.single().playlistId
        val entryId = newPlaylistScreen(gig).state.shown().songs.single().entry.entryId
        val tab = newPlaylistEntryScreen(entryId)
        castShowing(tabId)
        close(tab)

        val bar = viewModels.castBar()
        assertEquals(entryId, bar.state.shown().entryId)
        // not for a tab that isn't the one this phone asked for
        tvSays(CastTvMessage.State(tabId = "picked-on-tv"))
        assertNull(bar.state.shown().entryId)
    }

    @Test
    fun aTabRemovedFromItsPlaylistIsCastWithoutItsEntry() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        newHome().createPlaylist("Gig")
        newTabScreen(tabId).apply {
            addToPlaylist(newHome().state.shown().playlists.single())
            settle()
            close(this)
        }
        val gig = newHome().state.shown().playlists.single().playlistId
        val entryId = newPlaylistScreen(gig).state.shown().songs.single().entry.entryId
        val tab = newPlaylistEntryScreen(entryId)
        newPlaylistScreen(gig).apply {
            state.shown()
            remove(0)
        }
        settle()

        castShowing(tabId)
        close(tab)

        // the bar opens the tab itself, since the entry is gone
        val bar = viewModels.castBar()
        assertEquals(tabId, bar.state.shown().tabId)
        assertNull(bar.state.shown().entryId)
    }

    @Test
    fun aFailedConnectionShowsAMessage() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        castTransport.failNextConnectWith = "timeout"
        connectToTv()
        assertEquals(Message.CastFailed, tab.state.shown().userMessage?.message)
        assertNull(tab.state.shown().cast.remote)
    }

    @Test
    fun theTvGetsATabItCantLoadFromThePhone() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        newTabScreen(tabId)
        connectToTv()

        tvSays(CastTvMessage.NeedsContent("some-other-tab"))
        assertEquals(emptyList<CastCommand>(), castTransport.commands.filterIsInstance<CastCommand.ContentFallback>())

        tvSays(CastTvMessage.NeedsContent(tabId))
        val sent = castTransport.commands.filterIsInstance<CastCommand.ContentFallback>().single()
        assertEquals(tabId, sent.tabId)
        assertEquals("{ch:G}When you were here before", sent.markup)
        assertEquals("Creep", sent.songName)
    }

    @Test
    fun onTheTvATabFromThePhoneIsShownButNotStored() = app.scenario {
        val onTv = newTabScreen("private-tab", from = TabSource.REMOTE)
        assertTrue(onTv.state.shown().loadingState.phoneMayHaveTab())

        onTv.phoneSends(CastCommand.ContentFallback("another-tab", "{ch:C}Not this one"))
        settle()
        assertNull(onTv.state.shown().tab)

        onTv.phoneSends(CastCommand.ContentFallback("private-tab", "{ch:G}My own song", songName = "Mine", artistName = "Me"))
        settle()
        val shown = onTv.state.shown()
        assertEquals("Mine", shown.tab?.songName)
        assertTrue(shown.isCopyFromPhone)
        assertTrue(shown.content.isNotEmpty())
        close(onTv)

        // opening it again needs the phone again
        assertNull(newTabScreen("private-tab", from = TabSource.REMOTE).state.shown().tab)
    }

    @Test
    fun theSpeedSliderSetsTheSpeedOnTheTv() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId))
        tab.onCastAutoscrollSpeed(0.8f)
        settle()
        assertEquals(CastCommand.Autoscroll(speed = 0.8f), castTransport.commands.last())
    }

    @Test
    fun theVolumeKeysSetTheTvsSpeedWhileItAutoscrolls() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, autoscroll = false, autoscrollSpeed = 0.5f))
        assertFalse(tab.state.shown().volumeKeysActive)

        tvSays(CastTvMessage.State(tabId = tabId, autoscroll = true, autoscrollSpeed = 0.5f))
        // quick presses add up, before the TV answers the first
        tab.pressVolumeKey(up = true)
        tab.pressVolumeKey(up = true)
        settle()
        assertEquals(CastCommand.Autoscroll(speed = 0.54f), castTransport.commands.last())

        // a speed set on the TV since is where the next press starts
        tvSays(CastTvMessage.State(tabId = tabId, autoscroll = true, autoscrollSpeed = 0.54f))
        tvSays(CastTvMessage.State(tabId = tabId, autoscroll = true, autoscrollSpeed = 0.3f))
        tab.pressVolumeKey(up = false)
        settle()
        assertEquals(CastCommand.Autoscroll(speed = 0.28f), castTransport.commands.last())
    }

    @Test
    fun theTvEndingTheSessionGivesTheTabBackToo() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        castTransport.tvDisconnects()
        settle()
        assertNull(tab.state.shown().cast.remote)
    }

    @Test
    fun theNextTabIsSentWithTheChordSettingsChosenHere() = app.scenario {
        val (creep, wonderwall) = listOf("Creep", "Wonderwall").map { backend.addTab(songName = it, content = "{ch:G}When you were here before").tabId }
        signInWithPro("pro-user")
        newTabScreen(creep).onInstrumentSelected(Instrument.Ukulele)
        settle()
        connectToTv()
        tvSays(CastTvMessage.State(tabId = creep))
        castTransport.sent.clear()

        newTabScreenInFrontAtOnce(wonderwall)

        val open = castTransport.commands.filterIsInstance<CastCommand.OpenTab>().first()
        assertEquals(wonderwall, open.tabId)
        assertEquals(Instrument.Ukulele.firestoreId, open.instrument)
    }

    @Test
    fun castingStopsFollowingChordsOnThePhone() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "[tab]{ch:G}When you {ch:B}were here {ch:C}before {ch:Cm}couldn't[/tab]").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()
        tab.onAutoscrollButtonClick()
        assertTrue(tab.state.shown().wantsMicrophone)

        connectToTv()
        assertFalse(tab.state.shown().wantsMicrophone)

        // nor does it start again by itself afterwards
        castTransport.tvDisconnects()
        assertFalse(tab.state.shown().wantsMicrophone)
    }

    /** A tab with enough chords for Smart Scroll to follow */
    private val chordTab = "[tab]{ch:G}When you {ch:B}were here {ch:C}before {ch:Cm}couldn't[/tab]"

    /** Signs in with Pro, picks Smart Scroll and casts a new tab with [chordTab] to a TV that shows it, autoscrolling if [tvAutoscrolls] */
    private fun TestApp.castWithSmartScroll(tvAutoscrolls: Boolean = false): TestTabScreen {
        val tabId = backend.addTab(songName = "Creep", content = chordTab).tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, autoscroll = tvAutoscrolls))
        castTransport.sent.clear()
        return tab
    }

    @Test
    fun withSmartScrollTheRemotesPlayButtonListensOnThePhoneWhichTheTvFollows() = app.scenario {
        val tab = castWithSmartScroll(tvAutoscrolls = true)
        assertTrue(tab.state.shown().castFollowsChords)

        tab.onCastAutoscroll(true)
        settle()
        assertTrue(tab.state.shown().wantsMicrophone)
        assertTrue(tab.state.shown().castAutoscrollRunning)
        // the TV stops scrolling by itself, so it only follows the phone
        assertEquals(listOf<CastCommand>(CastCommand.Autoscroll(running = false)), castTransport.commands)
        tvSays(CastTvMessage.State(tabId = tab.state.shown().tab?.tabId, autoscroll = false))
        assertTrue(tab.state.shown().castAutoscrollRunning)

        tab.onCastAutoscroll(false)
        settle()
        assertFalse(tab.state.shown().wantsMicrophone)
        assertFalse(tab.state.shown().castAutoscrollRunning)
    }

    @Test
    fun smartScrollCarriesOnWhenTheLinkComesBack() = app.scenario {
        val tab = castWithSmartScroll()
        val tabId = tab.state.shown().tab?.tabId
        tab.onCastAutoscroll(true)
        settle()
        assertTrue(tab.state.shown().wantsMicrophone)

        castTransport.linkDrops()
        settle()
        assertTrue(tab.state.shown().wantsMicrophone)

        castTransport.linkReturns()
        tvSaysBeforeSettling(CastTvMessage.State(tabId = tabId, autoscroll = false))
        assertTrue(tab.state.shown().wantsMicrophone)
        assertTrue(tab.state.shown().castAutoscrollRunning)
    }

    @Test
    fun timedAutoscrollStartedOnThePhoneWhileTheLinkIsDownStopsWhenItComesBack() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        castShowing(tabId)
        castTransport.linkDrops()
        settle()
        tab.onAutoscrollButtonClick()
        assertFalse(tab.state.shown().autoscroll.paused)

        castTransport.linkReturns()
        tvSaysBeforeSettling(CastTvMessage.State(tabId = tabId, autoscroll = false))
        // the TV isn't scrolling, and the phone follows it again
        assertTrue(tab.state.shown().autoscroll.paused)
    }

    @Test
    fun withSmartScrollTheAutoscrollButtonListensOnThePhoneToo() = app.scenario {
        val tab = castWithSmartScroll()

        tab.onAutoscrollButtonClick()
        settle()

        assertTrue(tab.state.shown().wantsMicrophone)
        assertEquals(emptyList<CastCommand>(), castTransport.commands)
    }

    @Test
    fun switchingBetweenSmartScrollAndTheTvsAutoscrollOnTheRemoteKeepsScrolling() = app.scenario {
        val tab = castWithSmartScroll()
        tab.onCastAutoscrollModeChange(AutoscrollMode.Timed)
        settle()
        assertFalse(tab.state.shown().castFollowsChords)
        tab.onCastAutoscroll(true)
        settle()
        tvSays(CastTvMessage.State(tabId = tab.state.shown().tab?.tabId, autoscroll = true))
        castTransport.sent.clear()

        tab.onCastAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()
        assertTrue(tab.state.shown().wantsMicrophone)
        assertEquals(listOf<CastCommand>(CastCommand.Autoscroll(running = false)), castTransport.commands)
        tvSays(CastTvMessage.State(tabId = tab.state.shown().tab?.tabId, autoscroll = false))
        castTransport.sent.clear()

        tab.onCastAutoscrollModeChange(AutoscrollMode.Timed)
        settle()
        assertFalse(tab.state.shown().wantsMicrophone)
        assertEquals(listOf<CastCommand>(CastCommand.Autoscroll(running = true)), castTransport.commands)
    }

    @Test
    fun pickingSmartScrollSignedOutLeavesTheTvsAutoscrollRunning() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = chordTab).tabId
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, autoscroll = true))
        castTransport.sent.clear()

        tab.onCastAutoscrollModeChange(AutoscrollMode.FollowChords)
        settle()

        assertEquals(SignInReason.SmartScroll, tab.state.shown().signInFor)
        assertFalse(tab.state.shown().wantsMicrophone)
        assertEquals(emptyList<CastCommand>(), castTransport.commands)
    }

    @Test
    fun theTvsOwnAutoscrollStopsSmartScrollOnThePhone() = app.scenario {
        val tab = castWithSmartScroll()
        tab.onCastAutoscroll(true)
        settle()
        assertTrue(tab.state.shown().wantsMicrophone)

        // started with the TV's own remote
        tvSays(CastTvMessage.State(tabId = tab.state.shown().tab?.tabId, autoscroll = true))

        assertFalse(tab.state.shown().wantsMicrophone)
        assertTrue(tab.state.shown().castAutoscrollRunning)
    }

    @Test
    fun smartScrollOnlyRunsOnThePhoneForTheTabTheTvShows() = app.scenario {
        val tab = castWithSmartScroll()
        tvSays(CastTvMessage.State(tabId = "other", title = "Karma Police"))
        castTransport.sent.clear()

        tab.onCastAutoscroll(true)
        settle()

        assertFalse(tab.state.shown().wantsMicrophone)
        assertEquals(listOf<CastCommand>(CastCommand.Autoscroll(running = true)), castTransport.commands)
    }

    @Test
    fun aTabWithTooFewChordsForSmartScrollAutoscrollsOnTheTv() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        tab.onAutoscrollModeChange(AutoscrollMode.FollowChords)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId))
        castTransport.sent.clear()

        tab.onCastAutoscroll(true)
        settle()

        assertFalse(tab.state.shown().castFollowsChords)
        assertFalse(tab.state.shown().wantsMicrophone)
        assertEquals(listOf<CastCommand>(CastCommand.Autoscroll(running = true)), castTransport.commands)
    }

    @Test
    fun feedbackFromTheRemoteHasTheCastSessionTheTvTagsItsReportsWith() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = "other", title = "Karma Police"))

        tab.reportProblem("The TV stopped scrolling")
        settle()

        val session = cast.sessionId
        assertNotNull(session)
        // the TV was told it with the tab, so its own reports have it too
        assertEquals(session, castTransport.commands.filterIsInstance<CastCommand.OpenTab>().last().session)
        val tags = sentFeedback.single().tags
        assertEquals(session, tags["cast_session"])
        assertEquals("connected", tags["cast_state"])
        assertEquals("other", tags["cast_tv_tab_id"])
        assertEquals(tabId, tags["tab_id"])
    }

    @Test
    fun feedbackFromATabWhileNotCastingSaysNothingAboutCasting() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        newTabScreen(tabId).reportProblem("Wrong chords")
        settle()
        assertFalse(sentFeedback.single().tags.keys.any { it.startsWith("cast") })
    }

    @Test
    fun thePickerConnectsToATvBrowserWithItsCode() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        tvBrowsers.codes += "ABC234"
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        val picker = viewModels.castPicker()
        picker.opened()
        assertTrue(picker.state.shown().connectsWithCode)

        picker.onCodeChanged("abc 234")
        assertTrue(picker.state.shown().codeComplete)
        picker.connectWithCode()
        settle()

        assertEquals("TV", tab.state.shown().cast.remote?.tvName)
        val sent = tvBrowserPeers.made.single().sent.mapNotNull { CastProtocol.decodeCommand(it) }
        assertEquals(tabId, sent.filterIsInstance<CastCommand.OpenTab>().first().tabId)
        // and not to the Google Cast TV
        assertTrue(castTransport.sent.isEmpty())

        runBlocking { tvBrowserPeers.made.single().tvSends(CastProtocol.encode(CastTvMessage.State(tabId = tabId, title = "Creep", progress = 0.5f))) }
        settle()
        assertEquals(0.5f, tab.state.shown().cast.remote?.tv?.progress)
    }

    @Test
    fun thePickerSaysWhenNoTvShowsTheCode() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        val picker = viewModels.castPicker()
        picker.opened()
        picker.onCodeChanged("ZZZ999")
        picker.connectWithCode()
        settle()
        assertEquals(CastCodeError.NOT_FOUND, picker.state.shown().codeError)
        // said once, in the picker, not again on the tab screen behind it
        assertNull(tab.state.shown().userMessage)

        picker.onCodeChanged("ZZZ99")
        assertNull(picker.state.shown().codeError)
        assertFalse(picker.state.shown().codeComplete)

        // opened again, it starts empty, and the field takes that
        val revision = picker.state.shown().codeRevision
        picker.closed()
        picker.opened()
        assertEquals("", picker.state.shown().code)
        assertTrue(picker.state.shown().codeRevision > revision)
    }

    @Test
    fun thePickerListsCastTvsAndConnectsToThePickedOne() = app.scenario {
        castTransport.foundDevices.value = listOf(CastDevice("tv-1", "Living room TV", CastDeviceKind.GOOGLE_CAST))
        signInWithPro("pro-user")
        val picker = viewModels.castPicker()
        picker.opened()
        val device = picker.state.shown().devices.single()
        picker.connect(device)
        settle()
        assertEquals("tv-1", castTransport.connectedTo)
        assertEquals(CastUiState.Connected("Living room TV"), picker.state.shown().cast)
    }

    @Test
    fun transposingInThePhonesHeaderTransposesTheTvToo() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId, transpose = 0))
        castTransport.sent.clear()

        tab.onTransposeDownClick()
        settle()
        assertEquals(listOf<CastCommand>(CastCommand.Transpose(-1)), castTransport.commands)
        assertEquals(-1, tab.state.shown().transpose)

        // a TV that counts from 0 to 11 says it has it, and the next step is still from -1
        tvSays(CastTvMessage.State(tabId = tabId, transpose = 11))
        assertEquals(-1, tab.state.shown().castTranspose)
        tab.onTransposeDownClick()
        settle()
        assertEquals(CastCommand.Transpose(-2), castTransport.commands.last())

        tvSays(CastTvMessage.State(tabId = tabId, transpose = 10))
        tab.onTransposeResetClick()
        settle()
        assertEquals(CastCommand.Transpose(0), castTransport.commands.last())
        assertEquals(0, tab.state.shown().transpose)
    }

    @Test
    fun simplifyingOnThePhoneSimplifiesOnTheTvToo() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G7}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = tabId))
        castTransport.sent.clear()
        fun lastSimplify() = castTransport.commands.filterIsInstance<CastCommand.Simplify>().last()

        tab.onSimplifyOpened()
        settle()
        assertEquals(emptyList<CastCommand>(), castTransport.commands)

        tab.onSimplifyLevelChange(1)
        settle()
        assertEquals(CastCommand.Simplify(true, 1), lastSimplify())

        tab.onSimplifyLevelChange(0)
        settle()
        assertEquals(CastCommand.Simplify(true, 0), lastSimplify())

        tab.onSimplifyCustomizeToggled(true)
        tab.onSimplifyQualityToggled(ChordQuality.DOM7, keep = true)
        settle()
        assertTrue(lastSimplify().enabled)
        assertNotNull(lastSimplify().customization)

        tab.onSimplifyLevelChange(ChordProfile.ORIGINAL_LEVEL)
        settle()
        assertFalse(lastSimplify().enabled)
    }

    @Test
    fun aTabTheTvDoesntShowIsOnlyChangedOnThePhone() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        connectToTv()
        tvSays(CastTvMessage.State(tabId = "picked-on-tv", transpose = 4))
        castTransport.sent.clear()

        tab.onTransposeUpClick()
        tab.onSimplifyLevelChange(0)
        settle()

        assertEquals(emptyList<CastCommand>(), castTransport.commands)
        assertEquals(1, tab.state.shown().transpose)
    }

    @Test
    fun aTvWhoseAppIsClosedShowsTheTabOnceTheAppIsOpened() = app.scenario {
        val tabId = backend.addTab(songName = "Creep", content = "{ch:G}When you were here before").tabId
        castTransport.foundDevices.value = listOf(CLOSED_APPLE_TV)
        signInWithPro("pro-user")
        val tab = newTabScreen(tabId)
        val picker = viewModels.castPicker()
        picker.opened()
        picker.connect(picker.state.shown().devices.single())
        settle()
        picker.closed()

        assertEquals(CastUiState.Connecting("Living room TV", waitingForApp = true), picker.state.shown().cast)
        assertTrue(tab.state.shown().cast.remote?.waitingForApp == true)
        assertTrue(castTransport.sent.isEmpty())

        castTransport.tvAppOpens()
        settle()
        assertFalse(tab.state.shown().cast.remote?.waitingForApp == true)
        assertEquals(tabId, castTransport.commands.filterIsInstance<CastCommand.OpenTab>().first().tabId)
    }

    @Test
    fun waitingForAClosedTvAppCanBeCancelledAndTheTvForgotten() = app.scenario {
        castTransport.foundDevices.value = listOf(CLOSED_APPLE_TV)
        signInWithPro("pro-user")
        val bar = viewModels.castBar()
        val picker = viewModels.castPicker()
        picker.opened()
        picker.connect(CLOSED_APPLE_TV)
        settle()
        assertTrue(bar.state.shown().waitingForApp)

        picker.stop()
        settle()
        assertEquals(CastUiState.Idle, picker.state.shown().cast)
        assertFalse(bar.state.shown().visible)

        picker.forget(CLOSED_APPLE_TV)
        settle()
        assertTrue(picker.state.shown().devices.isEmpty())
    }

    private companion object {
        /** An Apple TV that was cast to before, on which the app is closed */
        val CLOSED_APPLE_TV = CastDevice("apple-tv", "Living room TV", CastDeviceKind.APPLE_TV, saved = true, needsOpening = true)
    }
}
