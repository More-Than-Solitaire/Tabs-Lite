package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.create.NewTabKind

/** What the tab is written for, as its details have it; [instrumentId] is as [com.gbros.tabslite.data.tab.instrumentId] */
data class TabInstrument(val kind: NewTabKind, val type: TabType, val instrumentId: String, val tuning: TabTuning?)

/** What the tab editor had at one moment, which undo and redo go back to */
data class EditorSnapshot(
    /** The content, as the editor shows it */
    val content: EditorContent,
    /** Where the cursor or selection was, or null if it wasn't placed */
    val selection: DocSelection?,
    /** The markup, kept because writing [content] again can wrap lines differently from the tab it came from */
    val markup: String,
    /** Whether the staff with the cursor was shown as text to type in */
    val staffAsText: Boolean = false,
    /** What the whole tab was written for, or null if the edit left that alone */
    val instrument: TabInstrument? = null,
    /** The capo fret, or null if the edit left that alone */
    val capo: Int? = null,
)

/** What undo and redo go back to in the tab editor. The same as `web/src/model/editorHistory.ts`: change both together. */
data class EditorHistory(
    /** The editor before each edit that can be undone, oldest first */
    private val undoSteps: List<EditorSnapshot> = emptyList(),
    /** The editor after each undone edit, the next to redo last */
    private val redoSteps: List<EditorSnapshot> = emptyList(),
    /** The typing the next letter can join, or null if it starts a step of its own */
    private val run: TypingRun? = null,
) {
    /** Letters typed or deleted one after another, which are undone together; [end] is the offset in the document of the last one */
    data class TypingRun(val isDeleting: Boolean, val end: Int)

    /** Whether there's an edit to undo */
    val canUndo: Boolean get() = undoSteps.isNotEmpty()

    /** Whether there's an undone edit to redo */
    val canRedo: Boolean get() = redoSteps.isNotEmpty()

    /** The history after an edit to the editor as it was [before], which is a step of its own */
    fun edited(before: EditorSnapshot): EditorHistory = EditorHistory((undoSteps + before).takeLast(MAX_STEPS))

    /** The history after an edit that's undone together with the last one */
    fun joined(): EditorHistory = EditorHistory(undoSteps)

    /**
     * The history after the text went from [before] to [after]: a step for each word typed, run of letters deleted, or
     * paste. With [isComposing], the keyboard is or was still composing a word, which it may insert or correct at once.
     */
    fun typed(before: EditorSnapshot, after: EditorSnapshot, isComposing: Boolean): EditorHistory {
        val change = TextChange.between(before, after)
        val isDeleting = change.inserted.isEmpty()
        val wasSelected = before.selection?.let { it.start != it.end } == true
        val isTyping = if (isDeleting) !wasSelected else change.inserted.length == 1 || isComposing
        val joinsRun = run != null && isTyping && !wasSelected && run.isDeleting == isDeleting && when {
            isDeleting -> change.start == run.end || change.end == run.end
            change.removed.isEmpty() -> change.start == run.end && !change.startsWord
            else -> isComposing && change.end <= run.end && !change.startsWord
        }
        // a correction earlier in the word leaves the cursor after the word
        val lettersAfter = if (joinsRun && run != null) (run.end - change.end).coerceAtLeast(0) else 0
        val nextRun = TypingRun(isDeleting, end = change.start + change.inserted.length + lettersAfter).takeIf { isTyping }
        return if (joinsRun) EditorHistory(undoSteps, run = nextRun) else edited(before).copy(run = nextRun)
    }

    /** The editor before the last edit and the history then, given the editor as it is now, or null if there's nothing to undo */
    fun undo(current: EditorSnapshot): Pair<EditorSnapshot, EditorHistory>? =
        undoSteps.lastOrNull()?.let { it to EditorHistory(undoSteps.dropLast(1), redoSteps + current.asChangedWith(it)) }

    /** The editor after the edit undone last and the history then, given the editor as it is now, or null if there's nothing to redo */
    fun redo(current: EditorSnapshot): Pair<EditorSnapshot, EditorHistory>? =
        redoSteps.lastOrNull()?.let { it to EditorHistory(undoSteps + current.asChangedWith(it), redoSteps.dropLast(1)) }

    /** This, leaving the instrument and the capo alone unless the step to [other] changes them */
    private fun EditorSnapshot.asChangedWith(other: EditorSnapshot) =
        copy(instrument = instrument.takeIf { other.instrument != null }, capo = capo.takeIf { other.capo != null })

    /** The text [removed] at offset [start] of the document and what was [inserted] there; [startsWord] if a word begins in it */
    private data class TextChange(val start: Int, val removed: String, val inserted: String, val startsWord: Boolean) {
        /** Where [removed] ended */
        val end: Int get() = start + removed.length

        /** Finds what changed */
        companion object {
            /** The one change that turns the text of [before] into that of [after] */
            fun between(before: EditorSnapshot, after: EditorSnapshot): TextChange {
                val old = before.content.text
                val new = after.content.text
                // the cursor tells which of several equal letters was typed or deleted
                val cursor = minOf(before.cursorOffset ?: Int.MAX_VALUE, after.cursorOffset ?: Int.MAX_VALUE)
                val start = old.commonPrefixWith(new).length.coerceAtMost(cursor)
                val unchangedAfter = old.substring(start).commonSuffixWith(new.substring(start)).length
                val removed = old.substring(start, old.length - unchangedAfter)
                val inserted = new.substring(start, new.length - unchangedAfter)
                // correcting a word's first letter doesn't start another word
                val letterBefore = if (removed.isEmpty()) new.substring((start - 1).coerceAtLeast(0), start) else ""
                val withLetterBefore = letterBefore + inserted
                val startsWord = '\n' in inserted || withLetterBefore.zipWithNext().any { (a, b) -> a.isWhitespace() && !b.isWhitespace() }
                return TextChange(start, removed, inserted, startsWord)
            }

            /** The text of the whole document, its lines joined with line breaks */
            private val EditorContent.text: String get() = lines.joinToString("\n") { it.line.text }

            /** The offset of the cursor (or the start of the selection) in the document's text, or null if it isn't placed */
            private val EditorSnapshot.cursorOffset: Int?
                get() = selection?.start?.let { cursor -> content.lines.take(cursor.line).sumOf { it.line.text.length + 1 } + cursor.column }
        }
    }

    /** Limits the memory used */
    companion object {
        /** How many edits can be undone */
        const val MAX_STEPS = 100
    }
}
