package com.gbros.tabslite

import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.SampleApp
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.ui.create.CreateTabUiState
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.create.TabLoad
import com.gbros.tabslite.ui.drafts.DraftsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** The app the iOS app's `-fakes` opens the tab editor and the drafts in */
class SampleAppTest {
    /** The tab online, with an ID of its own as the iOS app's sample tabs have */
    private val tab = Tab(tabId = "sample", songId = "song", songName = "Amazing Grace", artistName = "John Newton", artistId = "artist", type = "Chords", version = 1, status = "approved", content = "[tab]A{ch:G}mazing grace[/tab]")

    /** The first state that fits [condition] */
    private suspend fun CreateTabViewModel.await(condition: (CreateTabUiState) -> Boolean): CreateTabUiState = withTimeout(15_000) { state.first(condition) }

    @Test
    fun draftsMadeFromTheirSummariesOpen() = runOnMainThread {
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {})
        fun draft(editor: String, songId: String?, firstLine: String) = DraftSummary(editor, songId, if (songId == null) "" else tab.songName, if (songId == null) "" else tab.artistName, firstLine, editedAt = 1)
        app.update(listOf(tab), listOf(draft("new", null, "Woke up"), draft("version:sample", "song", ""), draft("fix:sample", "song", "Amazing grace")), signedInUid = "you", FontStyle.Modern)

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
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = { saved = it })
        val drafts = listOf(DraftSummary("new", null, "", "", "Woke up", editedAt = 2), DraftSummary("fix:sample", "song", tab.songName, tab.artistName, "Amazing grace", editedAt = 1))
        app.update(listOf(tab), drafts, signedInUid = "you", FontStyle.Modern)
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
    fun aDraftOfAnOlderTabCanBeReplacedWithTheTabAsItIs() = runOnMainThread {
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {})
        val draft = DraftSummary("fix:sample", "song", tab.songName, tab.artistName, "Amazing grace", editedAt = 1)
        app.update(listOf(tab), listOf(draft), signedInUid = "you", FontStyle.Modern, tabsChangedSinceDrafts = true)
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample")
        assertContains(fix.await { it.tabChangedSinceDraft }.content, "[Outro]")
        fix.loadLatestVersion()
        assertEquals(tab.content, fix.await { !it.tabChangedSinceDraft && !it.isSavedDraft && "[Outro]" !in it.content }.content)
    }

    @Test
    fun aSongThatFailedToLoadIsTriedAgain() = runOnMainThread {
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {})
        app.update(listOf(tab), emptyList(), signedInUid = "you", FontStyle.Modern, songLoadFails = true)
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, null)
        version.await { it.songLoadFailed }
        version.retrySongDetails()
        assertEquals(tab.songName, version.await { !it.songLoadFailed && it.songName.isNotEmpty() }.songName)
    }
}
