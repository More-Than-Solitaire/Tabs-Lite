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
 * The screen keeps what each text field shows itself, so typing never waits on the ViewModel, and takes [content],
 * [selection] and [composition] again when [revision] goes up.
 */
data class DocumentEditorState(
    val content: EditorContent = EditorContent.fromMarkup(""),
    val selection: DocSelection? = null,
    val composition: TextSelection? = null,
    /** Goes up whenever the cursor should take the focus */
    val focusRequest: Int = 0,
    val fretPadOpen: Boolean = false,
    val staffAsText: Boolean = false,
    val revision: Int = 0,
)

interface IDocumentEditorActions {
    fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?)
    fun addChord(line: Int, column: Int, name: String)

    /** Puts it above the character after the cursor */
    fun addChordAtCursor(name: String)
    fun renameChord(line: Int, chordIndex: Int, name: String)
    fun moveChord(line: Int, chordIndex: Int, delta: Int)
    fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition)
    fun removeChord(line: Int, chordIndex: Int)
    fun insertSectionHeader(name: String)
    fun insertTablature()

    /** [line] of the staff, [column] characters in */
    fun staffCellTapped(sectionIndex: Int, line: Int, column: Int)
    fun fretPadKey(key: FretPadKey)
    fun closeFretPad()
    fun editStaffAsText(sectionIndex: Int)
    fun deleteStaff(sectionIndex: Int)
}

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
