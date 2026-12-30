package com.gbros.tabslite

import com.gbros.tabslite.data.FontStyle
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.testing.SampleApp
import com.gbros.tabslite.ui.create.CreateTabUiState
import com.gbros.tabslite.ui.create.CreateTabViewModel
import com.gbros.tabslite.ui.create.TabLoad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** The app the iOS app's `-fakes` opens the tab editor in */
@OptIn(ExperimentalCoroutinesApi::class)
class SampleAppTest {
    /** The tab online, with an ID of its own as the iOS app's sample tabs have */
    private val tab = Tab(tabId = "sample", songId = "song", songName = "Amazing Grace", artistName = "John Newton", artistId = "artist", type = "Chords", version = 1, status = "approved", content = "[tab]A{ch:G}mazing grace[/tab]")

    // nothing runs the main thread's queue while a test blocks it
    @BeforeTest
    fun useAnotherMainThread() = Dispatchers.setMain(Dispatchers.Default)

    @AfterTest
    fun resetMainThread() = Dispatchers.resetMain()

    /** The first state that fits [condition] */
    private suspend fun CreateTabViewModel.await(condition: (CreateTabUiState) -> Boolean): CreateTabUiState = withTimeout(15_000) { state.first(condition) }

    @Test
    fun draftsMadeFromTheirSummariesOpen() = runBlocking(Dispatchers.Default) {
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {})
        fun draft(editor: String, songId: String?, firstLine: String) = DraftSummary(editor, songId, if (songId == null) "" else tab.songName, if (songId == null) "" else tab.artistName, firstLine, editedAt = 1)
        app.update(listOf(tab), listOf(draft("new", null, "Woke up"), draft("version:sample", "song", ""), draft("fix:sample", "song", "Amazing grace")), signedInUid = "you", FontStyle.Modern)

        // several threads stand in for the main one here, so a state can have the draft but not its text yet, which the app never shows
        val new = app.viewModels.createTab(null, null, null, null, false, null, draft = "new").await { it.isSavedDraft && it.content.isNotEmpty() }
        assertContains(new.content, "Woke up")
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, draft = "version:sample").await { it.isSavedDraft && it.content.isNotEmpty() }
        assertEquals(tab.content, version.content)
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample").await { it.isSavedDraft && it.content.isNotEmpty() && it.tabLoad == TabLoad.Done }
        assertContains(fix.content, "mazing grace")
    }

    @Test
    fun aDraftOfAnOlderTabCanBeReplacedWithTheTabAsItIs() = runBlocking(Dispatchers.Default) {
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {})
        val draft = DraftSummary("fix:sample", "song", tab.songName, tab.artistName, "Amazing grace", editedAt = 1)
        app.update(listOf(tab), listOf(draft), signedInUid = "you", FontStyle.Modern, tabsChangedSinceDrafts = true)
        val fix = app.viewModels.createTab("song", null, "sample", null, false, null, draft = "fix:sample")
        assertContains(fix.await { it.tabChangedSinceDraft }.content, "[Outro]")
        fix.loadLatestVersion()
        assertEquals(tab.content, fix.await { !it.tabChangedSinceDraft && !it.isSavedDraft && "[Outro]" !in it.content }.content)
    }

    @Test
    fun aSongThatFailedToLoadIsTriedAgain() = runBlocking(Dispatchers.Default) {
        val app = SampleApp(onTabSaved = {}, onDraftsChanged = {})
        app.update(listOf(tab), emptyList(), signedInUid = "you", FontStyle.Modern, songLoadFails = true)
        val version = app.viewModels.createTab("song", "sample", null, null, false, null, null)
        version.await { it.songLoadFailed }
        version.retrySongDetails()
        assertEquals(tab.songName, version.await { !it.songLoadFailed && it.songName.isNotEmpty() }.songName)
    }
}
