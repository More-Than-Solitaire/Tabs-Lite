package com.gbros.tabslite.scenarios

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.gbros.tabslite.data.tab.DraftKind
import com.gbros.tabslite.data.tab.DraftSummary
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.testing.TestCreateTabScreen
import com.gbros.tabslite.ui.drafts.DraftsScreen
import com.gbros.tabslite.ui.drafts.DraftsUiState
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Several unfinished tabs at once: the list of them, and the other ways back to each */
@RunWith(RobolectricTestRunner::class)
class DraftsTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Draws the list of drafts */
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Writes [content] in this screen, saves it as a draft and closes it; the app's clock then moves on */
    private fun TestApp.saveDraft(screen: TestCreateTabScreen, content: String) {
        screen.state.shown()
        screen.typeContent(content)
        screen.saveDraft()
        assertTrue(screen.state.shown().draftSaved)
        close(screen)
        passHours(1)
    }

    @Test
    fun severalNewTabsAreKeptAndEachOpensWhereItWasLeft() = app.scenario {
        for (content in listOf("First", "Second", "Third")) {
            val screen = newCreateTab()
            assertEquals("a new tab starts blank", "", screen.state.shown().content)
            assertFalse(screen.state.shown().isSavedDraft)
            saveDraft(screen, content)
        }
        assertEquals(listOf("Third", "Second", "First"), drafts().map { it.firstLine })
        assertEquals(setOf(DraftKind.NewTab), drafts().map { it.kind }.toSet())

        // the one picked, not the last one
        val second = openDraft(drafts()[1])
        assertEquals("Second", second.state.shown().content)
        assertTrue(second.state.shown().isSavedDraft)
        saveDraft(second, "Second, and more")

        // the same draft, now the last edited
        assertEquals(listOf("Second, and more", "Third", "First"), drafts().map { it.firstLine })
        openDraft(drafts()[1]).run {
            state.shown()
            discardDraft()
        }
        settle()
        assertEquals(listOf("Second, and more", "First"), drafts().map { it.firstLine })
    }

    @Test
    fun severalNewVersionsOfATabAreKept() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "As it is")
        for (content in listOf("First", "Second")) {
            val screen = newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId)
            assertEquals("As it is", screen.state.shown().content)
            saveDraft(screen, content)
        }

        val drafts = drafts()
        assertEquals(listOf("Second", "First"), drafts.map { it.firstLine })
        assertEquals(setOf(Triple(DraftKind.NewVersion, "Wonderwall", "Oasis")), drafts.map { Triple(it.kind, it.songName, it.artistName) }.toSet())
        assertEquals("First", openDraft(drafts[1]).state.shown().content)
    }

    @Test
    fun aFixAndAChangeToTheUsersOwnTabHaveOneDraftEach() = app.scenario {
        signIn("alice")
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis", content = "As it is")
        val own = backend.addPrivateTab(songName = "Yesterday", author = "alice", content = "As it is")
        for (open in listOf({ newSuggestFix(wonderwall.songId, wonderwall.tabId) }, { newEditOwnTab(own.songId, own.tabId) })) {
            saveDraft(open(), "Changed")
            val again = open()
            assertEquals("Edit tab carries on from it", "Changed", again.state.shown().content)
            saveDraft(again, "Changed again")
        }

        assertEquals(listOf(DraftKind.OwnTab to "Changed again", DraftKind.Fix to "Changed again"), drafts().map { it.kind to it.firstLine })
        for (draft in drafts()) assertEquals("Changed again", openDraft(draft).state.shown().content)
    }

    @Test
    fun aDeletedDraftComesBackWithUndo() = app.scenario {
        saveDraft(newCreateTab(), "First")
        saveDraft(newCreateTab(), "Second")
        val before = drafts()

        val screen = newDrafts()
        screen.delete(before[1])
        assertEquals(listOf("Second"), screen.state.shown().drafts.map { it.firstLine })
        assertEquals(1, newHome().state.shown().draftCount)

        screen.undo()
        assertEquals("as it was, in its place", before, screen.state.shown().drafts)
        assertEquals("First", openDraft(before[1]).state.shown().content)
    }

    @Test
    fun undoKeepsADraftSavedSinceTheDeletedOne() = app.scenario {
        saveDraft(newCreateTab(), "Deleted")
        val screen = newDrafts()
        screen.delete(screen.state.shown().drafts.single())
        settle()
        saveDraft(newCreateTab(), "Saved since")

        screen.undo()
        assertEquals(listOf("Saved since", "Deleted"), screen.state.shown().drafts.map { it.firstLine })
    }

    @Test
    fun theMenuAndABlankNewTabSayHowManyDraftsThereAre() = app.scenario {
        assertEquals(0, newHome().state.shown().draftCount)
        assertEquals(0, newCreateTab().state.shown().draftsToOffer)
        saveDraft(newCreateTab(), "First")
        saveDraft(newCreateTab(), "Second")
        assertEquals(2, newHome().state.shown().draftCount)

        val blank = newCreateTab()
        assertEquals(2, blank.state.shown().draftsToOffer)
        blank.typeContent("Third")
        assertEquals("not once there's something to lose", 0, blank.state.shown().draftsToOffer)

        assertEquals(0, openDraft(drafts().first()).state.shown().draftsToOffer)
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        assertEquals(0, newSuggestFix(wonderwall.songId, wonderwall.tabId).state.shown().draftsToOffer)
    }

    @Test
    fun aSongsVersionMenuListsItsDrafts() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        val other = backend.addTab(songName = "Yesterday", artistName = "The Beatles")
        val tab = newTabScreen(wonderwall.tabId)
        assertEquals(emptyList<DraftSummary>(), tab.state.shown().drafts)

        saveDraft(newSuggestFix(wonderwall.songId, wonderwall.tabId), "A fix")
        saveDraft(newCreateTab(wonderwall.songId, startingTabId = wonderwall.tabId), "A version")
        saveDraft(newCreateTab(), "No song")
        saveDraft(newSuggestFix(other.songId, other.tabId), "Another song's")

        val listed = tab.state.shown().drafts
        assertEquals(listOf(DraftKind.NewVersion to "A version", DraftKind.Fix to "A fix"), listed.map { it.kind to it.firstLine })
        assertEquals("A version", openDraft(listed.first()).state.shown().content)
        assertEquals(listOf("Another song's"), newTabScreen(other.tabId).state.shown().drafts.map { it.firstLine })
    }

    @Test
    fun aDraftTooLongForTheSavedStateOpensAgainAfterTheProcessStops() = app.scenario {
        val long = List(5_000) { "Today is gonna be the day" }.joinToString("\n")
        saveDraft(newCreateTab(), "Another")
        val savedState = SavedStateHandle()
        val screen = newCreateTab(savedState = savedState)
        screen.typeContent(long)
        // as before signing in, which leaves the editor open
        screen.keepDraftForSignIn()
        screen.state.shown()

        val restored = newCreateTab(savedState = stopProcess(screen, savedState))
        assertTrue(restored.state.shown().isSavedDraft)
        assertEquals(long, restored.content)
        assertEquals(2, drafts().size)
    }

    @Test
    fun theListSaysWhatEachDraftIs() {
        val opened = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        val drafts = listOf(
            DraftSummary("new", songId = null, songName = "", artistName = "", firstLine = "Today is gonna be the day", editedAt = System.currentTimeMillis() - 3 * 60 * 60 * 1000),
            DraftSummary("fix:1", songId = "1", songName = "Yesterday", artistName = "The Beatles", firstLine = "All my troubles", editedAt = null),
        )
        compose.setContent {
            AppTheme {
                DraftsScreen(DraftsUiState(drafts), onOpen = { opened += it.editor }, onDelete = { deleted += it.editor }, onUserMessageShown = {}, onUserMessageAction = {}, onNavigateBack = {})
            }
        }

        compose.onNodeWithText("Today is gonna be the day", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("New tab · 3 hours ago", useUnmergedTree = true).assertIsDisplayed()
        // saved before dates were kept
        compose.onNodeWithText("Fix to a tab", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("No song picked yet", useUnmergedTree = true).performClick()
        compose.onNodeWithContentDescription("Delete draft: Yesterday · The Beatles").performClick()
        assertEquals(listOf("new"), opened)
        assertEquals(listOf("fix:1"), deleted)
    }
}
