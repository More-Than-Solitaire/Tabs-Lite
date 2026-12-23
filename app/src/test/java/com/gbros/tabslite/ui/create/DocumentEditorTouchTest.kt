package com.gbros.tabslite.ui.create

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What touching the visual tab editor's text does: move the cursor, or add a chord above a word */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class DocumentEditorTouchTest {
    /** Shows the editor */
    @get:Rule
    val compose = createComposeRule()

    /** The lines the editor shows */
    private val lines = listOf("first line", "", "[Verse 2]", "second line")

    /** The editor's text field */
    private val field get() = compose.onNode(hasSetTextAction())

    @Before
    fun showEditor() {
        val state = DocumentEditorState(EditorContent.fromMarkup(lines.joinToString("\n")), selection = null, composition = null, focusRequest = 0)
        compose.setContent { AppTheme { DocumentEditor(state = state, actions = NoActions) } }
    }

    /** Just under the top of line [index], where its chords would be, a few letters in */
    private fun aboveLine(index: Int, height: Int): Offset = Offset(height / lines.size * 0.5f, height / lines.size * (index + 0.2f))

    @Test
    fun tappingAboveAHeadingMovesTheCursor() {
        field.performTouchInput { click(aboveLine(2, height)) }
        compose.onNodeWithText("Add chord").assertDoesNotExist()
        field.assertIsFocused()
    }

    @Test
    fun tappingAnEmptyLineMovesTheCursor() {
        field.performTouchInput { click(aboveLine(1, height)) }
        compose.onNodeWithText("Add chord").assertDoesNotExist()
        field.assertIsFocused()
    }

    @Test
    fun tappingAboveAWordAddsAChord() {
        field.performTouchInput { click(aboveLine(3, height)) }
        compose.onNodeWithText("Add chord").assertIsDisplayed()
    }

    @Test
    fun longPressingAboveAWordDoesNotAddAChord() {
        field.performTouchInput { longClick(aboveLine(3, height)) }
        compose.onNodeWithText("Add chord").assertDoesNotExist()
    }

    /** Ignores everything the editor reports */
    private object NoActions : IDocumentEditorActions {
        override fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?) {}
        override fun textCopied() {}
        override fun addChord(line: Int, column: Int, name: String) {}
        override fun addChordAtCursor(name: String) {}
        override fun renameChord(line: Int, chordIndex: Int, name: String) {}
        override fun moveChord(line: Int, chordIndex: Int, delta: Int) {}
        override fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition) {}
        override fun removeChord(line: Int, chordIndex: Int) {}
        override fun insertSectionHeader(name: String) {}
        override fun insertTablature() {}
        override fun staffCellTapped(sectionIndex: Int, line: Int, column: Int) {}
        override fun fretPadKey(key: FretPadKey) {}
        override fun closeFretPad() {}
        override fun editStaffAsText(sectionIndex: Int) {}
        override fun deleteStaff(sectionIndex: Int) {}
    }
}
