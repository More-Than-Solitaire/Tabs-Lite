package com.gbros.tabslite

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.ImmersiveMode
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.data.SongColumns
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.cast.CastUiState
import com.gbros.tabslite.data.chord.ChordMarker
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Finger
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.firebase.NoUiHost
import com.gbros.tabslite.data.history.Play
import com.gbros.tabslite.data.playlist.Playlist
import com.gbros.tabslite.data.playlist.PlaylistEntry
import com.gbros.tabslite.data.search.SearchDefinition
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.testing.SampleApp
import com.gbros.tabslite.ui.account.AccountUiState
import com.gbros.tabslite.ui.cast.CastCodeError
import com.gbros.tabslite.ui.common.JoinStatus
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.create.CreateTabUiState
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.create.TabLoad
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import com.gbros.tabslite.ui.tab.TabUiState
import com.gbros.tabslite.ui.tab.TabViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock

/** The app the iOS app's `-fakes` opens its Kotlin screens in */
class SampleAppTest {
    /** The tab online, with an ID of its own as the iOS app's sample tabs have */
    private val tab = Tab(tabId = "sample", songId = "song", songName = "Amazing Grace", artistName = "John Newton", artistId = "artist", type = "Chords", version = 1, status = "approved", content = "[tab]A{ch:G}mazing grace[/tab]")

    /** The first state that fits [condition] */
    private suspend fun CreateTabViewModel.await(condition: (CreateTabUiState) -> Boolean): CreateTabUiState = withTimeout(15_000) { state.first(condition) }

    @Test
    fun draftsMadeFromTheirSummariesOpen() = runOnMainThread {
        val app = SampleApp()
        fun draft(editor: String, songId: String?, firstLine: String) = DraftSummary(editor, songId, if (songId == null) "" else tab.songName, if (songId == null) "" else tab.artistName, firstLine, editedAt = 1)
        app.putTabs(listOf(tab), listOf(draft("new", null, "Woke up"), draft("version:sample", "song", ""), draft("fix:sample", "song", "Amazing grace")))
        app.start()

        val new = app.viewModels.createTab(null, null, null, null, false, null, draft = "new").await { it.isSavedDraft }
        assertContains(new.content, "Woke up")
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, draft = "version:sample").await { it.isSavedDraft }
        assertEquals(tab.content, version.content)
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample").await { it.isSavedDraft && it.tabLoad == TabLoad.Done }
        assertContains(fix.content, "mazing grace")
    }

    @Test
    fun theDraftsAreTheOnesGiven() = runOnMainThread {
        val app = SampleApp()
        val drafts = listOf(DraftSummary("new", null, "", "", "Woke up", editedAt = 2), DraftSummary("fix:sample", "song", tab.songName, tab.artistName, "Amazing grace", editedAt = 1))
        app.putTabs(listOf(tab), drafts)
        app.start()
        assertEquals(drafts, withTimeout(15_000) { app.viewModels.drafts().state.first { !it.isLoading } }.drafts)
    }

    @Test
    fun tagsKeepTheirIds() = runOnMainThread {
        val app = SampleApp()
        app.putTags(listOf(SongTag(tagId = 4, name = "Easy", dateCreated = 0), SongTag(tagId = 7, name = "Hard", dateCreated = 0)), mapOf(4 to setOf("sample"), 7 to setOf("sample", "other")))
        val state = withTimeout(15_000) { app.viewModels.manageTags().state.first { !it.isLoading } }
        assertEquals(listOf(4 to 1, 7 to 2), state.tags.map { it.tag.tagId to it.songCount })
    }

    @Test
    fun aDraftOfAnOlderTabCanBeReplacedWithTheTabAsItIs() = runOnMainThread {
        val app = SampleApp()
        val draft = DraftSummary("fix:sample", "song", tab.songName, tab.artistName, "Amazing grace", editedAt = 1)
        app.putTabs(listOf(tab), listOf(draft), tabsChangedSinceDrafts = true)
        app.start()
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample")
        assertContains(fix.await { it.tabChangedSinceDraft }.content, "[Outro]")
        fix.loadLatestVersion()
        assertEquals(tab.content, fix.await { !it.tabChangedSinceDraft && !it.isSavedDraft && "[Outro]" !in it.content }.content)
    }

    @Test
    fun aSongThatFailedToLoadIsTriedAgain() = runOnMainThread {
        val app = SampleApp()
        app.putTabs(listOf(tab), songLoadFails = true)
        app.start()
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, null)
        version.await { it.songLoadFailed }
        version.retrySongDetails()
        assertEquals(tab.songName, version.await { !it.songLoadFailed && it.songName.isNotEmpty() }.songName)
    }

    @Test
    fun settingsAreTheOnesGiven() = runOnMainThread {
        val app = SampleApp()
        app.putSettings(autoscrollMode = AutoscrollMode.FollowChords, autoscrollButtonOpacity = 0.5f, immersiveMode = ImmersiveMode.Always, adminMode = true)
        app.start(hasPro = true, isAdmin = true)
        val state = withTimeout(15_000) { app.viewModels.advancedSettings().state.first { it.isPlus && it.adminMode } }
        assertEquals(Triple(AutoscrollMode.FollowChords, 0.5f, ImmersiveMode.Always), Triple(state.autoscrollMode, state.autoscrollButtonOpacity, state.immersiveMode))
    }

    @Test
    fun theFreeEditionHasNoProSettings() = runOnMainThread {
        val app = SampleApp(edition = Edition.FREE)
        app.start(hasPro = true)
        val state = withTimeout(15_000) { app.viewModels.advancedSettings().state.first { it.signedIn } }
        assertEquals(false to false, state.showProSettings to state.isPlus)
    }

    /** Another song's tab, which is in Tabs Lite's search too */
    private val other = tab.copy(tabId = "other", songId = "other-song", songName = "Shenandoah", artistName = "Traditional", artistId = "traditional", votes = 5)

    /** An app with [tab] and [other], which [tab] was played in, starting with [tab] in Favorites and both in a playlist, signed in as "you" */
    private fun sampleApp(hasPro: Boolean = false, tabs: List<Tab> = listOf(tab, other)): SampleApp {
        val app = SampleApp()
        app.putTabs(tabs)
        app.putPlaylists(listOf(campfire), listOf(entry(1, Playlist.FAVORITES_PLAYLIST_ID, "sample"), entry(2, Playlist.TOP_TABS_PLAYLIST_ID, "other"), entry(3, 7, "sample"), entry(4, 7, "other")))
        val now = Clock.System.now().toEpochMilliseconds()
        app.seed(listOf(Play(tabId = "sample", openedAt = now, playedAt = now)), topTabIds = listOf("other"), newlyAddedTabIds = listOf("sample"), searches = listOf("amazing grace", "amazing grace chords"))
        app.putPlaylistOnline(CAMPFIRE_ID, "you", SharedPlaylist.Snapshot("Campfire", "", listOf("sample", "other").map { SharedPlaylist.Entry(it, 0, "", "") }), listOf(SharingRules.Access("grace", "Grace", 1, null)))
        app.start(hasPro = hasPro)
        return app
    }

    /** The user's playlist in [sampleApp] */
    private val campfire = Playlist(playlistId = 7, userCreated = true, title = "Campfire", dateCreated = 1, dateModified = 1, description = "", syncId = CAMPFIRE_ID)

    /** The entry [id] of the playlist [playlistId], without links */
    private fun entry(id: Int, playlistId: Int, tabId: String) = PlaylistEntry(id, playlistId, tabId, nextEntryId = null, prevEntryId = null, dateAdded = id.toLong(), transpose = 0)

    @Test
    fun homeShowsTheSampleListsAndWhatThePlaylistIsSharedWith() = runOnMainThread {
        val home = sampleApp(hasPro = true).viewModels.home("Recently played")
        val state = withTimeout(15_000) { home.state.first { it.playlistCount == 1 && it.savedSearchCount == 1 && it.favorites.songs.isNotEmpty() && it.popular.songs.isNotEmpty() && it.playlistsSharedWithPeople.isNotEmpty() } }
        assertEquals(listOf(1 to "sample", 2 to "other"), (state.favorites.songs + state.popular.songs).map { it.entry.entryId to it.tab.tabId })
        assertEquals(listOf(campfire), state.playlists)
        assertEquals(setOf(CAMPFIRE_ID), state.playlistsSharedWithPeople)
    }

    @Test
    fun recentlyPlayedIsThereAtOnceWithTheSongsPlayed() = runOnMainThread {
        val search = sampleApp().viewModels.savedSearch(1)
        val state = withTimeout(15_000) { search.state.first { it.saved != null && it.localResults.isNotEmpty() } }
        assertEquals(listOf("sample"), state.localResults.map { it.tab.tabId })
        assertEquals(false to false, state.isDeleted to state.explainSavedSearches)
    }

    @Test
    fun playlistsKeepTheirIdsAndOrder() = runOnMainThread {
        val playlist = sampleApp().viewModels.playlist(7)
        val songs = withTimeout(15_000) { playlist.state.first { it.songs.size == 2 } }.songs
        assertEquals(listOf(3 to 4, 4 to null), songs.map { it.entry.entryId to it.entry.nextEntryId })
    }

    @Test
    fun aPlaylistOpensOnceJoinedWithItsPrivateTabLocked() = runOnMainThread {
        val private = other.copy(tabId = "private", status = Tab.STATUS_PRIVATE, contributorUserId = "ben", readers = listOf("ben"))
        val app = sampleApp(tabs = listOf(tab, other, private))
        app.putPlaylistOnline(BAND_ID, "ben", SharedPlaylist.Snapshot("Band", "", listOf("sample", "private").map { SharedPlaylist.Entry(it, 0, it, "") }), emptyList())
        val shared = app.viewModels.sharedPlaylist(BAND_ID)
        withTimeout(15_000) { shared.state.first { it.status == SharedPlaylistUiState.Status.NotFound } }

        app.putInviteOnline(SharingRules.Target.Playlist, BAND_ID, SECRET, by = "ben")
        val join = app.viewModels.joinPlaylist(BAND_ID, SECRET)
        withTimeout(15_000) { join.state.first { it.canJoin && it.name == "Sam" } }
        join.join()
        withTimeout(15_000) { join.state.first { it.status == JoinStatus.Joined } }
        shared.retry()
        val loaded = withTimeout(15_000) { shared.state.map { it.status }.filterIsInstance<SharedPlaylistUiState.Status.Loaded>().first { !it.isJoiningTabs && it.lockedTabIds.isNotEmpty() } }
        assertEquals(setOf("private"), loaded.lockedTabIds)
        assertTrue(loaded.playlist.isMember)
    }

    @Test
    fun aPrivateTabOpensOnceJoinedAndSaysWhoElseCanRead() = runOnMainThread {
        val app = SampleApp()
        val mine = other.copy(tabId = "mine", status = Tab.STATUS_PRIVATE, contributorUserId = "you", readers = listOf("you", "ada"))
        val adas = other.copy(tabId = "adas", status = Tab.STATUS_PRIVATE, contributorUserId = "ada", readers = listOf("ada"))
        app.putTabs(listOf(mine, adas))
        app.putTabAccessOnline("mine", listOf(SharingRules.Access("ada", "Ada", 1, null)))
        app.putInviteOnline(SharingRules.Target.Tab, "adas", SECRET, by = "ada")
        app.start(hasPro = true)

        val viewModel = app.viewModels.tab("adas", openedWithInvite = true, openedFromLink = true)
        assertEquals(Message.TabJoinToOpen, (viewModel.await { it.loadingState is LoadingState.Error }.loadingState as LoadingState.Error).message)
        val join = app.viewModels.joinTab("adas", SECRET)
        withTimeout(15_000) { join.state.first { it.canJoin } }
        join.join()
        withTimeout(15_000) { join.state.first { it.status == JoinStatus.Joined } }
        viewModel.onReload()
        viewModel.await { it.loadingState is LoadingState.Success && it.tab?.tabId == "adas" }

        val sharing = app.viewModels.tabSharing("mine")
        withTimeout(15_000) { sharing.state.first { it.showsPeople } }
        sharing.loadPeople()
        assertEquals(listOf("Ada"), withTimeout(15_000) { sharing.state.first { it.people != null } }.people?.map { it.name })
    }

    @Test
    fun aPasskeySignsInToTheAccount() = runOnMainThread {
        val app = SampleApp()
        app.start(isSignedIn = false)
        val prompt = app.viewModels.signInPrompt()
        prompt.signInWithPasskey(NoUiHost)
        withTimeout(15_000) { prompt.state.first { it.isSignedIn } }
    }

    @Test
    fun theAccountBuysProAndKeepsItWhileSignedOut() = runOnMainThread {
        val app = SampleApp()
        app.start()
        val account = app.viewModels.account()
        suspend fun await(condition: (AccountUiState) -> Boolean) = withTimeout(15_000) { account.state.first(condition) }
        val free = await { it.isSignedIn && it.passkeys != null }
        assertEquals(listOf("you@example.com", "$8.99", "$0.99"), listOf(free.signedInEmail, free.plusPrice, free.plusMonthlyPrice))
        assertEquals(listOf("Chrome on Windows"), free.passkeys?.map { it.name })

        account.subscribe(NoUiHost, ProPlan.Monthly)
        await { it.isPlus && it.hasAppStoreSubscription }
        account.signOut()
        await { !it.isSignedIn && !it.isPlus && !it.isBusy }
        account.signInWithGoogle(NoUiHost)
        await { it.isSignedIn && it.isPlus }
    }

    @Test
    fun searchingFindsAndSuggestsButNotOffline() = runOnMainThread {
        val app = sampleApp()
        val found = app.viewModels.search(SearchDefinition("amazing"))
        assertEquals(listOf("Amazing Grace"), withTimeout(15_000) { found.state.first { it.results.isNotEmpty() } }.results.map { it.song.songName })
        val bar = found.tabSearchBarViewModel
        bar.onQueryChange("grace")
        withTimeout(15_000) { bar.suggestions.first { state -> state.searches.map { it.query } == listOf("amazing grace", "amazing grace chords") } }

        withTimeout(15_000) { app.viewModels.search(SearchDefinition("offline")).state.first { it.loadingState is LoadingState.Error } }
        withTimeout(15_000) { app.viewModels.songVersions("offline", null).state.first { it.loadingState is LoadingState.Error } }
    }

    @Test
    fun answersAreListedInTheirOrder() = runOnMainThread {
        val app = SampleApp()
        val declined = ReviewResponse("sample", "you", isFix = false, isApproved = false, reason = "Too short", songName = tab.songName)
        val approved = ReviewResponse("other", "you", isFix = true, isApproved = true, songName = "Shenandoah")
        app.putTabs(listOf(tab))
        app.putReviewResponses(listOf(declined, approved))
        app.start()
        val list = app.viewModels.reviewResponses()
        val state = withTimeout(15_000) { list.state.first { !it.isLoading && it.responses.size == 2 } }
        assertEquals(listOf("sample" to "Too short", "other" to ""), state.responses.map { it.tabId to it.reason })
    }

    @Test
    fun theTunerHearsAFlatAString() = runOnMainThread {
        val tuner = SampleApp().viewModels.tuner()
        tuner.startListening()
        val state = withTimeout(15_000) { tuner.state.first { it.trail.count { cents -> cents != null } > 5 } }
        assertEquals(1 to false, state.reading?.let { it.stringIndex to it.inTune })
        assertTrue(state.trail.filterNotNull().all { it in -25f..-3f }, "${state.trail}")
        tuner.stopListening()
        withTimeout(15_000) { tuner.state.first { it.reading == null } }
    }

    @Test
    fun tuningsAreTheOnesGiven() = runOnMainThread {
        val app = SampleApp()
        val custom = Tuning("custom-1", TunerInstrument.Guitar, listOf(38, 45, 50, 55, 59, 62), isPlus = true, customName = "Double drop D")
        app.putSettings(customTunings = listOf(custom))
        app.start(hasPro = true)
        val picker = app.viewModels.tuningPicker(TunerInstrument.Guitar)
        assertEquals(listOf(custom), withTimeout(15_000) { picker.state.first { it.isPlus && it.customTunings.isNotEmpty() } }.customTunings)
    }

    /** The first state of this tab screen that fits [condition] */
    private suspend fun TabViewModel.await(condition: (TabUiState) -> Boolean): TabUiState = withTimeout(15_000) { state.first(condition) }

    @Test
    fun aTabShowsItsChordsNoteAndSettings() = runOnMainThread {
        val app = SampleApp(defaultFontSize = 32f)
        app.putTabs(listOf(tab))
        val g = ChordVariation(
            "G-320003", "G", arrayListOf(ChordMarker.Note(3, 6, Finger.MIDDLE), ChordMarker.Note(2, 5, Finger.INDEX), ChordMarker.Note(3, 1, Finger.RING)),
            arrayListOf(ChordMarker.Open(2), ChordMarker.Open(3), ChordMarker.Open(4)), arrayListOf(), arrayListOf(), Instrument.Guitar, "E A D G B E",
        )
        app.seed(emptyList(), emptyList(), emptyList(), emptyList(), notes = mapOf("sample" to "Slow down"), chords = listOf(g))
        app.putSettings(pinChords = true, songColumns = SongColumns.Two, compactSpacing = true)
        app.start()
        val viewModel = app.viewModels.tab("sample", openedWithInvite = false, openedFromLink = false)
        val state = viewModel.await { it.myNote != null && it.chords.pinnedVariations.isNotEmpty() && it.songColumns == SongColumns.Two }
        assertEquals("Slow down", state.myNote)
        assertEquals(listOf(g), state.chords.pinnedVariations)
        assertEquals(32f, state.fontSizeSp)
        assertTrue(state.compactSpacing && state.chords.isPinned(landscape = false))
    }

    @Test
    fun theTvShowsTheTabOpenedOnThePhone() = runOnMainThread {
        val app = sampleApp(hasPro = true)
        app.startCasting(tvTabId = null)
        val viewModel = app.viewModels.tab("sample", openedWithInvite = false, openedFromLink = false)
        viewModel.onScreenShown()
        suspend fun awaitTv(condition: (CastTvMessage.State) -> Boolean) = viewModel.await { it.cast.remote?.tv?.let(condition) == true }.cast.remote
        assertEquals("Living Room TV", awaitTv { it.tabId == "sample" && it.title == tab.songName }?.tvName)
        viewModel.onTransposeUpClick()
        awaitTv { it.transpose == 1 }
        viewModel.onCastStop()
        viewModel.await { it.cast.remote == null }
    }

    @Test
    fun somebodyPicksAnotherTabOnTheTv() = runOnMainThread {
        val app = sampleApp(hasPro = true)
        app.startCasting(tvTabId = "other")
        val bar = app.viewModels.castBar()
        withTimeout(15_000) { bar.state.first { it.visible && it.title == other.songName } }
        val viewModel = app.viewModels.tab("sample", openedWithInvite = false, openedFromLink = false)
        viewModel.onScreenShown()
        viewModel.await { it.cast.remote?.tv?.tabId == "sample" }
        viewModel.await { it.cast.remote?.tv?.tabId == "other" }
        withTimeout(15_000) { bar.state.first { !it.visible } }
    }

    @Test
    fun aTvBrowserConnectsWithItsCode() = runOnMainThread {
        val picker = sampleApp(hasPro = true).viewModels.castPicker()
        picker.opened()
        assertEquals(listOf("Living Room TV", "Bedroom"), withTimeout(15_000) { picker.state.first { it.devices.isNotEmpty() } }.devices.map { it.name })
        picker.onCodeChanged("ABC235")
        withTimeout(15_000) { picker.state.first { it.codeComplete } }
        picker.connectWithCode()
        withTimeout(15_000) { picker.state.first { it.codeError == CastCodeError.NOT_FOUND } }
        picker.onCodeChanged("ABC234")
        withTimeout(15_000) { picker.state.first { it.codeComplete && it.codeError == null } }
        picker.connectWithCode()
        withTimeout(15_000) { picker.state.first { it.cast == CastUiState.Connected("TV") } }
    }

    /** A tab with enough chords to calibrate with */
    private val longTab = tab.copy(content = "[tab]{ch:G}Amazing {ch:C}grace, how {ch:G}sweet the {ch:D}sound that {ch:G}saved a {ch:C}wretch like {ch:G}me[/tab]")

    @Test
    fun aTabOffersToCalibrateChordFollowing() = runOnMainThread {
        val app = SampleApp()
        app.putTabs(listOf(longTab))
        app.start()
        val viewModel = app.viewModels.tab("sample", openedWithInvite = false, openedFromLink = false)
        app.offerToCalibrate(viewModel)
        val action = withTimeout(60_000) { viewModel.state.first { it.userMessage?.message == Message.ChordFollowStruggling } }.userMessage?.action
        viewModel.onUserMessageAction(action!!)
        assertEquals("G", viewModel.await { it.calibration != null }.calibration?.chord)
        ViewModelLifetime(viewModel).clear()
    }

    @Test
    fun calibratingFinishesAfterEnoughChordChanges() = runOnMainThread {
        val app = SampleApp()
        app.putTabs(listOf(longTab))
        app.start()
        val viewModel = app.viewModels.tab("sample", openedWithInvite = false, openedFromLink = false)
        app.startCalibrating(viewModel)
        val started = viewModel.await { it.calibration?.chordChanges == 2 }.calibration
        assertEquals("G" to false, started?.let { it.chord to it.canFinish })
        repeat(4) {
            // or too little is heard of each chord, as a debug build hears it no faster than it sounds
            delay(2_000)
            viewModel.onCalibrationNext()
        }
        withTimeout(60_000) { viewModel.state.first { it.calibration?.canFinish == true } }
        viewModel.onCalibrationDone()
        val message = withTimeout(60_000) { viewModel.state.first { it.calibration == null && it.userMessage != null } }.userMessage?.message
        assertEquals(Message.ChordFollowCalibrationNotBetter, message)
        ViewModelLifetime(viewModel).clear()
    }

    private companion object {
        /** The ID the user's playlist is online with */
        const val CAMPFIRE_ID = "ca3f0000000000000000000000000001"

        /** The ID of a playlist someone else shares */
        const val BAND_ID = "ba4d0000000000000000000000000005"

        /** The secret of an invite */
        const val SECRET = "fakeInviteSecret0123456789abcdefghijklmnopq"
    }
}
