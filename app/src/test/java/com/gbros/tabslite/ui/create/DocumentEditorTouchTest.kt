package com.gbros.tabslite.ui.create

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.performTouchInput
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.ChordPlace
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.HardwareKeyEvents
import com.gbros.tabslite.utilities.KeyboardFocus
import com.gbros.tabslite.utilities.KeyboardShortcutHelp
import com.gbros.tabslite.utilities.NoSearchShortcut
import android.view.KeyEvent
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

/** What touching the visual tab editor does: a tap moves the cursor, and holding a chord drags or selects it */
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
                CompositionLocalProvider(LocalHapticFeedback provides recordHaptics) {
                    var display by rememberFretPadDisplay()
                    NoSearchShortcut()
                    DocumentEditor(state = state, actions = actions, fretPadDisplay = display, onFretPadDisplayChange = { display = it })
                }
            }
        }
    }

    @Test
    fun aKeyboardWritesInTheStaffAndUndoesWhileTheFretPadIsOpen() {
        fun press(keyCode: Int, meta: Int = 0) = compose.runOnIdle { HardwareKeyEvents.dispatch(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, meta)) }
        assertFalse(press(KeyEvent.KEYCODE_7))
        compose.runOnIdle { state = state.copy(fretPadOpen = true) }
        for (key in listOf(KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_INSERT)) assertTrue(press(key))
        assertTrue(press(KeyEvent.KEYCODE_BACKSLASH, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON))
        assertFalse(press(KeyEvent.KEYCODE_Q))
        val written = listOf(FretPadKey.Digit(7), FretPadKey.Symbol('h'), FretPadKey.Right, FretPadKey.Clear, FretPadKey.InsertColumn, FretPadKey.Bar)
        assertEquals(written, actions.padKeys)
        assertTrue(press(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON))
        assertEquals(1, actions.undos)
    }

    @Test
    fun aKeyboardHidesTheFretPadUntilItsAskedFor() {
        val pad = compose.onNodeWithContentDescription("Insert column")
        val message = compose.onNodeWithText("Keyboard detected, fret pad hidden")
        fun type() = compose.runOnIdle { KeyboardFocus.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_7)) }
        compose.runOnIdle { state = state.copy(fretPadOpen = true) }
        pad.assertExists()
        message.assertDoesNotExist()
        type()
        pad.assertDoesNotExist()
        compose.onNodeWithText("Show").performClick()
        type()
        pad.assertExists()
        message.assertDoesNotExist()
    }

    @Test
    fun closingTheMessageLeavesTheFretPadHidden() {
        compose.runOnIdle {
            state = state.copy(fretPadOpen = true)
            KeyboardFocus.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_7))
        }
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("Keyboard detected, fret pad hidden").assertDoesNotExist()
        compose.onNodeWithContentDescription("Insert column").assertDoesNotExist()
        compose.onNodeWithText("Tablature").assertExists()
    }

    @Test
    fun searchHasNoShortcutInTheEditor() {
        // taken, so nothing opens over the tab
        for (key in listOf(KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_K)) {
            assertTrue(compose.runOnIdle { HardwareKeyEvents.dispatch(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, 0, KeyEvent.META_CTRL_ON)) })
        }
        compose.runOnIdle { KeyboardShortcutHelp.showList() }
        assertFalse(KeyboardShortcutHelp.shownList!!.flatMap { it.shortcuts }.any { it.label == R.string.app_action_description_search })
        KeyboardShortcutHelp.closeList()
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
        assertEquals(ChordPlace(0, 0), actions.selected)
        field.assertIsFocused()
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun holdingAChordSelectsIt() {
        chord.performTouchInput { longClick() }

        assertEquals(ChordPlace(0, 0), actions.selected)
        assertEquals(6, actions.cursor)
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
        assertEquals(null, actions.selected)
    }

    /** A place in the field [right] dp past the chord's right edge, at the height of the chord */
    private fun beside(right: Float): Offset {
        val density = compose.density.density
        val chordBounds = chord.fetchSemanticsNode().boundsInRoot
        val fieldBounds = field.fetchSemanticsNode().boundsInRoot
        return Offset(chordBounds.right + right * density, chordBounds.center.y) - fieldBounds.topLeft
    }

    @Test
    fun holdingJustBesideAChordSelectsItRatherThanAWord() {
        val place = beside(15f)
        field.performTouchInput { longClick(place) }

        assertEquals(ChordPlace(0, 0), actions.selected)
        assertEquals(6, actions.cursor)
        assertTrue(actions.selections.none { it.min != it.max })
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
    }

    @Test
    fun holdingJustBesideAChordThenDraggingMovesIt() {
        val place = beside(15f)
        field.performTouchInput {
            down(place)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveBy(Offset(-width / 10f, 0f)) }
            up()
        }

        assertEquals(DocPosition(0, 0), actions.droppedAt)
        assertTrue(actions.selections.none { it.min != it.max })
    }

    @Test
    fun tappingJustBesideAChordPutsTheCursorThere() {
        val place = beside(15f)
        field.performTouchInput { click(place) }
        compose.waitForIdle()

        assertTrue("cursor at ${actions.cursor}", actions.cursor!! > 6)
        assertEquals(null, actions.selected)
    }

    @Test
    fun holdingAWordAwayFromTheChordsSelectsIt() {
        field.performTouchInput { longClick(Offset(10f, height / lines.size * 3.8f)) }
        compose.waitForIdle()

        assertTrue("${actions.selections}", actions.selections.any { it.min == 22 && it.max == 28 })
        assertEquals(null, actions.selected)
    }

    @Test
    fun touchesOnAChordUseTheContentAsItIsNow() {
        val staff = "e|--0--|\nB|--1--|"
        fun show(markup: String) = compose.runOnIdle { state = state.copy(content = EditorContent.fromMarkup(markup), revision = state.revision + 1) }
        show("another {ch:Am}line entirely")
        chord.performTouchInput { click() }
        assertEquals("another line entirely", actions.text)
        assertEquals(8, actions.cursor)

        // the same text field, further down the document
        show("one\n$staff\nsome {ch:Am}words")
        show("one\ntwo\nthree\n$staff\nsome {ch:Am}words")
        chord.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveBy(Offset(-width / 2f, 0f)) }
            up()
        }
        assertEquals(DocPosition(5, 0), actions.droppedAt)
    }

    @Test
    fun textCanBeTypedAfterAChordWasTappedHeldOrScrolledFrom() {
        val touches = listOf<TouchInjectionScope.() -> Unit>(
            { click() },
            {
                down(center)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
                repeat(10) { moveBy(Offset(-width / 2f, 0f)) }
                up()
            },
            { swipeUp() },
        )
        touches.forEachIndexed { i, touch ->
            chord.performTouchInput(touch)
            compose.waitForIdle()
            field.performTextInput("typed$i")
            assertTrue("after touch $i: ${actions.text}", "typed$i" in actions.text)
        }
    }

    @Test
    fun theBarMovesTheSelectedChordUntilItsClosed() {
        compose.runOnIdle { state = state.copy(selection = DocSelection(DocPosition(0, 6)), selectedChord = ChordPlace(0, 0)) }
        compose.onNodeWithContentDescription("Move right").performClick()
        assertEquals(1, actions.moved)
        compose.onNodeWithText("Tablature").assertDoesNotExist()

        compose.runOnIdle { state = state.copy(selectedChord = null) }
        compose.onNodeWithContentDescription("Move right").assertDoesNotExist()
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
        assertEquals(null, actions.selected)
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

        /** The text reported last */
        var text = ""

        /** Everything reported as selected, oldest first */
        val selections = mutableListOf<TextSelection>()

        /** Whether the cursor was sent to the end of the content */
        var placedAtEnd = false

        /** The chord selected last, or null */
        var selected: ChordPlace? = null

        /** How far the chord was moved with the bar */
        var moved = 0

        /** The fret pad's keys pressed, oldest first */
        val padKeys = mutableListOf<FretPadKey>()

        /** How many times Undo was pressed */
        var undos = 0

        /** Where the chord was dropped, or null */
        var droppedAt: DocPosition? = null

        override fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?) {
            cursor = selection.start
            selections += selection
            this.text = text
        }
        override fun textCopied() {}
        override fun placeCursorAtEnd() {
            placedAtEnd = true
        }
        override fun addChordAtCursor(name: String) {}
        override fun selectChord(line: Int, chordIndex: Int) {
            selected = ChordPlace(line, chordIndex)
        }
        override fun deselectChord() {
            selected = null
        }
        override fun renameChord(line: Int, chordIndex: Int, name: String) {}
        override fun moveChord(line: Int, chordIndex: Int, delta: Int) {
            moved += delta
        }
        override fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition) {
            droppedAt = to
        }
        override fun removeChord(line: Int, chordIndex: Int) {}
        override fun insertSectionHeader(name: String) {}
        override fun insertTablature() {}
        override fun staffCellTapped(sectionIndex: Int, line: Int, column: Int) {}
        override fun fretPadKey(key: FretPadKey) {
            padKeys += key
        }
        override fun closeFretPad() {}
        override fun editStaffAsText(sectionIndex: Int) {}
        override fun deleteStaff(sectionIndex: Int) {}
        override fun changeStaffTuning(sectionIndex: Int, kind: NewTabKind, tuning: TabTuning?, wholeTab: Boolean) {}
        override fun undo() {
            undos++
        }
        override fun redo() {}
    }
}
