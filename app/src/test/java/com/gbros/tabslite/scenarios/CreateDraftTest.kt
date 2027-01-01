package com.gbros.tabslite.scenarios

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import com.gbros.tabslite.testing.withRecordedReports
import com.gbros.tabslite.ui.create.CreateTabActions
import com.gbros.tabslite.ui.create.CreateTabContentScreen
import com.gbros.tabslite.ui.create.CreateTabNavigation
import com.gbros.tabslite.ui.create.CreateTabUiState
import com.gbros.tabslite.ui.create.DocumentEditorState
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.create.SubmitProblem
import com.gbros.tabslite.ui.create.TabLoad
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.common.Message
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the user writes on the create tab screen isn't lost: leaving asks first, and the draft outlives the app's
 * process
 */
@RunWith(RobolectricTestRunner::class)
class CreateDraftTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Draws the create tab screen in an activity, so a test can press Back. */
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun leavingOnlyAsksOnceSomethingChanged() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Intro]\n{ch:Em7} {ch:G}", capo = 2)

        val newTab = newCreateTab(wonderwall.songId)
        assertFalse(newTab.state.shown().hasUnsavedChanges)
        newTab.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        assertTrue(newTab.state.shown().hasUnsavedChanges)

        // what was filled in from the tab it starts from isn't a change
        val newVersion = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId)
        assertFalse(newVersion.state.shown().hasUnsavedChanges)
        newVersion.capoUpdated(3)
        assertTrue(newVersion.state.shown().hasUnsavedChanges)
        newVersion.capoUpdated(2)
        assertFalse(newVersion.state.shown().hasUnsavedChanges)

        val fix = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertFalse(fix.state.shown().hasUnsavedChanges)
        fix.summaryUpdated("Fixed a chord")
        assertTrue(fix.state.shown().hasUnsavedChanges)

        // an imported file would be lost
        val imported = newCreateTab(wonderwall.songId, importFile = { "[Em7]Today is gonna be the day" })
        assertTrue(imported.state.shown().hasUnsavedChanges)
    }

    @Test
    fun aSubmittedTabHasNothingToLose() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        assertTrue(screen.state.shown().hasUnsavedChanges)

        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertFalse(screen.state.shown().hasUnsavedChanges)
    }

    @Test
    fun backAndTheArrowAskBeforeDiscardingChanges() {
        var navigatedBack = 0
        val state = mutableStateOf(CreateTabUiState(hasUnsavedChanges = true))
        compose.setContent {
            AppTheme {
                CreateTabContentScreen(state = state.value, actions = NoActions, navigation = CreateTabNavigation(onBack = { navigatedBack++ }))
            }
        }

        // the arrow asks
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Save as a draft?").assertIsDisplayed()
        compose.onNodeWithText("Keep editing").performClick()
        assertEquals(0, navigatedBack)
        assertEquals(0, compose.onAllNodesWithText("Save as a draft?").fetchSemanticsNodes().size)

        // so does the system Back
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Save as a draft?").assertIsDisplayed()
        compose.onNodeWithText("Discard").performClick()
        assertEquals(1, navigatedBack)

        // with nothing changed, both leave at once
        state.value = CreateTabUiState(hasUnsavedChanges = false)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(2, navigatedBack)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText("Save as a draft?").fetchSemanticsNodes().size)
    }

    /** Draws the screen showing [state], calling [onClosePad] when it closes the fret pad. */
    private fun showScreen(state: () -> CreateTabUiState, onClosePad: () -> Unit) {
        val actions = object : CreateTabActions by NoActions {
            override fun closeFretPad() = onClosePad()
        }
        compose.setContent {
            AppTheme {
                CreateTabContentScreen(state = state(), actions = actions, navigation = CreateTabNavigation())
            }
        }
    }

    /** A new tab with a staff being written with the fret pad. */
    private val writingAStaff = CreateTabUiState(
        hasUnsavedChanges = true,
        editor = DocumentEditorState(
            content = EditorContent.fromMarkup("[tab]e|--0--|\nB|--1--|[/tab]"),
            selection = DocSelection(DocPosition(0, 2)),
            fretPadOpen = true,
        ),
    )

    @Test
    fun backClosesTheFretPadBeforeAskingToSave() {
        val state = mutableStateOf(writingAStaff)
        showScreen({ state.value }, onClosePad = { state.value = state.value.copy(editor = state.value.editor.copy(fretPadOpen = false)) })
        compose.onNodeWithText("Review and submit").assertDoesNotExist()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Save as a draft?").assertDoesNotExist()
        compose.onNodeWithText("Review and submit").assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Save as a draft?").assertIsDisplayed()
    }

    @Test
    fun openingThePreviewClosesTheFretPad() {
        val state = mutableStateOf(writingAStaff)
        showScreen({ state.value }, onClosePad = { state.value = state.value.copy(editor = state.value.editor.copy(fretPadOpen = false)) })
        // the first is the top bar's; the other is the editor's toolbar's
        compose.onAllNodesWithContentDescription("More")[0].performClick()
        compose.onNodeWithText("Import from a file").assertIsDisplayed()
        compose.onNodeWithText("Preview").performClick()
        compose.onNodeWithText("Review and submit").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun theFretPadIsBesideTheStaffOnAPhoneInLandscape() {
        showScreen({ writingAStaff }, onClosePad = {})
        val staff = compose.onNodeWithText("e|--0--|", substring = true).assertIsDisplayed().getBoundsInRoot()
        val pad = compose.onNodeWithText("Done").assertIsDisplayed().getBoundsInRoot()
        assertTrue("staff $staff, pad $pad", staff.right <= pad.left)
        compose.onNodeWithText("7").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun theStaffBeingWrittenIsScrolledIntoView() {
        val lyrics = List(30) { "Line $it" }.joinToString("\n")
        val content = EditorContent.fromMarkup("$lyrics\n[tab]e|--0--|\nB|--1--|[/tab]")
        showScreen({ CreateTabUiState(editor = DocumentEditorState(content = content, selection = DocSelection(DocPosition(30, 2)), fretPadOpen = true)) }, onClosePad = {})
        compose.onNodeWithText("e|--0--|", substring = true).assertIsDisplayed()
    }

    @Test
    fun theFretPadIsUnderTheStaffOnAPhoneInPortrait() {
        showScreen({ writingAStaff }, onClosePad = {})
        val staff = compose.onNodeWithText("e|--0--|", substring = true).assertIsDisplayed().getBoundsInRoot()
        val pad = compose.onNodeWithText("Done").assertIsDisplayed().getBoundsInRoot()
        assertTrue("staff $staff, pad $pad", staff.bottom <= pad.top)
    }

    @Test
    fun aDraftOfATabThatChangedOffersTheLatestVersion() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "Today is gona be the day", difficulty = "novice")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("Today is gonna be the day")
        screen.saveDraft()
        screen.state.shown()
        close(screen)

        // nobody changed it, so there's nothing to warn about
        val unchanged = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertFalse(unchanged.state.shown().tabChangedSinceDraft)
        close(unchanged)

        backend.replaceContent(wonderwall.tabId, "Today is gona be the day that")
        // offline, the draft opens without the warning
        backend.failure = FakeTabsBackend.Failure.Offline
        val offline = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertEquals("Today is gonna be the day", offline.state.shown().content)
        assertFalse(offline.state.shown().tabChangedSinceDraft)
        assertEquals(LoadingState.NotStarted, offline.state.shown().submissionStatus)
        close(offline)
        backend.failure = null

        val reopened = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        val shown = reopened.state.shown()
        assertTrue(shown.tabChangedSinceDraft)
        assertEquals("Today is gonna be the day", shown.content)
        // sending it anyway still works
        assertTrue(shown.canSubmit)

        reopened.loadLatestVersion()
        val latest = reopened.state.shown()
        assertEquals("Today is gona be the day that", latest.content)
        assertEquals(EditorContent.fromMarkup(latest.content), latest.editor.content)
        assertFalse(latest.tabChangedSinceDraft)
        assertFalse(latest.isSavedDraft)
        assertFalse(latest.hasUnsavedChanges)
        assertEquals(listOf(SubmitProblem.NothingChanged), latest.problems)
        close(reopened)

        // the draft is gone
        assertFalse(newSuggestFix(wonderwall.songId, wonderwall.tabId).state.shown().isSavedDraft)
    }

    @Test
    fun aDraftOfTheUsersOwnTabNoticesAChangeToo() = app.scenario {
        signIn("alice")
        val own = backend.addPrivateTab(songName = "Wonderwall", author = "alice", content = "Today is gona be the day")
        val screen = newEditOwnTab(own.songId, own.tabId)
        screen.typeContent("Today is gonna be the day")
        screen.saveDraft()
        screen.state.shown()
        close(screen)
        backend.replaceContent(own.tabId, "Changed on the website")

        assertTrue(newEditOwnTab(own.songId, own.tabId).state.shown().tabChangedSinceDraft)
    }

    @Test
    fun aDraftWrittenBeforeTheTabLoadedLoadsItAgain() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "Today is gona be the day", capo = 2, difficulty = "intermediate")
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        // written in an empty editor, it would replace the whole tab once that loaded
        screen.typeContent("Today is gonna be the day")
        assertEquals("", screen.state.shown().content)
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.saveDraft()
        screen.state.shown()
        close(screen)

        // still offline: sending it would replace the whole tab
        val offline = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertTrue(SubmitProblem.TabNotLoaded in offline.state.shown().problems)
        close(offline)

        backend.failure = null
        val reopened = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        val shown = reopened.state.shown()
        assertEquals("Today is gona be the day", shown.content)
        assertEquals(TabDifficulty.novice, shown.difficulty)
        // what the user hadn't written is filled in, which isn't a change to lose
        assertEquals(2, shown.capo)
        assertFalse(shown.hasUnsavedChanges)
        assertTrue(shown.canSubmit)
    }

    @Test
    fun aDraftSentWithoutAnAnswerIsNotAddedTwice() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        backend.failure = FakeTabsBackend.Failure.AnswerLost
        screen.submitTab()
        screen.state.shown()
        screen.saveDraft()
        screen.state.shown()
        close(screen)

        backend.failure = null
        val reopened = openDraft(drafts().single())
        reopened.state.shown()
        reopened.submitTab()
        assertEquals(LoadingState.Success, reopened.state.shown().submissionStatus)
        assertEquals(1, backend.tabsOf("Wonderwall").count { it.tabId != wonderwall.tabId })
    }

    @Test
    fun aSavedDraftSentWithoutAnAnswerIsNotAddedTwice() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)
        screen.saveDraft()
        screen.state.shown()
        close(screen)

        // sent as it was saved, so leaving doesn't ask to save it again
        val sent = openDraft(drafts().single())
        sent.state.shown()
        backend.failure = FakeTabsBackend.Failure.AnswerLost
        sent.submitTab()
        assertFalse(sent.state.shown().hasUnsavedChanges)
        close(sent)

        backend.failure = null
        val reopened = openDraft(drafts().single())
        reopened.state.shown()
        reopened.submitTab()
        assertEquals(LoadingState.Success, reopened.state.shown().submissionStatus)
        assertEquals(1, backend.tabsOf("Wonderwall").count { it.tabId != wonderwall.tabId })
    }

    @Test
    fun aSavedDraftOpensWhenItsPicked() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Intro]\n{ch:Em7} {ch:G}", capo = 2)
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.capoUpdated(2)
        screen.saveDraft()
        assertTrue(screen.state.shown().draftSaved)
        assertFalse(screen.state.shown().hasUnsavedChanges)
        close(screen)

        // only for what it was saved for
        assertEquals("", newCreateTab().also { it.state.shown() }.content)
        assertEquals("[Intro]\n{ch:Em7} {ch:G}", newSuggestFix(wonderwall.songId, wonderwall.tabId).also { it.state.shown() }.content)

        // nor for another tab of the same song
        assertEquals("", newCreateTab(wonderwall.songId).also { it.state.shown() }.content)

        val reopened = openDraft(drafts().single())
        val shown = reopened.state.shown()
        assertTrue(shown.isSavedDraft)
        assertFalse(shown.draftSaved)
        assertEquals("[Verse]\n{ch:Em7}Today is gonna be the day", reopened.content)
        assertEquals(TabDifficulty.novice, shown.difficulty)
        assertEquals(2, shown.capo)
        assertEquals("Wonderwall", shown.songName)
        // leaving it as it was saved loses nothing
        assertFalse(shown.hasUnsavedChanges)
        reopened.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day that")
        assertTrue(reopened.state.shown().hasUnsavedChanges)

        // it's finished with once the tab is submitted
        reopened.tuningUpdated(TabTuning.Standard)
        reopened.submitTab()
        assertEquals(LoadingState.Success, reopened.state.shown().submissionStatus)
        assertEquals(emptyList<DraftSummary>(), drafts())
    }

    @Test
    fun savingWithTheKeyboardStaysInTheEditor() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val editor = newCreateTab(wonderwall.songId)
        editor.saveDraftInPlace()
        settle()
        assertEquals("nothing is written yet", null, editor.state.shown().userMessage)

        editor.typeContent("[Verse]\nToday")
        editor.saveDraftInPlace()
        settle()
        assertEquals(Message.TabDraftSaved, editor.state.shown().userMessage?.message)
        assertFalse(editor.state.shown().draftSaved)
        assertFalse(editor.state.shown().hasUnsavedChanges)

        // saving again changes the same draft
        editor.typeContent("[Verse]\nToday is")
        editor.saveDraftInPlace()
        settle()
        assertEquals("[Verse]\nToday is", openDraft(drafts().single()).also { it.state.shown() }.content)
    }

    @Test
    fun aDraftKeptInTheBackgroundIsStillAskedAbout() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val editor = newCreateTab(wonderwall.songId)
        editor.keepDraftInBackground()
        settle()
        assertEquals("nothing is written yet", emptyList<DraftSummary>(), drafts())

        editor.typeContent("[Verse]\nToday")
        editor.keepDraftInBackground()
        settle()
        assertEquals("[Verse]\nToday", openDraft(drafts().single()).also { it.state.shown() }.content)
        assertEquals(null, editor.state.shown().userMessage)
        assertFalse(editor.state.shown().draftSaved)
        assertTrue("the user hasn't said to keep it", editor.state.shown().hasUnsavedChanges)

        editor.discardDraft()
        settle()
        assertEquals(emptyList<DraftSummary>(), drafts())
    }

    @Test
    fun aDraftKeptInTheBackgroundGoesWhenItsChangesAreUndone() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val editor = newCreateTab(wonderwall.songId)
        editor.typeContent("Today")
        editor.keepDraftInBackground()
        settle()
        assertEquals(1, drafts().size)

        editor.writeInEditor("")
        settle()
        assertFalse(editor.state.shown().hasUnsavedChanges)
        assertFalse(editor.state.shown().isSavedDraft)
        assertEquals(emptyList<DraftSummary>(), drafts())

        // and again for what's written next, which the user then saves
        editor.typeContent("Today is")
        editor.keepDraftInBackground()
        editor.saveDraftInPlace()
        editor.writeInEditor("")
        settle()
        assertEquals("Today is", drafts().single().firstLine)
    }

    @Test
    fun undoingWhatWasKeptInTheBackgroundPutsBackTheUsersOwnDraft() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val first = newCreateTab(wonderwall.songId)
        first.typeContent("Mine")
        first.saveDraft()
        first.state.shown()
        close(first)

        // back to the draft as the user saved it, and to nothing written at all
        for (undo in listOf<(TestCreateTabScreen) -> Unit>({ while (it.state.shown().editor.canUndo) it.undo() }, { it.writeInEditor("") })) {
            val editor = openDraft(drafts().single())
            editor.state.shown()
            editor.typeContent("Changed")
            editor.keepDraftInBackground()
            settle()
            editor.typeContent("Changed again")
            editor.keepDraftInBackground()
            settle()
            assertEquals("Changed again", drafts().single().firstLine)

            undo(editor)
            settle()
            assertFalse(editor.state.shown().hasUnsavedChanges)
            assertEquals("Mine", drafts().single().firstLine)
            close(editor)
        }
    }

    @Test
    fun aDiscardedDraftIsForgotten() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n{ch:Em7}Today is gona be the day", difficulty = "novice")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.saveDraft()
        screen.state.shown()
        close(screen)

        val reopened = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertTrue(reopened.state.shown().isSavedDraft)
        assertTrue(reopened.state.shown().canSubmit)
        reopened.discardDraft()
        settle()
        close(reopened)

        val fresh = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        assertFalse(fresh.state.shown().isSavedDraft)
        assertEquals("[Verse]\n{ch:Em7}Today is gona be the day", fresh.content)
    }

    @Test
    fun aDraftThatCantBeReadIsReportedAndKept() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "Today is gona be the day", difficulty = "novice")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("Today is gonna be the day")
        screen.saveDraft()
        screen.state.shown()
        close(screen)
        damage(drafts().single())

        withRecordedReports { reports ->
            val reopened = newSuggestFix(wonderwall.songId, wonderwall.tabId)
            val shown = reopened.state.shown()
            assertEquals("Today is gona be the day", shown.content)
            assertFalse(shown.isSavedDraft)
            assertEquals(listOf("create_tab.read_draft"), reports.exceptions.map { it.tags["what"] })

            // what's written instead is saved beside it, not over it
            reopened.typeContent("Today is going to be the day")
            reopened.saveDraft()
            reopened.state.shown()
        }
        assertEquals(listOf("Today is going to be the day", "Today is gonna be the day"), drafts().map { it.firstLine })
    }

    @Test
    fun aDraftThatCantBeReadOnceItsTabIsSentIsKept() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "Today is gona be the day", difficulty = "novice")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("Today is gonna be the day")
        screen.saveDraft()
        screen.state.shown()

        backend.failure = FakeTabsBackend.Failure.Late
        screen.submitTab()
        screen.state.shown()
        damage(drafts().single())
        withRecordedReports { reports ->
            backend.failure = null
            assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
            assertEquals(listOf("create_tab.delete_draft"), reports.exceptions.map { it.tags["what"] })
        }
        // it may have more than what was sent
        assertEquals(1, drafts().size)
    }

    @Test
    fun aFileImportedIntoAFixOpensInsteadOfItsDraftAndKeepsIt() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("Something from last week")
        screen.saveDraft()
        screen.state.shown()
        close(screen)

        val imported = newSuggestFix(wonderwall.songId, wonderwall.tabId, importFile = { "[Em7]Today is gonna be the day" })
        assertFalse(imported.state.shown().isSavedDraft)
        assertEquals("{ch:Em7}Today is gonna be the day", imported.content.removePrefix("[tab]").removeSuffix("[/tab]"))
        imported.saveDraft()
        imported.state.shown()
        close(imported)

        assertEquals(listOf("Today is gonna be the day", "Something from last week"), drafts().map { it.firstLine })
    }

    @Test
    fun finishingAnImportedTabKeepsTheDraftOfAnother() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("Something from last week")
        screen.saveDraft()
        screen.state.shown()
        close(screen)

        val discarded = newCreateTab(wonderwall.songId, importFile = { "[Em7]Today is gonna be the day" })
        discarded.state.shown()
        discarded.discardDraft()
        settle()
        close(discarded)

        val submitted = newCreateTab(wonderwall.songId, importFile = { "[Em7]Today is gonna be the day" })
        submitted.state.shown()
        submitted.difficultyUpdated(TabDifficulty.novice)
        submitted.tuningUpdated(TabTuning.Standard)
        submitted.submitTab()
        assertEquals(LoadingState.Success, submitted.state.shown().submissionStatus)
        close(submitted)

        val reopened = openDraft(drafts().single())
        assertTrue(reopened.state.shown().isSavedDraft)
        assertEquals("Something from last week", reopened.content)
    }

    @Test
    fun savingAnImportedTabKeepsTheDraftOfAnother() = app.scenario {
        val screen = newCreateTab()
        screen.typeContent("Something from last week")
        screen.saveDraft()
        screen.state.shown()
        close(screen)

        val imported = newCreateTab(importFile = { "Today is gonna be the day" })
        imported.state.shown()
        imported.typeContent("Today is gonna be the day, imported")
        imported.saveDraft()
        imported.state.shown()
        // saved again, it's still one draft
        imported.typeContent("Today is gonna be the day, imported and changed")
        imported.saveDraft()
        assertTrue(imported.state.shown().isSavedDraft)
        close(imported)

        assertEquals(listOf("Today is gonna be the day, imported and changed", "Something from last week"), drafts().map { it.firstLine })
    }

    @Test
    fun theDraftOutlivesTheAppsProcess() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Intro]\n{ch:Em7} {ch:G}", capo = 2, versionDescription = "Played with a capo on 2")
        val savedState = SavedStateHandle()
        val screen = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId, savedState = savedState)
        screen.typeContent("[Intro]\n{ch:Em7} {ch:G} {ch:Dsus4}")
        screen.versionDescriptionUpdated("Played with a capo on 2, with the Dsus4")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.kindUpdated(NewTabKind.UkuleleTabs)
        screen.state.shown()

        val restoredState = stopProcess(screen, savedState)
        // nothing is loaded again: the draft has it all
        backend.failure = FakeTabsBackend.Failure.Offline
        val restored = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId, savedState = restoredState)

        val shown = restored.state.shown()
        assertEquals("[Intro]\n{ch:Em7} {ch:G} {ch:Dsus4}", restored.content)
        assertEquals("Played with a capo on 2, with the Dsus4", restored.description)
        assertEquals(TabDifficulty.novice, shown.difficulty)
        assertEquals(NewTabKind.UkuleleTabs, shown.kind)
        assertEquals(2, shown.capo)
        assertEquals("Wonderwall", shown.songName)
        assertTrue(shown.hasUnsavedChanges)
        assertEquals(LoadingState.NotStarted, shown.submissionStatus)
        // the visual editor shows it too
        assertEquals(EditorContent.fromMarkup(restored.content), shown.editor.content)
        restored.capoUpdated(2)
        assertTrue(restored.state.shown().hasUnsavedChanges)
    }

    @Test
    fun aDraftWhoseNewSongHasNoGenreAsksForTheSongAgain() = app.scenario {
        signIn("alice")
        val savedState = SavedStateHandle()
        val screen = newCreateTab(savedState = savedState)
        screen.newSongUpdated("First Song", "Brand New Band", SongGenre.Folk)
        screen.newSongPicked()
        screen.typeContent("[Verse]\n{ch:G}Hello")
        screen.state.shown()

        // as versions up to 5.0.7 saved it when no genre was picked
        val restoredState = stopProcess(screen, savedState)
        val draft = restoredState.get<String>("create_tab_draft")!!
        val withoutGenre = draft.replace("\"Folk\"", "\"Other\"")
        assertFalse(draft == withoutGenre)
        restoredState["create_tab_draft"] = withoutGenre
        val restored = newCreateTab(savedState = restoredState)

        assertEquals("[Verse]\n{ch:G}Hello", restored.content)
        val shown = restored.state.shown()
        assertTrue(SubmitProblem.NoSong in shown.problems)
        // what was typed for the song is kept, so only the genre is missing
        assertEquals("First Song", shown.songPicker.newSongName)
        assertEquals("Brand New Band", shown.songPicker.newSongArtist)
        assertFalse(shown.songPicker.canPickNewSong)
        restored.newSongUpdated("First Song", "Brand New Band", SongGenre.Folk)
        restored.newSongPicked()
        assertFalse(SubmitProblem.NoSong in restored.state.shown().problems)
    }

    /** Checks that the draft in [savedState] is [expected], whatever order its fields are in */
    private fun assertStored(expected: String, savedState: SavedStateHandle) =
        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(requireNotNull(savedState["create_tab_draft"])))

    @Test
    fun everyFieldOfADraftIsKept() = app.scenario {
        val saved = """{"editing":{"content":"Today","versionDescription":"Easier","summary":"Changed","type":"Tabs","kind":"BanjoTabs","instrumentId":"banjo",""" +
            """"difficulty":"novice","tuning":"BanjoDropC","capo":3,"songId":"12","newSongGenre":"Folk","newSongName":"First Song","newSongArtist":"Brand New Band"},""" +
            """"baseline":{"versionDescription":"Hard","summary":"Nothing","type":"Bass","kind":"BassTabs","instrumentId":"bass",""" +
            """"difficulty":"advanced","tuning":"BassDropD","capo":1,"songId":"34","newSongGenre":"Blues","newSongName":"Old Song","newSongArtist":"Old Band"},""" +
            """"baselineContent":"Yesterday","original":{"content":"","versionDescription":"As it was","difficulty":"intermediate","tuning":"DropC","capo":5},"originalContent":"Tomorrow",""" +
            """"songName":"First Song","artistName":"Brand New Band","newSongArtistId":"56","keepPrivate":false,"hasPendingFix":true,"replacesEarlierFix":true,""" +
            """"declinedReason":"Wrong key","isOwnTabPrivate":true,"wasPublished":true,"submitted":true,"createdTabId":"78","isSavedDraft":true,""" +
            """"unansweredTab":{"id":"90","songId":"12","isPrivate":true},"savedDraftEditor":"an editor","partlySent":true,"asSaved":true}"""
        // the unknown field is only gone once the draft was written again
        val savedState = SavedStateHandle(
            mapOf(
                "create_tab_draft" to saved.replaceFirst("{", """{"unknown":1,"""),
                "create_tab_unanswered" to """{"id":"90","songId":"12","isPrivate":true}""",
            )
        )
        val shown = newCreateTab(savedState = savedState).state.shown()

        assertEquals("First Song" to "Brand New Band", shown.songName to shown.artistName)
        assertFalse(shown.keepPrivate)
        assertTrue(shown.hasPendingFix)
        assertTrue(shown.replacesEarlierFix)
        assertEquals("Wrong key", shown.declinedReason)
        assertTrue(shown.isOwnTabPrivate)
        assertTrue(shown.wasPublished)
        assertEquals("78", shown.createdTabId)
        assertFalse(shown.canChangeSong)
        assertEquals(LoadingState.Success, shown.submissionStatus)
        assertStored(saved, savedState)
    }

    @Test
    fun aDraftFromBeforeTheNewerFieldsStillOpens() = app.scenario {
        // only what every version has written, with nothing left out for being the default
        fun draft(instrument: String) = """{"editing":{"content":"Today"$instrument},"baseline":{${instrument.removePrefix(",")}},"baselineContent":"","original":null,"originalContent":null,""" +
            """"songName":"Wonderwall","artistName":"Oasis","newSongArtistId":null,"keepPrivate":true,"hasPendingFix":false,"submitted":false,"createdTabId":null}"""
        val savedState = SavedStateHandle(mapOf("create_tab_draft" to draft(instrument = "")))
        val shown = newCreateTab(savedState = savedState).state.shown()

        assertEquals("Today", shown.content)
        assertEquals("Wonderwall" to "Oasis", shown.songName to shown.artistName)
        assertTrue(shown.keepPrivate)
        assertFalse(shown.hasPendingFix)
        assertFalse(shown.replacesEarlierFix)
        assertEquals(null, shown.declinedReason)
        assertFalse(shown.isOwnTabPrivate)
        assertFalse(shown.wasPublished)
        assertEquals(null, shown.createdTabId)
        assertTrue(shown.canChangeSong)
        assertFalse(shown.isSavedDraft)
        assertStored(draft(instrument = ""","instrumentId":"guitar""""), savedState)
    }

    @Test
    fun aNewVersionsDraftKeepsItsFormat() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        // drafts on devices have this format, so it must still open
        val saved = """{"editing":{"content":"Today","versionDescription":"Easier","summary":"Changed","type":"Tabs","kind":"BanjoTabs",""" +
            """"instrumentId":"banjo","difficulty":"novice","tuning":"DropD","capo":3,"songId":"${wonderwall.songId}"},""" +
            """"baseline":{"type":"Bass","kind":"BassTabs","instrumentId":"bass","difficulty":"advanced","tuning":"BassDropD","capo":1,"songId":"${wonderwall.songId}"},""" +
            """"baselineContent":"Yesterday","original":null,"originalContent":null,"songName":"Wonderwall","artistName":"Oasis",""" +
            """"newSongArtistId":null,"keepPrivate":false,"hasPendingFix":false,"submitted":false,"createdTabId":null}"""
        val savedState = SavedStateHandle(mapOf("create_tab_draft" to saved))
        val screen = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId, savedState = savedState)

        val shown = screen.state.shown()
        assertEquals("Today", shown.content)
        assertEquals("Easier", shown.versionDescription)
        assertEquals("Changed", shown.summary)
        assertEquals(TabType.Tabs, shown.type)
        assertEquals(NewTabKind.BanjoTabs, shown.kind)
        assertEquals("banjo", shown.instrumentId)
        assertEquals(TabDifficulty.novice, shown.difficulty)
        assertEquals(TabTuning.DropD, shown.tuning)
        assertEquals(3, shown.capo)
        assertFalse(shown.keepPrivate)
        assertTrue(shown.hasUnsavedChanges)
        // written again as it was read
        assertStored(saved, savedState)
    }

    @Test
    fun aNewSongsDraftKeepsItsFormat() = app.scenario {
        val saved = """{"editing":{"content":"Hello","instrumentId":"guitar","newSongGenre":"Folk","newSongName":"First Song","newSongArtist":"Brand New Band"},""" +
            """"baseline":{"instrumentId":"guitar"},"baselineContent":"","original":null,"originalContent":null,"songName":"First Song","artistName":"Brand New Band",""" +
            """"newSongArtistId":"12","keepPrivate":true,"hasPendingFix":false,"submitted":false,"createdTabId":null}"""
        val savedState = SavedStateHandle(mapOf("create_tab_draft" to saved))
        val shown = newCreateTab(savedState = savedState).state.shown()
        assertEquals("First Song" to "Brand New Band", shown.songName to shown.artistName)
        assertTrue(shown.songIsNew)
        assertEquals("guitar", shown.instrumentId)
        assertStored(saved, savedState)
    }

    @Test
    fun aFixsDraftKeepsItsFormat() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "Today", capo = 2, difficulty = "intermediate")
        val saved = """{"editing":{"content":"Today is","summary":"Added a word","instrumentId":"guitar","difficulty":"novice","tuning":"DropD","capo":4,"songId":"${wonderwall.songId}"},""" +
            """"baseline":{"instrumentId":"guitar","difficulty":"intermediate","tuning":"Standard","capo":2,"songId":"${wonderwall.songId}"},"baselineContent":"Today",""" +
            """"original":{"content":"","versionDescription":"","difficulty":"intermediate","tuning":"Standard","capo":2},"originalContent":null,""" +
            """"songName":"Wonderwall","artistName":"Oasis","newSongArtistId":null,"keepPrivate":true,"hasPendingFix":false,"submitted":false,"createdTabId":null}"""
        val savedState = SavedStateHandle(mapOf("create_tab_draft" to saved))
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId, savedState = savedState)
        val shown = screen.state.shown()
        assertEquals(TabDifficulty.novice, shown.difficulty)
        assertEquals(TabTuning.DropD, shown.tuning)
        assertEquals(4, shown.capo)
        assertTrue(shown.canSubmit)
        assertFalse(shown.tabChangedSinceDraft)
        assertStored(saved, savedState)
    }

    @Test
    fun aDraftFromBeforeInstrumentsWereKeptHasItsKinds() = app.scenario {
        // OtherTabs was saved as guitar, and a chords tab's instrument was its type's
        for ((fields, expected) in listOf(
            """"type":"Tabs","kind":"OtherTabs"""" to (NewTabKind.GuitarTabs to "guitar"),
            """"type":"Bass","kind":"BassTabs"""" to (NewTabKind.BassTabs to "bass"),
            """"type":"Ukulele"""" to (NewTabKind.Chords to "ukulele"),
        )) {
            val saved = """{"editing":{"content":"Hello",$fields},"baseline":{},"baselineContent":"","original":null,"originalContent":null,"songName":"","artistName":"",""" +
                """"newSongArtistId":null,"keepPrivate":true,"hasPendingFix":false,"submitted":false,"createdTabId":null}"""
            val shown = newCreateTab(savedState = SavedStateHandle(mapOf("create_tab_draft" to saved))).state.shown()
            assertEquals("Hello", shown.content)
            assertEquals(expected, shown.kind to shown.instrumentId)
        }
    }

    @Test
    fun anUntouchedSavedDraftHasNothingToLoseAfterTheProcessStops() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val first = newCreateTab(wonderwall.songId)
        first.typeContent("[Verse]\n{ch:Em7}Today")
        first.saveDraft()
        first.state.shown()
        close(first)
        val savedState = SavedStateHandle()
        val reopened = openDraft(drafts().single(), savedState = savedState)
        assertFalse(reopened.state.shown().hasUnsavedChanges)

        val restoredState = stopProcess(reopened, savedState)
        val restored = newCreateTab(wonderwall.songId, savedState = restoredState)
        assertTrue(restored.state.shown().isSavedDraft)
        assertFalse(restored.state.shown().hasUnsavedChanges)

        restored.typeContent("[Verse]\n{ch:Em7}Today is")
        assertTrue(restored.state.shown().hasUnsavedChanges)
        val changed = newCreateTab(wonderwall.songId, savedState = stopProcess(restored, restoredState))
        assertTrue(changed.state.shown().hasUnsavedChanges)
    }

    @Test
    fun aFixsDraftStillKnowsWhatChanged() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n{ch:Em7}Today is gona be the day", capo = 2, difficulty = "intermediate")
        val savedState = SavedStateHandle()
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId, savedState = savedState)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.state.shown()

        val restored = newSuggestFix(wonderwall.songId, wonderwall.tabId, savedState = stopProcess(screen, savedState))
        assertEquals("[Verse]\n{ch:Em7}Today is gonna be the day", restored.content)
        assertTrue(restored.state.shown().canSubmit)

        // changed back to the tab as it is: nothing to send, or to lose
        restored.typeContent("[Verse]\n{ch:Em7}Today is gona be the day")
        assertEquals(listOf(SubmitProblem.NothingChanged), restored.state.shown().problems)
        assertFalse(restored.state.shown().hasUnsavedChanges)
    }

    @Test
    fun aTabThatFailedToLoadIsLoadedAgainAfterTheProcessStops() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n{ch:Em7}Today is gona be the day", capo = 2, difficulty = "intermediate")
        backend.failure = FakeTabsBackend.Failure.Offline
        val savedState = SavedStateHandle()
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId, savedState = savedState)
        assertTrue(screen.state.shown().submissionStatus is LoadingState.Error)

        val restoredState = stopProcess(screen, savedState)
        backend.failure = null
        val restored = newSuggestFix(wonderwall.songId, wonderwall.tabId, savedState = restoredState)

        assertEquals("[Verse]\n{ch:Em7}Today is gona be the day", restored.content)
        assertEquals(listOf(SubmitProblem.NothingChanged), restored.state.shown().problems)
    }

    @Test
    fun anUntouchedScreenOpensAsNewAfterTheProcessStops() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Intro]\n{ch:Em7} {ch:G}")
        val savedState = SavedStateHandle()
        val screen = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId, savedState = savedState)
        screen.state.shown()
        // typed and changed back: nothing to keep
        screen.typeContent("Something else")
        screen.state.shown()
        screen.typeContent("[Intro]\n{ch:Em7} {ch:G}")
        screen.state.shown()

        assertTrue(stopProcess(screen, savedState).keys().isEmpty())
    }

    @Test
    fun anImportedFileIsNotImportedOverTheDraftAgain() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        var reads = 0
        val readFile: suspend () -> String = { reads++; "{capo: 4}\n[Em7]Today is gonna be the day" }
        val savedState = SavedStateHandle()
        val screen = newCreateTab(wonderwall.songId, importFile = readFile, savedState = savedState)
        screen.typeContent("[Em7]Today is gonna be the day, I said")
        screen.capoUpdated(5)
        screen.state.shown()

        val restored = newCreateTab(wonderwall.songId, importFile = readFile, savedState = stopProcess(screen, savedState))
        assertEquals("[Em7]Today is gonna be the day, I said", restored.content)
        assertEquals(5, restored.state.shown().capo)
        assertEquals(1, reads)
    }

    @Test
    fun nothingIsWrittenBeforeTheTabHasLoaded() = app.scenario {
        signIn("alice")
        val own = backend.addPrivateTab(songName = "Wonderwall", author = "alice", content = "Today is gona be the day")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "Today is gona be the day")
        // the new version first: it starts from the stored tab, if there is one
        val screens = listOf({ newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId) }, { newSuggestFix(wonderwall.songId, wonderwall.tabId) }, { newEditOwnTab(own.songId, own.tabId) })
        for (open in screens) {
            backend.failure = FakeTabsBackend.Failure.Late
            val screen = open()
            assertEquals(TabLoad.Loading, screen.state.shown().tabLoad)
            screen.typeContent("x")
            screen.insertSectionHeader("Chorus")
            screen.insertTablature()
            screen.addChordAtCursor("G")
            assertEquals("", screen.state.shown().content)

            backend.failure = null
            settle()
            val loaded = screen.state.shown()
            assertEquals(TabLoad.Done, loaded.tabLoad)
            assertEquals("Today is gona be the day", loaded.content)
            assertFalse(loaded.editor.canUndo)
            screen.typeContent("Today is gonna be the day")
            assertEquals("Today is gonna be the day", screen.state.shown().content)
            close(screen)
        }
    }

    @Test
    fun aTabThatFailedToLoadCanBeLoadedAgain() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "Today is gona be the day")
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        val failed = screen.state.shown()
        assertEquals(TabLoad.Failed, failed.tabLoad)
        assertTrue(failed.submissionStatus is LoadingState.Error)

        backend.failure = null
        screen.retryTabLoad()

        val loaded = screen.state.shown()
        assertEquals(TabLoad.Done, loaded.tabLoad)
        assertEquals(LoadingState.NotStarted, loaded.submissionStatus)
        assertEquals("Today is gona be the day", loaded.content)
        assertFalse(loaded.hasUnsavedChanges)
    }

    @Test
    fun aTabThatDidNotLoadOffersToTryAgainInPlaceOfTheEditor() {
        var retried = 0
        val actions = object : CreateTabActions by NoActions {
            override fun retryTabLoad() {
                retried++
            }
        }
        compose.setContent {
            AppTheme {
                CreateTabContentScreen(state = CreateTabUiState(tabLoad = TabLoad.Failed), actions = actions, navigation = CreateTabNavigation())
            }
        }
        compose.onNodeWithText("Tablature").assertDoesNotExist()
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, retried)
    }

    @Test
    fun chordsAfterTablatureGoOnALineBelowIt() = app.scenario {
        val screen = newCreateTab()
        screen.tuningUpdated(TabTuning.Standard)
        screen.writeInEditor("Intro")
        screen.insertTablature()
        screen.closeFretPad()

        screen.addChordAtCursor(" ")
        assertFalse("{ch:" in screen.content)
        screen.addChordAtCursor("G")
        screen.addChordAtCursor("C")

        val editor = screen.state.shown().editor
        // the word, 6 strings, and one line for both chords
        assertEquals(8, editor.content.lines.size)
        assertEquals(listOf("G", "C"), editor.content.usedChords)
        // past both, each with its room
        assertEquals(DocSelection(DocPosition(7, 6)), editor.selection)

        // undoing the first chord takes its line along
        screen.undo()
        screen.undo()
        assertEquals(7, screen.state.shown().editor.content.lines.size)
    }

    @Test
    fun whatIsTypedWhileAFileImportsIsKept() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val fileRead = CompletableDeferred<String>()
        val screen = newCreateTab(wonderwall.songId, importFile = { fileRead.await() })

        screen.typeContent("Started typing straight away")
        fileRead.complete("{capo: 4}\n[Em7]Today is gonna be the day")

        val shown = screen.state.shown()
        assertEquals("Started typing straight away", screen.content)
        // the rest the user hadn't changed is still filled in
        assertEquals(4, shown.capo)
    }

    @Test
    fun aSubmittedTabIsNotSubmittedAgain() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val screen = newCreateTab(wonderwall.songId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        screen.difficultyUpdated(TabDifficulty.novice)
        screen.tuningUpdated(TabTuning.Standard)

        // while it's submitting, and once it's done
        screen.submitTab()
        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        screen.submitTab()

        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
        assertEquals(2, backend.tabsOf("Wonderwall").size)
    }

    @Test
    fun aSongThatFailedToLoadCanBeLoadedAgain() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newCreateTab(wonderwall.songId)
        assertTrue(SubmitProblem.SongNotLoaded in screen.state.shown().problems)
        assertTrue(screen.state.shown().songLoadFailed)

        backend.failure = null
        screen.retrySongDetails()

        val shown = screen.state.shown()
        assertEquals("Wonderwall", shown.songName)
        assertFalse(shown.songLoadFailed)
        assertFalse(SubmitProblem.SongNotLoaded in shown.problems)
    }

    @Test
    fun aFixDoesNotWaitForTheSong() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "[Verse]\n{ch:Em7}Today is gona be the day", capo = 2, difficulty = "intermediate")
        newTabScreen(wonderwall.tabId).state.shown()  // saved on the device, so it opens offline

        backend.failure = FakeTabsBackend.Failure.Offline
        val screen = newSuggestFix(wonderwall.songId, wonderwall.tabId)
        screen.typeContent("[Verse]\n{ch:Em7}Today is gonna be the day")
        assertEquals("", screen.state.shown().songName)
        assertTrue(screen.state.shown().canSubmit)

        backend.failure = null
        screen.summaryUpdated("Fixed a typo")
        screen.submitTab()
        assertEquals(LoadingState.Success, screen.state.shown().submissionStatus)
    }
}

/**
 * Actions that do nothing, for drawing the screen from a hand-built state
 */
private val NoActions = Proxy.newProxyInstance(CreateTabActions::class.java.classLoader, arrayOf(CreateTabActions::class.java)) { proxy, method, args ->
    when (method.name) {
        "hashCode" -> System.identityHashCode(proxy)
        "equals" -> proxy === args?.firstOrNull()
        "toString" -> "NoActions"
        else -> null
    }
} as CreateTabActions
