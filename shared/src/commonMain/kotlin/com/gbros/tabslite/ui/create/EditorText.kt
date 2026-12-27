package com.gbros.tabslite.ui.create

import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.ChordPlace
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorContent

/**
 * A range of characters in a text field, from [start] to [end] (exclusive). A selection made backwards has [start]
 * after [end]; an empty one is the cursor.
 */
data class TextSelection(val start: Int, val end: Int = start) {
    /** The lower of [start] and [end] */
    val min: Int get() = minOf(start, end)
    /** The higher of [start] and [end] */
    val max: Int get() = maxOf(start, end)
}

/**
 * The screen keeps what each text field shows itself, so typing never waits on the ViewModel, and takes [content],
 * [selection] and [composition] again when [revision] goes up.
 */
data class DocumentEditorState(
    /** What the editor shows */
    val content: EditorContent = EditorContent.fromMarkup(""),
    /** Where the cursor or selection is, or null when there's none */
    val selection: DocSelection? = null,
    /** The chord the bar can change, move or delete, as the cursor was put at it; null while typing. Deleting the letter under it deletes it too. */
    val selectedChord: ChordPlace? = null,
    /** The text the keyboard is still composing, if any */
    val composition: TextSelection? = null,
    /** Goes up whenever the cursor should take the focus */
    val focusRequest: Int = 0,
    /** Whether undo or redo moved the cursor last, which should only take the focus if the keyboard is open already */
    val cursorFromHistory: Boolean = false,
    /** Whether the fret pad is open, writing in the staff with the cursor */
    val fretPadOpen: Boolean = false,
    /** The staff with the cursor shows as text to type in, instead of with the fret pad */
    val staffAsText: Boolean = false,
    /** Goes up when the screen should take [content], [selection] and [composition] again */
    val revision: Int = 0,
    /** Whether [IDocumentEditorActions.undo] has an edit to undo */
    val canUndo: Boolean = false,
    /** Whether [IDocumentEditorActions.redo] has an undone edit to redo */
    val canRedo: Boolean = false,
)

/** What the visual tab editor can do to the content */
interface IDocumentEditorActions {
    /**
     * The text field showing section [sectionIndex] changed: its [text], or just the [selection].
     * [composition] is the text the keyboard is still composing, if any.
     */
    fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?)
    /** The text last selected was copied or cut (called just before or after); pasting it brings its chords back */
    fun textCopied()
    /** Puts the cursor at the end of the content, as when the empty space below it is tapped */
    fun placeCursorAtEnd()
    /** Puts chord [name] above the character after the cursor, or in a row after the chord before it if no words are between */
    fun addChordAtCursor(name: String)
    /** Selects chord [chordIndex] of [line] for the bar to change, once the cursor is at it */
    fun selectChord(line: Int, chordIndex: Int)
    /** Leaves the cursor where it is, but with no chord selected */
    fun deselectChord()
    /** Renames chord [chordIndex] of [line] to [name] */
    fun renameChord(line: Int, chordIndex: Int, name: String)
    /** Moves chord [chordIndex] of [line] [delta] columns, pushing any chords in the way. The cursor goes with the selected one. */
    fun moveChord(line: Int, chordIndex: Int, delta: Int)
    /** Moves chord [chordIndex] of [line] to [to], where it was dragged */
    fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition)
    /** Removes chord [chordIndex] of [line] */
    fun removeChord(line: Int, chordIndex: Int)
    /** Starts a new section such as `[Chorus]` on or below the line with the cursor (or the last line) */
    fun insertSectionHeader(name: String)
    /** Adds an empty staff of tablature below the line with the cursor, once a tuning is chosen */
    fun insertTablature()

    /** [line] of the staff, [column] characters in */
    fun staffCellTapped(sectionIndex: Int, line: Int, column: Int)
    /** Writes in, or moves around, the staff with the cursor */
    fun fretPadKey(key: FretPadKey)
    /** Closes the fret pad */
    fun closeFretPad()
    /** Shows the staff at [sectionIndex] as plain text to type in, instead of with the fret pad */
    fun editStaffAsText(sectionIndex: Int)
    /** Removes the staff at [sectionIndex] */
    fun deleteStaff(sectionIndex: Int)
    /**
     * Renames the strings of the staff at [sectionIndex] for an instrument and [tuning] (null for drums). With [wholeTab],
     * every staff's, and the tab's type and tuning change too. Ignored if the tab can't be of that [kind].
     */
    fun changeStaffTuning(sectionIndex: Int, kind: NewTabKind, tuning: TabTuning?, wholeTab: Boolean)

    /** Puts the content and cursor back to before the last edit; does nothing if there's none */
    fun undo()
    /** Makes the edit undone last again; does nothing if none was, or the content was edited since */
    fun redo()
}

/** A key on the fret pad, which writes in a staff of tablature */
sealed interface FretPadKey {
    /** Writes [digit] as a fret; a second digit tapped quickly on the same cell can make a two-digit fret */
    data class Digit(val digit: Int) : FretPadKey
    /** Writes [symbol], one of `TabStaff.SYMBOLS` */
    data class Symbol(val symbol: Char) : FretPadKey
    /** Clears the cell with the cursor */
    data object Clear : FretPadKey
    /** Moves the cursor a column left */
    data object Left : FretPadKey
    /** Moves the cursor a column right */
    data object Right : FretPadKey
    /** Moves the cursor up a string */
    data object Up : FretPadKey
    /** Moves the cursor down a string */
    data object Down : FretPadKey
    /** Inserts an empty column at the cursor */
    data object InsertColumn : FretPadKey
    /** Deletes the column at the cursor */
    data object DeleteColumn : FretPadKey
    /** Inserts a bar line at the cursor */
    data object Bar : FretPadKey
}
