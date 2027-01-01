package com.gbros.tabslite

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.data.Settings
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
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.testing.SampleApp
import com.gbros.tabslite.ui.account.AccountUiState
import com.gbros.tabslite.ui.cast.CastCodeError
import com.gbros.tabslite.ui.common.InviteLinksChoice
import com.gbros.tabslite.ui.common.JoinStatus
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.create.CreateTabUiState
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.create.TabLoad
import com.gbros.tabslite.ui.drafts.DraftsUiState
import com.gbros.tabslite.ui.playlist.SharedPlaylistUiState
import com.gbros.tabslite.ui.settings.AdvancedSettingsUiState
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
        app.update(listOf(tab), listOf(draft("new", null, "Woke up"), draft("version:sample", "song", ""), draft("fix:sample", "song", "Amazing grace")))
        app.updateAccount(true)

        val new = app.viewModels.createTab(null, null, null, null, false, null, draft = "new").await { it.isSavedDraft }
        assertContains(new.content, "Woke up")
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, draft = "version:sample").await { it.isSavedDraft }
        assertEquals(tab.content, version.content)
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample").await { it.isSavedDraft && it.tabLoad == TabLoad.Done }
        assertContains(fix.content, "mazing grace")
    }

    @Test
    fun aDraftDeletedFromTheListIsPutBack() = runOnMainThread {
        var saved = emptyList<DraftSummary>()
        val app = SampleApp(onDraftsChanged = { saved = it })
        val drafts = listOf(DraftSummary("new", null, "", "", "Woke up", editedAt = 2), DraftSummary("fix:sample", "song", tab.songName, tab.artistName, "Amazing grace", editedAt = 1))
        app.update(listOf(tab), drafts)
        app.updateAccount(true)
        val list = app.viewModels.drafts()
        suspend fun await(condition: (DraftsUiState) -> Boolean) = withTimeout(15_000) { list.state.first(condition) }

        assertEquals(drafts, await { !it.isLoading }.drafts)
        list.delete("new")
        val message = await { it.drafts.size == 1 && it.userMessage != null }.userMessage
        assertEquals(Message.DraftDeleted to UserMessage.Action.UndoDelete, message?.let { it.message to it.action })
        list.onUserMessageAction(UserMessage.Action.UndoDelete)
        await { it.drafts == drafts }
        withTimeout(15_000) { while (saved != drafts) delay(10) }
    }

    @Test
    fun tagsKeepTheirIdsAndTheirChangesAreToldOf() = runOnMainThread {
        var saved: Pair<List<Pair<Int, String>>, Map<Int, Set<String>>>? = null
        val app = SampleApp(onTagsChanged = { tags, tabsByTag -> saved = tags.map { it.tagId to it.name } to tabsByTag })
        suspend fun awaitSaved(tags: List<Pair<Int, String>>, tabsByTag: Map<Int, Set<String>>) = withTimeout(15_000) { while (saved != tags to tabsByTag) delay(10) }
        val easy = SongTag(tagId = 4, name = "Easy", dateCreated = 0)
        val hard = SongTag(tagId = 7, name = "Hard", dateCreated = 0)
        app.updateTags(listOf(easy, hard), mapOf(4 to setOf("sample"), 7 to setOf("other")))
        val list = app.viewModels.manageTags()
        assertEquals(listOf(4 to 1, 7 to 1), withTimeout(15_000) { list.state.first { !it.isLoading } }.tags.map { it.tag.tagId to it.songCount })
        awaitSaved(listOf(4 to "Easy", 7 to "Hard"), mapOf(4 to setOf("sample"), 7 to setOf("other")))

        list.update(7, "easy", TagColor.DEFAULT_HEX)
        awaitSaved(listOf(4 to "Easy"), mapOf(4 to setOf("sample", "other")))

        app.updateTags(listOf(easy.copy(name = "Simple"), hard), mapOf(4 to setOf("other")))
        awaitSaved(listOf(7 to "Hard", 4 to "Simple"), mapOf(4 to setOf("other")))
        app.updateTags(emptyList(), emptyMap())
        awaitSaved(emptyList(), emptyMap())
    }

    @Test
    fun aDraftOfAnOlderTabCanBeReplacedWithTheTabAsItIs() = runOnMainThread {
        val app = SampleApp()
        val draft = DraftSummary("fix:sample", "song", tab.songName, tab.artistName, "Amazing grace", editedAt = 1)
        app.update(listOf(tab), listOf(draft), tabsChangedSinceDrafts = true)
        app.updateAccount(true)
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample")
        assertContains(fix.await { it.tabChangedSinceDraft }.content, "[Outro]")
        fix.loadLatestVersion()
        assertEquals(tab.content, fix.await { !it.tabChangedSinceDraft && !it.isSavedDraft && "[Outro]" !in it.content }.content)
    }

    @Test
    fun aSongThatFailedToLoadIsTriedAgain() = runOnMainThread {
        val app = SampleApp()
        app.update(listOf(tab), emptyList(), songLoadFails = true)
        app.updateAccount(true)
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, null)
        version.await { it.songLoadFailed }
        version.retrySongDetails()
        assertEquals(tab.songName, version.await { !it.songLoadFailed && it.songName.isNotEmpty() }.songName)
    }

    /** Saves [settings] */
    private fun SampleApp.updateSettings(settings: Settings) = with(settings) {
        updateSettings(
            fontStyle, useFlats, appTheme, autoscrollMode, autoscrollButtonOpacity, immersiveMode, pageTurnerMode, chordNotation, adminMode, keepPlayHistory,
            tunerTuningId, tunerMode, tunerA4Hz, tunerHaptics, customTunings, pinChords, songColumns, fitSongOnPage, compactSpacing,
        )
    }

    @Test
    fun settingsAreTheOnesGivenAndTheirChangesAreToldOf() = runOnMainThread {
        var saved = Settings()
        val app = SampleApp(onSettingsChanged = { saved = it })
        app.updateSettings(Settings(autoscrollMode = AutoscrollMode.FollowChords, adminMode = true))
        app.updateAccount(true, hasPro = true, isAdmin = true)
        val screen = app.viewModels.advancedSettings()
        suspend fun await(condition: (AdvancedSettingsUiState) -> Boolean) = withTimeout(15_000) { screen.state.first(condition) }
        assertEquals(AutoscrollMode.FollowChords, await { it.isPlus && it.adminMode }.autoscrollMode)

        screen.setPageTurnerMode(PageTurnerMode.PageDown)
        screen.setAutoscrollButtonOpacity(0.5f)
        withTimeout(15_000) { while (saved.pageTurnerMode != PageTurnerMode.PageDown || saved.autoscrollButtonOpacity != 0.5f) delay(10) }
        assertEquals(AutoscrollMode.FollowChords, saved.autoscrollMode)

        app.updateAccount(true)
        await { !it.isPlus && !it.showAdminMode && it.autoscrollButtonOpacity == Settings().autoscrollButtonOpacity }
    }

    @Test
    fun theFreeEditionHasNoProSettings() = runOnMainThread {
        val app = SampleApp(edition = Edition.FREE)
        app.updateAccount(true, hasPro = true)
        val state = withTimeout(15_000) { app.viewModels.advancedSettings().state.first { it.signedIn } }
        assertEquals(false to false, state.showProSettings to state.isPlus)
    }

    /** Another song's tab, which is in Tabs Lite's search too */
    private val other = tab.copy(tabId = "other", songId = "other-song", songName = "Shenandoah", artistName = "Traditional", artistId = "traditional", votes = 5)

    /** An app with [tab] and [other], which [tab] was played in, starting with [tab] in Favorites and both in a playlist, signed in as "you" */
    private fun sampleApp(hasPro: Boolean = false, onPlaylistsChanged: (List<Playlist>, List<PlaylistEntry>) -> Unit = { _, _ -> }): SampleApp {
        val app = SampleApp(onPlaylistsChanged = onPlaylistsChanged)
        app.update(listOf(tab, other), emptyList())
        app.updatePlaylists(listOf(campfire), listOf(entry(1, Playlist.FAVORITES_PLAYLIST_ID, "sample"), entry(2, Playlist.TOP_TABS_PLAYLIST_ID, "other"), entry(3, 7, "sample"), entry(4, 7, "other")))
        val now = Clock.System.now().toEpochMilliseconds()
        app.seed(listOf(Play(tabId = "sample", openedAt = now, playedAt = now)), topTabIds = listOf("other"), newlyAddedTabIds = listOf("sample"), searches = listOf("amazing grace", "amazing grace chords"))
        app.putPlaylistOnline(CAMPFIRE_ID, "you", SharedPlaylist.Snapshot("Campfire", "", listOf("sample", "other").map { SharedPlaylist.Entry(it, 0, "", "") }), listOf(SharingRules.Access("grace", "Grace", 1, null)))
        app.updateAccount(true, hasPro)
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
    fun playlistsKeepTheirIdsAndTheirChangesAreToldOf() = runOnMainThread {
        var saved: Pair<List<String>, List<Pair<Int, Int>>>? = null
        val app = sampleApp { playlists, entries -> saved = playlists.map { it.title } to entries.map { it.playlistId to it.entryId } }
        suspend fun awaitSaved(titles: List<String>, vararg entries: Pair<Int, Int>) = withTimeout(15_000) { while (saved != titles to entries.toList()) delay(10) }
        awaitSaved(listOf("Campfire"), -1 to 1, -2 to 2, 7 to 3, 7 to 4)

        val playlist = app.viewModels.playlist(7)
        withTimeout(15_000) { playlist.state.first { it.songs.size == 2 } }
        playlist.moveEntry(3, targetEntryId = 4, after = true)
        awaitSaved(listOf("Campfire"), -1 to 1, -2 to 2, 7 to 4, 7 to 3)

        // a tab added, one no longer a favorite, and a new playlist with an ID that was another playlist's
        app.updatePlaylists(listOf(campfire, campfire.copy(playlistId = 8, title = "New", syncId = "c".repeat(32))), listOf(entry(2, Playlist.TOP_TABS_PLAYLIST_ID, "other"), entry(4, 7, "other"), entry(5, 7, "sample"), entry(3, 8, "sample")))
        awaitSaved(listOf("Campfire", "New"), -2 to 2, 7 to 4, 7 to 5, 8 to 3)
        assertEquals(listOf(4 to 5, 5 to null), withTimeout(15_000) { playlist.state.first { it.songs.map { song -> song.entry.entryId } == listOf(4, 5) } }.songs.map { it.entry.entryId to it.entry.nextEntryId })

        app.updatePlaylists(emptyList(), emptyList())
        awaitSaved(emptyList())
    }

    @Test
    fun aPlaylistOpensOnceJoinedWithItsPrivateTabLocked() = runOnMainThread {
        val app = sampleApp()
        val private = other.copy(tabId = "private", status = Tab.STATUS_PRIVATE, contributorUserId = "ben", readers = listOf("ben"))
        app.update(listOf(tab, other, private), emptyList())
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
    fun joiningAndUnsharingAPrivateTabAreToldOf() = runOnMainThread {
        val readers = mutableMapOf<String, List<String>>()
        val app = SampleApp(onTabSaved = { readers[it.tabId] = it.readers })
        val mine = other.copy(tabId = "mine", status = Tab.STATUS_PRIVATE, contributorUserId = "you", readers = listOf("you", "ada"))
        val adas = other.copy(tabId = "adas", status = Tab.STATUS_PRIVATE, contributorUserId = "ada", readers = listOf("ada"))
        app.update(listOf(mine, adas), emptyList())
        app.putTabAccessOnline("mine", listOf(SharingRules.Access("ada", "Ada", 1, null)))
        app.putInviteOnline(SharingRules.Target.Tab, "adas", SECRET, by = "ada")
        app.updateAccount(true, hasPro = true)

        val join = app.viewModels.joinTab("adas", SECRET)
        withTimeout(15_000) { join.state.first { it.canJoin } }
        join.join()
        withTimeout(15_000) { join.state.first { it.status == JoinStatus.Joined } }
        assertEquals(listOf("ada", "you"), readers["adas"])

        val sharing = app.viewModels.tabSharing("mine")
        withTimeout(15_000) { sharing.state.first { it.showsPeople } }
        sharing.loadPeople()
        assertEquals(listOf("Ada"), withTimeout(15_000) { sharing.state.first { it.people != null } }.people?.map { it.name })
        sharing.askToRemovePerson("ada")
        withTimeout(15_000) { sharing.state.first { it.confirmingRemoval?.hasLiveInvites == false } }
        sharing.onRemovePersonConfirmed(InviteLinksChoice.Keep)
        withTimeout(15_000) { sharing.state.first { it.people?.isEmpty() == true } }
        assertEquals(listOf("you"), readers["mine"])
    }

    @Test
    fun signingInIsToldOfBeforeThePopupKnows() = runOnMainThread {
        var isSignedIn = false
        val app = SampleApp(onAccountChanged = { signedIn, _ -> isSignedIn = signedIn })
        app.updateAccount(false)
        val prompt = app.viewModels.signInPrompt()
        prompt.signInWithPasskey(NoUiHost)
        withTimeout(15_000) { prompt.state.first { it.isSignedIn } }
        assertTrue(isSignedIn)
    }

    @Test
    fun theAccountBuysProAndKeepsItWhileSignedOut() = runOnMainThread {
        var saved = false to false
        val app = SampleApp(onAccountChanged = { isSignedIn, hasPro -> saved = isSignedIn to hasPro })
        app.updateAccount(true)
        val account = app.viewModels.account()
        suspend fun await(condition: (AccountUiState) -> Boolean) = withTimeout(15_000) { account.state.first(condition) }
        suspend fun awaitSaved(isSignedIn: Boolean, hasPro: Boolean) = withTimeout(15_000) { while (saved != isSignedIn to hasPro) delay(10) }
        val free = await { it.isSignedIn && it.passkeys != null }
        assertEquals(listOf("you@example.com", "$8.99", "$0.99"), listOf(free.signedInEmail, free.plusPrice, free.plusMonthlyPrice))
        assertEquals(listOf("Chrome on Windows"), free.passkeys?.map { it.name })

        account.subscribe(NoUiHost, ProPlan.Monthly)
        await { it.isPlus && it.hasAppStoreSubscription }
        awaitSaved(isSignedIn = true, hasPro = true)
        account.signOut()
        await { !it.isSignedIn && !it.isPlus && !it.isBusy }
        awaitSaved(isSignedIn = false, hasPro = true)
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
    fun aDeletedTabLeavesItsPlaylists() = runOnMainThread {
        val app = sampleApp()
        val home = app.viewModels.home("Recently played")
        withTimeout(15_000) { home.state.first { it.favorites.songs.isNotEmpty() } }
        app.update(listOf(other), emptyList())
        withTimeout(15_000) { home.state.first { it.favorites.songs.isEmpty() } }
    }

    @Test
    fun answersAreListedInTheirOrderWhileSignedIn() = runOnMainThread {
        val app = SampleApp()
        val declined = ReviewResponse("sample", "you", isFix = false, isApproved = false, reason = "Too short", songName = tab.songName)
        val approved = ReviewResponse("other", "you", isFix = true, isApproved = true, songName = "Shenandoah")
        app.update(listOf(tab), emptyList())
        app.updateReviewResponses(listOf(declined, approved))
        app.updateAccount(true)
        val list = app.viewModels.reviewResponses()
        suspend fun await(vararg tabIds: String) = withTimeout(15_000) { list.state.first { state -> !state.isLoading && state.responses.map { it.tabId } == tabIds.toList() } }
        assertEquals("Too short", await("sample", "other").responses.first().reason)

        app.updateReviewResponses(listOf(approved))
        await("other")
        app.updateAccount(false)
        await()
        app.updateAccount(true)
        await("other")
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
    fun tuningsAreTheOnesGivenAndTheirChangesAreToldOf() = runOnMainThread {
        var saved = Settings()
        val app = SampleApp(onSettingsChanged = { saved = it })
        val custom = Tuning("custom-1", TunerInstrument.Guitar, listOf(38, 45, 50, 55, 59, 62), isPlus = true, customName = "Double drop D")
        app.updateSettings(Settings(tunerTuningId = custom.id, customTunings = listOf(custom)))
        app.updateAccount(true, hasPro = true)
        val picker = app.viewModels.tuningPicker(TunerInstrument.Guitar)
        assertEquals(listOf(custom), withTimeout(15_000) { picker.state.first { it.selected == custom } }.customTunings)

        picker.deleteCustomTuning(custom)
        withTimeout(15_000) { while (saved.customTunings.isNotEmpty() || saved.tunerTuningId != "guitar_standard") delay(10) }
        // undoing adds the tuning to the ones the picker shows, so it has to show it's gone first
        withTimeout(15_000) { picker.state.first { it.userMessage != null && it.customTunings.isEmpty() } }
        picker.onUserMessageAction(UserMessage.Action.UndoDelete)
        withTimeout(15_000) { while (saved.customTunings != listOf(custom) || saved.tunerTuningId != custom.id) delay(10) }
    }

    /** The first state of this tab screen that fits [condition] */
    private suspend fun TabViewModel.await(condition: (TabUiState) -> Boolean): TabUiState = withTimeout(15_000) { state.first(condition) }

    @Test
    fun aTabShowsItsChordsNoteAndSettings() = runOnMainThread {
        var saved = Settings()
        val app = SampleApp(onSettingsChanged = { saved = it }, defaultFontSize = 32f)
        app.update(listOf(tab), emptyList())
        val g = ChordVariation(
            "G-320003", "G", arrayListOf(ChordMarker.Note(3, 6, Finger.MIDDLE), ChordMarker.Note(2, 5, Finger.INDEX), ChordMarker.Note(3, 1, Finger.RING)),
            arrayListOf(ChordMarker.Open(2), ChordMarker.Open(3), ChordMarker.Open(4)), arrayListOf(), arrayListOf(), Instrument.Guitar, "E A D G B E",
        )
        app.seed(emptyList(), emptyList(), emptyList(), emptyList(), notes = mapOf("sample" to "Slow down"), chords = listOf(g))
        app.updateSettings(Settings(pinChords = true, songColumns = SongColumns.Two, compactSpacing = true))
        app.updateAccount(true)
        val viewModel = app.viewModels.tab("sample", openedWithInvite = false, openedFromLink = false)
        val state = viewModel.await { it.myNote != null && it.chords.pinnedVariations.isNotEmpty() && it.songColumns == SongColumns.Two }
        assertEquals("Slow down", state.myNote)
        assertEquals(listOf(g), state.chords.pinnedVariations)
        assertEquals(32f, state.fontSizeSp)
        assertTrue(state.compactSpacing && state.chords.isPinned(landscape = false))

        viewModel.onChordsPinnedToggled(pinChords = false, landscape = false)
        withTimeout(15_000) { while (saved.pinChords) delay(10) }
        assertEquals(SongColumns.Two, saved.songColumns)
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
        app.update(listOf(longTab), emptyList())
        app.updateAccount(true)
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
        app.update(listOf(longTab), emptyList())
        app.updateAccount(true)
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
