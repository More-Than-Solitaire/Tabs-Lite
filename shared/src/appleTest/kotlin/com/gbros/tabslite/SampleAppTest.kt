package com.gbros.tabslite

import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagColor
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

/** The app the iOS app's `-fakes` opens the tab editor, the drafts and the list of tags in */
class SampleAppTest {
    /** The tab online, with an ID of its own as the iOS app's sample tabs have */
    private val tab = Tab(tabId = "sample", songId = "song", songName = "Amazing Grace", artistName = "John Newton", artistId = "artist", type = "Chords", version = 1, status = "approved", content = "[tab]A{ch:G}mazing grace[/tab]")

    /** The first state that fits [condition] */
    private suspend fun CreateTabViewModel.await(condition: (CreateTabUiState) -> Boolean): CreateTabUiState = withTimeout(15_000) { state.first(condition) }

    @Test
    fun draftsMadeFromTheirSummariesOpen() = runOnMainThread {
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {}, onTagsChanged = { _, _ -> })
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
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = { saved = it }, onTagsChanged = { _, _ -> })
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
    fun tagsKeepTheirIdsAndTheirChangesAreToldOf() = runOnMainThread {
        var saved: Pair<List<Pair<Int, String>>, Map<Int, Set<String>>>? = null
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {}, onTagsChanged = { tags, tabsByTag -> saved = tags.map { it.tagId to it.name } to tabsByTag })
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
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {}, onTagsChanged = { _, _ -> })
        val draft = DraftSummary("fix:sample", "song", tab.songName, tab.artistName, "Amazing grace", editedAt = 1)
        app.update(listOf(tab), listOf(draft), signedInUid = "you", FontStyle.Modern, tabsChangedSinceDrafts = true)
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample")
        assertContains(fix.await { it.tabChangedSinceDraft }.content, "[Outro]")
        fix.loadLatestVersion()
        assertEquals(tab.content, fix.await { !it.tabChangedSinceDraft && !it.isSavedDraft && "[Outro]" !in it.content }.content)
    }

    @Test
    fun aSongThatFailedToLoadIsTriedAgain() = runOnMainThread {
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {}, onTagsChanged = { _, _ -> })
        app.update(listOf(tab), emptyList(), signedInUid = "you", FontStyle.Modern, songLoadFails = true)
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, null)
        version.await { it.songLoadFailed }
        version.retrySongDetails()
        assertEquals(tab.songName, version.await { !it.songLoadFailed && it.songName.isNotEmpty() }.songName)
    }
}
