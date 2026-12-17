package com.gbros.tabslite.ui.create

import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorContent

/**
 * A range of characters in a text field, from [start] to [end] (exclusive). A selection made backwards has [start]
 * after [end]; an empty one is the cursor.
 */
data class TextSelection(val start: Int, val end: Int = start) {
    val min: Int get() = minOf(start, end)
    val max: Int get() = maxOf(start, end)
}

/**
 * What the visual editor shows: the content, where the cursor is, and the text the keyboard is composing.
 * [focusRequest] goes up whenever the cursor should take the focus. While [fretPadOpen], the fret pad writes in the
 * staff with the cursor; [staffAsText] shows that staff as text to type in instead.
 *
 * The screen keeps what each text field shows itself, so typing never waits on the ViewModel, and takes [content],
 * [selection] and [composition] again when [revision] goes up: the ViewModel changed them, rather than just taking
 * in what was typed.
 */
data class DocumentEditorState(
    val content: EditorContent = EditorContent.fromMarkup(""),
    val selection: DocSelection? = null,
    val composition: TextSelection? = null,
    val focusRequest: Int = 0,
    val fretPadOpen: Boolean = false,
    val staffAsText: Boolean = false,
    val revision: Int = 0,
)

/**
 * What the visual tab editor can do to the content
 */
interface IDocumentEditorActions {
    /**
     * The text field showing the section at [sectionIndex] changed: its [text], or just where the cursor is ([selection]).
     * [composition] is the text the keyboard is still composing, if any.
     */
    fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?)
    fun addChord(line: Int, column: Int, name: String)

    /**
     * Put a chord above the character after the cursor
     */
    fun addChordAtCursor(name: String)
    fun renameChord(line: Int, chordIndex: Int, name: String)
    fun moveChord(line: Int, chordIndex: Int, delta: Int)

    /**
     * A chord was dragged to [to]
     */
    fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition)
    fun removeChord(line: Int, chordIndex: Int)

    /**
     * Start a new section such as `[Chorus]` at the cursor
     */
    fun insertSectionHeader(name: String)

    /**
     * Add an empty staff of tablature below the line with the cursor, once a tuning is chosen
     */
    fun insertTablature()

    /**
     * A cell of the staff at [sectionIndex] was tapped: [line] of the staff, [column] characters in
     */
    fun staffCellTapped(sectionIndex: Int, line: Int, column: Int)
    fun fretPadKey(key: FretPadKey)
    fun closeFretPad()

    /**
     * Type in the staff at [sectionIndex] as plain text instead of with the fret pad
     */
    fun editStaffAsText(sectionIndex: Int)
    fun deleteStaff(sectionIndex: Int)
}

/**
 * A key on the fret pad, which writes in a staff of tablature
 */
sealed interface FretPadKey {
    data class Digit(val digit: Int) : FretPadKey
    data class Symbol(val symbol: Char) : FretPadKey
    data object Clear : FretPadKey
    data object Left : FretPadKey
    data object Right : FretPadKey
    data object Up : FretPadKey
    data object Down : FretPadKey
    data object InsertColumn : FretPadKey
    data object DeleteColumn : FretPadKey
    data object Bar : FretPadKey
}
