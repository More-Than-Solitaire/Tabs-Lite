package com.gbros.tabslite.ui.common

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.data.tag.TagRepository.NewTag
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The chips of the tags a song can have */
@RunWith(RobolectricTestRunner::class)
class TagsDialogTest {
    /** Shows the dialog */
    @get:Rule
    val compose = createComposeRule()

    /** What Done changed, each time it changed something */
    private val changes = mutableListOf<TagRepository.Change>()

    /** Shows the dialog for songs that all have Easy, some of them Campfire and none Practice */
    private fun show() = compose.setContent {
        AppTheme {
            TagsDialog(
                checklist = TagChecklistUiState(
                    listOf("Easy", "Campfire", "Practice").mapIndexed { i, name -> SongTag(i + 1, name, dateCreated = 0) },
                    withAll = setOf(1),
                    withSome = setOf(2),
                ),
                onChange = { changes += it },
                onDismiss = {},
            )
        }
    }

    /** Types [text] in the field */
    private fun type(text: String) = compose.onNode(hasSetTextAction()).performTextInput(text)

    /** Taps the button or row that says [text] */
    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    @Test
    fun doneAddsTheTickedAndRemovesTheUnticked() {
        show()
        compose.onNodeWithText("Easy").assertIsOn().performClick()
        compose.onNodeWithText("Practice").assertIsOff().performClick()
        tap("Done")
        assertEquals(listOf(TagRepository.Change(add = setOf(3), remove = setOf(1))), changes)
    }

    @Test
    fun cancelAndNoChangesDoNothing() {
        show()
        tap("Practice")
        tap("Cancel")
        repeat(2) { tap("Easy") }
        // the test keeps the dialog open after Cancel, so this unticks it again
        tap("Practice")
        tap("Done")
        assertEquals(emptyList<Any>(), changes)
    }

    @Test
    fun aNewTagIsMadeOnlyWithDone() {
        show()
        type("Slow")
        compose.onNodeWithContentDescription("New tag").performClick()
        compose.onNodeWithContentDescription("Red").assertIsSelected()
        compose.onNodeWithContentDescription("Teal").performClick()
        tap("Create")
        compose.onNodeWithText("Slow").assertIsOn()
        // the text left in the field was meant to be added too
        type("Sad")
        tap("Done")
        assertEquals(listOf(TagRepository.Change(create = listOf(NewTag("Slow", TagColor.Teal.hex), NewTag("Sad", TagColor.Red.hex)))), changes)
    }

    @Test
    fun theFieldFiltersTheChips() {
        show()
        type("pr")
        compose.onNodeWithText("Practice").assertExists()
        compose.onNodeWithText("Easy").assertDoesNotExist()
        // there's already one of this name
        type("actice")
        compose.onNodeWithContentDescription("New tag").assertIsNotEnabled()
    }

    @Test
    fun typingATagsNameTicksIt() {
        show()
        type("practice")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithText("Practice").assertIsOn()
        type("campfire")
        tap("Done")
        assertEquals(listOf(TagRepository.Change(add = setOf(2, 3))), changes)
    }
}
