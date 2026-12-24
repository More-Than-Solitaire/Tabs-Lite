package com.gbros.tabslite.ui.create

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What touching the visual tab editor does: a tap moves the cursor, and holding a chord drags it or opens its menu */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class DocumentEditorTouchTest {
    /** Shows the editor */
    @get:Rule
    val compose = createComposeRule()

    /** The lines the editor shows, with one chord above the "l" of "line" in the first */
    private val lines = listOf("first {ch:Am}line", "", "[Verse 2]", "second line")

    /** What the editor reported */
    private val actions = RecordedActions()

    /** The haptic feedback given */
    private val haptics = mutableListOf<HapticFeedbackType>()

    /** The editor's text field */
    private val field get() = compose.onNode(hasSetTextAction())

    /** The chord above the text, rather than the one in the bar */
    private val chord get() = compose.onAllNodesWithText("Am").onFirst()

    /** What the editor shows */
    private var state by mutableStateOf(DocumentEditorState(EditorContent.fromMarkup(lines.joinToString("\n")), selection = null, composition = null, focusRequest = 0))

    @Before
    fun showEditor() {
        val recordHaptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }
        compose.setContent {
            AppTheme {
                CompositionLocalProvider(LocalHapticFeedback provides recordHaptics) { DocumentEditor(state = state, actions = actions) }
            }
        }
    }

    @Test
    fun undoDoesntOpenTheKeyboard() {
        val cursor = DocSelection(DocPosition(0, 2))
        compose.runOnIdle { state = state.copy(selection = cursor, focusRequest = 1, cursorFromHistory = true) }
        field.assertIsNotFocused()
        compose.runOnIdle { state = state.copy(selection = cursor, focusRequest = 2, cursorFromHistory = false) }
        field.assertIsFocused()
    }

    @Test
    fun tappingAnywhereInTheTextMovesTheCursor() {
        for (line in lines.indices) for (heightInLine in listOf(0.2f, 0.8f)) {
            actions.cursor = null
            field.performTouchInput { click(Offset(2f, height / lines.size * (line + heightInLine))) }
            compose.waitForIdle()
            compose.onNodeWithText("Add chord").assertDoesNotExist()
            field.assertIsFocused()
            // the cursor is where it's already been told to be, so a second tap on a line reports nothing new
            if (heightInLine == 0.2f) assertEquals("line $line", listOf(0, 11, 12, 22)[line], actions.cursor)
        }
    }

    @Test
    fun tappingAChordMovesTheCursorToItsLetter() {
        chord.performTouchInput { click() }

        assertEquals(6, actions.cursor)
        field.assertIsFocused()
        compose.onNodeWithText("Change chord").assertDoesNotExist()
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun holdingAChordOpensItsMenu() {
        chord.performTouchInput { longClick() }

        compose.onNodeWithText("Change chord").assertIsDisplayed()
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
        assertEquals(null, actions.droppedAt)
    }

    @Test
    fun holdingAChordThenDraggingMovesIt() {
        chord.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(-width / 2f, 0f))
            moveBy(Offset(-width * 4f, 0f))
            up()
        }

        assertEquals(DocPosition(0, 0), actions.droppedAt)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
        compose.onNodeWithText("Change chord").assertDoesNotExist()
    }

    @Test
    fun draggingAChordWithoutHoldingItDoesNothing() {
        chord.performTouchInput {
            down(center)
            moveBy(Offset(-width * 4f, 0f))
            up()
        }

        assertEquals(null, actions.droppedAt)
        assertTrue(haptics.isEmpty())
        compose.onNodeWithText("Change chord").assertDoesNotExist()
    }

    @Test
    fun tappingBelowTheTextPutsTheCursorAtTheEnd() {
        field.performTouchInput { click(Offset(2f, height * 0.9f)) }
        assertFalse(actions.placedAtEnd)

        // the cursor's handle is a root of its own
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(width / 2f, height * 0.6f)) }
        assertTrue(actions.placedAtEnd)
    }

    /** Keeps where the cursor was put and a chord was dropped, and ignores everything else the editor reports */
    private class RecordedActions : IDocumentEditorActions {
        /** The offset in the text the cursor was last moved to, or null */
        var cursor: Int? = null

        /** Whether the cursor was sent to the end of the content */
        var placedAtEnd = false

        /** Where the chord was dropped, or null */
        var droppedAt: DocPosition? = null

        override fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?) {
            cursor = selection.start
        }
        override fun textCopied() {}
        override fun placeCursorAtEnd() {
            placedAtEnd = true
        }
        override fun addChordAtCursor(name: String) {}
        override fun renameChord(line: Int, chordIndex: Int, name: String) {}
        override fun moveChord(line: Int, chordIndex: Int, delta: Int) {}
        override fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition) {
            droppedAt = to
        }
        override fun removeChord(line: Int, chordIndex: Int) {}
        override fun insertSectionHeader(name: String) {}
        override fun insertTablature() {}
        override fun staffCellTapped(sectionIndex: Int, line: Int, column: Int) {}
        override fun fretPadKey(key: FretPadKey) {}
        override fun closeFretPad() {}
        override fun editStaffAsText(sectionIndex: Int) {}
        override fun deleteStaff(sectionIndex: Int) {}
        override fun changeStaffTuning(sectionIndex: Int, kind: NewTabKind, tuning: TabTuning?, wholeTab: Boolean) {}
        override fun undo() {}
        override fun redo() {}
    }
}
