package com.gbros.tabslite.data.tab.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [EditorHistory]; `web/test/editorHistory.test.ts` has the same ones */
class EditorHistoryTest {

    /** An editor of text without chords, and the history of what was typed in it */
    private class Editor(
        /** The text it starts with, with the cursor after it */
        text: String = "",
    ) {
        /** The editor as it is now */
        var now = snapshot(text, text.length, text.length)

        /** What can be undone and redone */
        var history = EditorHistory()

        /** The text as it is now */
        val text: String get() = now.markup

        /** The offset of the cursor */
        private val cursor: Int get() = now.content.offsetIn(now.content.sections.first(), now.selection!!.end)

        /** The editor with [text], and what's from [start] to [end] selected */
        private fun snapshot(text: String, start: Int, end: Int) = EditorSnapshot(
            EditorContent(text.split('\n').map { DocLine(ChordLine(it), LineOrigin(0, inTab = true)) }),
            DocSelection(EditorContent.positionIn(text, 0, start), EditorContent.positionIn(text, 0, end)),
            text,
        )

        /** Selects from [start] to [end], or moves the cursor to [start] */
        fun select(start: Int, end: Int = start) {
            now = snapshot(text, start, end)
        }

        /** Replaces the [replaced] letters before the cursor with [inserted] */
        fun insert(inserted: String, replaced: Int = 0, isComposing: Boolean = false) {
            val start = cursor - replaced
            val after = snapshot(text.replaceRange(start, cursor, inserted), start + inserted.length, start + inserted.length)
            history = history.typed(now, after, isComposing)
            now = after
        }

        /** Types [letters] one at a time */
        fun type(letters: String) = letters.forEach { insert(it.toString()) }

        /** Presses backspace [times] times */
        fun backspace(times: Int) = repeat(times) { insert("", replaced = 1) }

        /** Undoes a step, and returns the text then */
        fun undo(): String {
            val (snapshot, then) = history.undo(now)!!
            now = snapshot
            history = then
            return text
        }

        /** Redoes a step, and returns the text then */
        fun redo(): String {
            val (snapshot, then) = history.redo(now)!!
            now = snapshot
            history = then
            return text
        }
    }

    @Test
    fun typingIsUndoneAWordAtATime() {
        val editor = Editor()
        editor.type("Today is\ngonna")
        assertEquals("Today is\n", editor.undo())
        assertEquals("Today is", editor.undo())
        assertEquals("Today ", editor.undo())
        assertEquals("", editor.undo())
        assertFalse(editor.history.canUndo)
        assertNull(editor.history.undo(editor.now))

        assertEquals("Today ", editor.redo())
        assertEquals("Today is", editor.redo())
    }

    @Test
    fun repeatedLettersStayInTheirWord() {
        val editor = Editor("aaa")
        editor.select(1)
        editor.type("aaa")
        assertEquals("aaa", editor.undo())
        editor.backspace(1)
        assertEquals("aaa", editor.undo())
    }

    @Test
    fun aRunOfBackspacesIsUndoneAtOnce() {
        val editor = Editor("Today is gonna")
        editor.backspace(8)
        editor.type("was")
        assertEquals("Today ", editor.undo())
        assertEquals("Today is gonna", editor.undo())
        assertFalse(editor.history.canUndo)
    }

    @Test
    fun movingTheCursorStartsAnotherStep() {
        val editor = Editor("one two")
        editor.type("s")
        editor.select(3)
        editor.type("s")
        assertEquals("one twos", editor.undo())
        assertEquals("one two", editor.undo())
    }

    @Test
    fun aPasteIsAStepOfItsOwn() {
        val editor = Editor()
        editor.type("a")
        editor.insert("bcd")
        editor.type("e")
        assertEquals("abcd", editor.undo())
        assertEquals("a", editor.undo())
    }

    @Test
    fun typingOverASelectionIsUndoneWithTheWord() {
        val editor = Editor("one two")
        editor.select(4, 7)
        val before = editor.now
        val typed = EditorSnapshot(EditorContent(listOf(DocLine(ChordLine("one t"), LineOrigin(0, inTab = true)))), DocSelection(DocPosition(0, 5)), "one t")
        editor.history = editor.history.typed(before, typed, isComposing = false)
        editor.now = typed
        editor.type("en")
        assertEquals("one ten", editor.text)
        assertEquals("one two", editor.undo())
        assertEquals(before.selection, editor.now.selection)
    }

    @Test
    fun wordsTheKeyboardWritesOrCorrectsAreOneStepEach() {
        val editor = Editor()
        editor.insert("t", isComposing = true)
        editor.insert("te", replaced = 1, isComposing = true)
        editor.insert("teh", replaced = 2, isComposing = true)
        // corrected as the space is typed
        editor.insert("the", replaced = 3, isComposing = true)
        editor.insert(" ")
        // swiped
        editor.insert("day", isComposing = true)
        editor.insert(" that", isComposing = true)
        assertEquals("the day", editor.undo())
        assertEquals("the ", editor.undo())
        assertEquals("", editor.undo())
    }

    @Test
    fun correctingAWordsFirstLetterStaysInItsStep() {
        val editor = Editor("so ")
        editor.insert("i", isComposing = true)
        editor.insert("I", replaced = 1, isComposing = true)
        assertEquals("so ", editor.undo())
    }

    @Test
    fun anEditForgetsWhatWasUndone() {
        val editor = Editor()
        editor.type("a b")
        editor.undo()
        assertTrue(editor.history.canRedo)
        editor.type("c")
        assertFalse(editor.history.canRedo)
        // typing after an undo doesn't join what was typed before it
        assertEquals("a ", editor.undo())
    }

    @Test
    fun onlyTheLastEditsAreKept() {
        val editor = Editor()
        repeat(EditorHistory.MAX_STEPS + 5) { editor.insert("paste ") }
        var undone = 0
        while (editor.history.canUndo) {
            editor.undo()
            undone++
        }
        assertEquals(EditorHistory.MAX_STEPS, undone)
        assertEquals("paste ".repeat(5), editor.text)
    }
}
