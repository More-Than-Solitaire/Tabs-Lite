package com.gbros.tabslite

import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.history.Play
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.testing.SampleApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.create.CreateTabUiState
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.create.TabLoad
import com.gbros.tabslite.ui.drafts.DraftsUiState
import com.gbros.tabslite.ui.settings.AdvancedSettingsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
        app.updateAccount("you")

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
        app.updateAccount("you")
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
        app.updateAccount("you")
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample")
        assertContains(fix.await { it.tabChangedSinceDraft }.content, "[Outro]")
        fix.loadLatestVersion()
        assertEquals(tab.content, fix.await { !it.tabChangedSinceDraft && !it.isSavedDraft && "[Outro]" !in it.content }.content)
    }

    @Test
    fun aSongThatFailedToLoadIsTriedAgain() = runOnMainThread {
        val app = SampleApp()
        app.update(listOf(tab), emptyList(), songLoadFails = true)
        app.updateAccount("you")
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, null)
        version.await { it.songLoadFailed }
        version.retrySongDetails()
        assertEquals(tab.songName, version.await { !it.songLoadFailed && it.songName.isNotEmpty() }.songName)
    }

    /** Saves [settings] */
    private fun SampleApp.updateSettings(settings: Settings) = with(settings) {
        updateSettings(
            fontStyle, useFlats, appTheme, autoscrollMode, autoscrollButtonOpacity, immersiveMode, pageTurnerMode, chordNotation, adminMode, keepPlayHistory,
            tunerTuningId, tunerMode, tunerA4Hz, tunerHaptics, customTunings,
        )
    }

    @Test
    fun settingsAreTheOnesGivenAndTheirChangesAreToldOf() = runOnMainThread {
        var saved = Settings()
        val app = SampleApp(onSettingsChanged = { saved = it })
        app.updateSettings(Settings(autoscrollMode = AutoscrollMode.FollowChords, adminMode = true))
        app.updateAccount("you", hasPro = true, isAdmin = true)
        val screen = app.viewModels.advancedSettings()
        suspend fun await(condition: (AdvancedSettingsUiState) -> Boolean) = withTimeout(15_000) { screen.state.first(condition) }
        assertEquals(AutoscrollMode.FollowChords, await { it.isPlus && it.adminMode }.autoscrollMode)

        screen.setPageTurnerMode(PageTurnerMode.PageDown)
        screen.setAutoscrollButtonOpacity(0.5f)
        withTimeout(15_000) { while (saved.pageTurnerMode != PageTurnerMode.PageDown || saved.autoscrollButtonOpacity != 0.5f) delay(10) }
        assertEquals(AutoscrollMode.FollowChords, saved.autoscrollMode)

        app.updateAccount("you")
        await { !it.isPlus && !it.showAdminMode && it.autoscrollButtonOpacity == Settings().autoscrollButtonOpacity }
    }

    @Test
    fun theFreeEditionHasNoProSettings() = runOnMainThread {
        val app = SampleApp(edition = Edition.FREE)
        app.updateAccount("you", hasPro = true)
        val state = withTimeout(15_000) { app.viewModels.advancedSettings().state.first { it.signedIn } }
        assertEquals(false to false, state.showProSettings to state.isPlus)
    }

    @Test
    fun clearingThePlayHistoryIsToldOf() = runOnMainThread {
        var cleared = 0
        val app = SampleApp(onPlayHistoryCleared = { cleared++ })
        app.updatePlayHistory(listOf(Play(tabId = "sample", openedAt = 1, playedAt = 2)))
        app.updatePlayHistory(listOf(Play(tabId = "other", openedAt = 3)))
        val screen = app.viewModels.advancedSettings()
        withTimeout(15_000) { screen.state.first { it.hasPlayHistory } }
        assertEquals(0, cleared)
        screen.clearPlayHistory()
        withTimeout(15_000) { while (cleared == 0) delay(10) }
    }

    @Test
    fun answersAreListedInTheirOrderWhileSignedIn() = runOnMainThread {
        val app = SampleApp()
        val declined = ReviewResponse("sample", "you", isFix = false, isApproved = false, reason = "Too short", songName = tab.songName)
        val approved = ReviewResponse("other", "you", isFix = true, isApproved = true, songName = "Shenandoah")
        app.update(listOf(tab), emptyList())
        app.updateReviewResponses(listOf(declined, approved))
        app.updateAccount("you")
        val list = app.viewModels.reviewResponses()
        suspend fun await(vararg tabIds: String) = withTimeout(15_000) { list.state.first { state -> !state.isLoading && state.responses.map { it.tabId } == tabIds.toList() } }
        assertEquals("Too short", await("sample", "other").responses.first().reason)

        app.updateReviewResponses(listOf(approved))
        await("other")
        app.updateAccount(null)
        await()
        app.updateAccount("you")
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
        app.updateAccount("you", hasPro = true)
        val picker = app.viewModels.tuningPicker(TunerInstrument.Guitar)
        assertEquals(listOf(custom), withTimeout(15_000) { picker.state.first { it.selected == custom } }.customTunings)

        picker.deleteCustomTuning(custom)
        withTimeout(15_000) { while (saved.customTunings.isNotEmpty() || saved.tunerTuningId != "guitar_standard") delay(10) }
        withTimeout(15_000) { picker.state.first { it.userMessage != null } }
        picker.onUserMessageAction(UserMessage.Action.UndoDelete)
        withTimeout(15_000) { while (saved.customTunings != listOf(custom) || saved.tunerTuningId != custom.id) delay(10) }
    }
}
