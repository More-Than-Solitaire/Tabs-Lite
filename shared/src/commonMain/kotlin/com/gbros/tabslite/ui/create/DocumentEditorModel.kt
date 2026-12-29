package com.gbros.tabslite.ui.create

import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.ChordPlace
import com.gbros.tabslite.data.tab.editor.ClipState
import com.gbros.tabslite.data.tab.editor.DocLine
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.DocSelection
import com.gbros.tabslite.data.tab.editor.EditorClipboard
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.data.tab.editor.EditorHistory
import com.gbros.tabslite.data.tab.editor.EditorSection
import com.gbros.tabslite.data.tab.editor.EditorSnapshot
import com.gbros.tabslite.data.tab.editor.StaffCursor
import com.gbros.tabslite.data.tab.editor.TabInstrument
import com.gbros.tabslite.data.tab.editor.TabMarkup
import com.gbros.tabslite.data.tab.editor.TabStaff
import com.gbros.tabslite.data.tab.editor.sanitizeChordName
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Editing a tab's content, for the create screen's ViewModel: what the editor shows, its markup, and undo and redo */
internal class DocumentEditorModel(
    /** The tab the content is for */
    private val tab: EditedTab,
    /** The chords of what was copied last, in any editor */
    private val clipboard: EditorClipboard,
    /** The time in milliseconds, for telling a two-digit fret from two notes */
    private val clock: () -> Long,
    /** The message shown to the user, or null; an edit takes back one whose Undo no longer fits */
    private val userMessage: MutableStateFlow<UserMessage?>,
) : IDocumentEditorActions {
    /** What the editor reads and changes of the tab besides its content */
    interface EditedTab {
        /** Whether the tab is filled in, so it can be written in */
        val isLoaded: Boolean

        /** What the tab is written for; setting another kind does nothing while the tab is being sent, or once it was */
        var instrument: TabInstrument

        /** Whether the user can make it another kind of tab */
        val canChangeKind: Boolean

        /** The capo fret */
        var capo: Int

        /** Opens the tuning sheet; [IDocumentEditorActions.insertTablature] is called again after it if [toInsertTablature] */
        fun askForTuning(toInsertTablature: Boolean)
    }

    /** The current [DocumentEditorState]; [writeMarkup] copies its edits to [markup] */
    private val _state = MutableStateFlow(DocumentEditorState())

    /** What the editor shows */
    val state: StateFlow<DocumentEditorState> = _state.asStateFlow()

    /** The content's current markup */
    private val _markup = MutableStateFlow("")

    /** The content as markup, which the preview shows and submitting sends */
    val markup: StateFlow<String> = _markup.asStateFlow()

    /** The tunings the tab can have; empty for drums */
    private val tunings: List<TabTuning> get() = TabTuning.forInstrument(tab.instrument.instrumentId)

    /** The change goes up a revision, so the screen's fields take it in. Only [selectedChord] is selected after it. */
    private fun update(selectedChord: ChordPlace? = null, change: (DocumentEditorState) -> DocumentEditorState) = _state.update { current ->
        val changed = change(current).copy(selectedChord = selectedChord)
        if (changed == current) changed else changed.copy(revision = current.revision + 1)
    }

    /** The content as the editor shows it */
    private val editor: EditorContent get() = _state.value.content

    /** Where the cursor is in the editor, or null when it isn't placed */
    private val selection: DocSelection? get() = _state.value.selection

    /** What undo and redo go back to; [setHistory] shows whether there's anything */
    private var history = EditorHistory()

    /** Changes what can be undone and redone, which the fields don't show, so it needs no new revision */
    private fun setHistory(changed: EditorHistory) {
        history = changed
        _state.update { it.copy(canUndo = changed.canUndo, canRedo = changed.canRedo) }
    }

    /** The editor as it is now, for [history] */
    private fun snapshot() = EditorSnapshot(editor, selection, _markup.value, _state.value.staffAsText)

    /** The last digit written with the fret pad, which a second digit can join to make a two-digit fret */
    private data class LastDigit(val cursor: StaffCursor, val digit: Int, val time: Long)

    /** The last fret pad digit, or null when the next digit can't join it */
    private var lastDigit: LastDigit? = null

    override fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?) {
        if (!tab.isLoaded) return
        val before = _state.value
        val snapshotBefore = snapshot()
        val section = before.content.sections.getOrNull(sectionIndex) ?: return
        val textsBefore = before.content.sections.map(before.content::textOf)
        val textChanged = text != textsBefore[sectionIndex]
        if (textChanged) {
            before.content.backspaceChord(sectionIndex, text, before.selection, selection.max)?.let { (content, cursor) ->
                // the field deleted a character instead, so it needs a new revision even if the content's text is the same
                _state.value = before.copy(content = content, selection = DocSelection(cursor), selectedChord = null, composition = null, revision = before.revision + 1)
                onEdited(snapshotBefore)
                return
            }
        } else if (selection.min == selection.max && composition == null && section.kind == EditorSection.Kind.Text) {
            val (content, cursor) = before.content.spreadChordRow(EditorContent.positionIn(text, section.start, selection.min))
            if (content != before.content) {
                // not written to the markup: moving the cursor isn't an edit
                update(content.chordAt(cursor)) {
                    it.copy(content = content, selection = DocSelection(cursor), composition = null, fretPadOpen = false, staffAsText = false)
                }
                return
            }
        }
        // a word the keyboard is still composing was typed, even if it's the one that was copied
        val clip = clipboard.copied?.takeIf { composition == null }?.let { ClipState(it, before.selection, selection.max) }
        val deletedChord = before.selectedChord?.takeIf { textChanged && before.content.deletesLetterUnder(it, section, text, selection.max) }
        val source = deletedChord?.let { before.content.removeChord(it.line, it.chordIndex) } ?: before.content
        val content = if (textChanged) source.editSection(sectionIndex, text, clip, selection.max) else source
        // the edited section's lines start where they did, so the field's selection maps onto them directly
        val start = EditorContent.positionIn(text, section.start, selection.min)
        val newSelection = DocSelection(start, EditorContent.positionIn(text, section.start, selection.max))
        val cursorLeftSection = content.sectionIndexOf(start) != sectionIndex
        // typing a line of tablature moves it into a staff of its own; the cursor goes with it, to keep typing
        val movedIntoStaff = textChanged && cursorLeftSection
        // the edit reshaped the sections (tablature moved into a staff, say): every field shows the new content
        val expectedTexts = textsBefore.toMutableList().also { it[sectionIndex] = text }
        val reshaped = content.sections.map(content::textOf) != expectedTexts || cursorLeftSection
        _state.value = before.copy(
            content = content,
            selection = newSelection,
            selectedChord = when {
                // the chord bar would take the place of the chords to insert while writing
                textChanged -> null
                // the keyboard reports the same cursor again as it starts composing the word there
                newSelection == before.selection -> before.selectedChord
                newSelection.start == newSelection.end -> content.chordAt(start)
                else -> null
            },
            composition = if (movedIntoStaff) null else composition,
            focusRequest = if (movedIntoStaff) before.focusRequest + 1 else before.focusRequest,
            cursorFromHistory = before.cursorFromHistory && !movedIntoStaff,
            fretPadOpen = false,
            staffAsText = when {
                movedIntoStaff -> true
                section.kind == EditorSection.Kind.Text -> false
                else -> before.staffAsText
            },
            // what the field reported is what it already shows, so it needs no new revision unless the edit changed more
            revision = if (reshaped) before.revision + 1 else before.revision,
        )
        _state.value.selection?.takeIf { it.start != it.end }?.let { lastSelected = content to it }
        if (textChanged) {
            onEdited(snapshotBefore) { typed(snapshotBefore, snapshot(), isComposing = composition != null || before.composition != null) }
            val stavesBefore = before.content.sections.count { it.kind == EditorSection.Kind.Staff }
            val stavesAfter = content.sections.count { it.kind == EditorSection.Kind.Staff }
            if (stavesAfter > stavesBefore && tab.instrument.tuning == null && tunings.isNotEmpty()) {
                tab.askForTuning(toInsertTablature = false)
            }
        }
    }

    /** The last text that was selected, and the content it was in: a copy or cut may be reported once nothing is selected any more */
    private var lastSelected: Pair<EditorContent, DocSelection>? = null

    override fun textCopied() {
        val (content, selection) = lastSelected ?: return
        val text = content.copyText(selection)
        clipboard.copied = text
        // a cut reported afterwards was taken for deleting the text, which leaves its chords
        if (text != null && editor == content.withoutText(selection)) {
            _state.update { it.copy(content = content.withoutText(selection, text)) }
            writeMarkup()
        }
    }

    override fun staffCellTapped(sectionIndex: Int, line: Int, column: Int) {
        val section = editor.sections.getOrNull(sectionIndex)?.takeIf { it.kind == EditorSection.Kind.Staff } ?: return
        val lines = staffLines(section)
        lastDigit = null
        if (lines.getOrNull(line)?.let(TabStaff::isStringLine) != true) {
            // a line that isn't a string of a staff can only be edited as text
            editStaffAsText(sectionIndex)
            return
        }
        val cursor = TabStaff.clamp(lines, StaffCursor(line, column))
        update {
            it.copy(
                selection = DocSelection(DocPosition(section.start + cursor.line, cursor.column)),
                composition = null,
                staffAsText = false,
                fretPadOpen = true,
            )
        }
    }

    override fun fretPadKey(key: FretPadKey) {
        val position = selection?.start ?: return
        val section = editor.sectionIndexOf(position)?.let { editor.sections[it] }?.takeIf { it.kind == EditorSection.Kind.Staff } ?: return
        val lines = staffLines(section)
        val cursor = StaffCursor(position.line - section.start, position.column)
        val before = snapshot()
        var joinsLastEdit = false
        val edit = when (key) {
            is FretPadKey.Digit -> {
                val now = clock()
                val previous = lastDigit
                // a second digit tapped quickly on the same cell makes a two-digit fret
                val twoDigits = previous != null && previous.cursor == cursor && now - previous.time < TWO_DIGIT_WINDOW_MS && previous.digit in 1..2
                joinsLastEdit = twoDigits
                TabStaff.writeFret(lines, cursor, if (twoDigits) previous.digit * 10 + key.digit else key.digit).also { edit ->
                    // where the digit went: making room for it beside another fret moves it
                    lastDigit = if (twoDigits) null else LastDigit(edit.cursor, key.digit, now)
                }
            }
            is FretPadKey.Symbol -> TabStaff.writeSymbol(lines, cursor, key.symbol)
            FretPadKey.Clear -> TabStaff.clear(lines, cursor)
            FretPadKey.Left -> TabStaff.move(lines, cursor, columns = -1)
            FretPadKey.Right -> TabStaff.move(lines, cursor, columns = 1)
            FretPadKey.Up -> TabStaff.move(lines, cursor, columns = 0, strings = -1)
            FretPadKey.Down -> TabStaff.move(lines, cursor, columns = 0, strings = 1)
            FretPadKey.InsertColumn -> TabStaff.insertColumn(lines, cursor)
            FretPadKey.DeleteColumn -> TabStaff.deleteColumn(lines, cursor)
            FretPadKey.Bar -> TabStaff.addBar(lines, cursor)
        }
        if (key !is FretPadKey.Digit) lastDigit = null
        val linesChanged = edit.lines != lines
        update {
            it.copy(
                content = if (linesChanged) it.content.replaceLines(section.start, edit.lines) else it.content,
                selection = DocSelection(DocPosition(section.start + edit.cursor.line, edit.cursor.column)),
            )
        }
        if (linesChanged) onEdited(before) { if (joinsLastEdit) joined() else edited(before) }
    }

    override fun closeFretPad() {
        // the field calls this whenever it takes the focus, as when a chord in it is tapped
        update(_state.value.selectedChord) { it.copy(fretPadOpen = false) }
        lastDigit = null
    }

    override fun editStaffAsText(sectionIndex: Int) {
        val section = editor.sections.getOrNull(sectionIndex) ?: return
        val position = selection?.start
        val cursorIsElsewhere = position == null || editor.sectionIndexOf(position) != sectionIndex
        update {
            it.copy(
                selection = if (cursorIsElsewhere) DocSelection(DocPosition(section.start, 0)) else it.selection,
                composition = null,
                fretPadOpen = false,
                staffAsText = true,
                focusRequest = it.focusRequest + 1,
                cursorFromHistory = false,
            )
        }
    }

    override fun deleteStaff(sectionIndex: Int) {
        val section = editor.sections.getOrNull(sectionIndex)?.takeIf { it.kind == EditorSection.Kind.Staff } ?: return
        val removed = editor.lines.subList(section.start, section.end)
        val remaining = editor.removeLines(section.start, section.end)
        val before = snapshot()
        update {
            it.copy(
                content = remaining,
                selection = null,
                composition = null,
                fretPadOpen = false,
                staffAsText = false,
            )
        }
        onEdited(before)
        deletedStaff = DeletedStaff(section.start, removed, remaining)
        userMessage.value = UserMessage(Message.TablatureDeleted, action = UserMessage.Action.UndoDelete)
    }

    override fun changeStaffTuning(sectionIndex: Int, kind: NewTabKind, tuning: TabTuning?, wholeTab: Boolean) {
        val current = tab.instrument
        // a chords tab with a staff in it is for guitar already
        val newKind = if (kind == NewTabKind.GuitarTabs && current.kind == NewTabKind.Chords) current.kind else kind
        val changesKind = newKind != current.kind
        val type = if (changesKind) newKind.type else current.type
        val instrumentId = if (changesKind) newKind.instrumentId else current.instrumentId
        if (wholeTab && changesKind && !tab.canChangeKind) return
        if (editor.sections.getOrNull(sectionIndex)?.kind != EditorSection.Kind.Staff) return
        val tunings = TabTuning.forInstrument(instrumentId)
        if (tunings.isNotEmpty() && tuning !in tunings) return
        val newTuning = tuning?.takeIf { it in tunings }

        val renamed = editor.renameStrings(staffStrings(current.instrumentId, current.tuning), staffStrings(instrumentId, newTuning), sectionIndex.takeUnless { wholeTab })
        val before = snapshot().let { if (wholeTab) it.copy(instrument = current) else it }
        if (wholeTab) tab.instrument = TabInstrument(newKind, type, instrumentId, newTuning)
        update { it.copy(content = renamed, selection = null, composition = null, fretPadOpen = false, staffAsText = false) }
        lastDigit = null
        onEdited(before)
    }

    /** The strings of a staff in a tab for [instrumentId], lowest first: the kit's lines for drums, and none until there's a [tuning] */
    private fun staffStrings(instrumentId: String, tuning: TabTuning?): List<String> =
        if (TabTuning.forInstrument(instrumentId).isEmpty()) TabStaff.DRUM_LINES else tuning?.strings.orEmpty()

    /** [lines] that were at [index], and the content without them, to tell where they go if it's edited since */
    private data class DeletedStaff(val index: Int, val lines: List<DocLine>, val remaining: EditorContent)

    /** The staff deleted last, or null once it's back */
    private var deletedStaff: DeletedStaff? = null

    /** The staff deleted last can't be put back any more */
    fun forgetDeletedStaff() {
        deletedStaff = null
    }

    /** Does what the button of the last message says: takes an import back, or puts a deleted staff back */
    fun undoDeleteOrImport() = if (lastEditIsImport) undo() else restoreDeletedStaff()

    /** Puts [deletedStaff] back, keeping any edits made since it was deleted */
    private fun restoreDeletedStaff() {
        val deleted = deletedStaff ?: return
        deletedStaff = null
        val before = snapshot()
        val (restored, at) = editor.restoreLines(deleted.index, deleted.lines, deleted.remaining)
        fun moved(position: DocPosition) = if (position.line >= at) position.copy(line = position.line + deleted.lines.size) else position
        update { it.copy(content = restored, selection = it.selection?.let { cursor -> DocSelection(moved(cursor.start), moved(cursor.end)) }) }
        onEdited(before)
    }

    /** The text of each line of [section] */
    private fun staffLines(section: EditorSection): List<String> = (section.start until section.end).map { editor.lines[it].line.text }

    override fun addChordAtCursor(name: String) {
        if (!tab.isLoaded || sanitizeChordName(name).isEmpty()) return
        val snapshotBefore = snapshot()
        val before = cursorOrEnd()
        val (withLine, at) = editor.withTextLineAt(before)
        val (content, cursor) = withLine.addChordAtCursor(at, name)
        update {
            when {
                cursor == before -> it.copy(content = content)
                // still on its line, past the chord
                at == before -> it.copy(content = content, selection = DocSelection(cursor))
                // the cursor goes along to the line below the staff, so the next chord goes there too
                else -> it.copy(content = content, selection = DocSelection(cursor), composition = null, staffAsText = false)
            }
        }
        onEdited(snapshotBefore)
    }

    override fun placeCursorAtEnd() {
        update {
            val (content, cursor) = it.content.spreadChordRow(it.content.end())
            it.withCursorMovedTo(cursor, content).copy(fretPadOpen = false, staffAsText = false)
        }
        lastDigit = null
    }

    // the fields don't show which chord is selected, so it needs no new revision
    override fun selectChord(line: Int, chordIndex: Int) = _state.update {
        val chord = ChordPlace(line, chordIndex)
        it.copy(selectedChord = chord.takeIf { _ -> it.content.cursorAt(chord) != null })
    }

    override fun deselectChord() = _state.update { it.copy(selectedChord = null) }

    /** [ChordPlace] of chord [chordIndex] of [line] if it's the selected one, otherwise null */
    private fun selected(line: Int, chordIndex: Int) = _state.value.selectedChord?.takeIf { it == ChordPlace(line, chordIndex) }

    override fun renameChord(line: Int, chordIndex: Int, name: String) = edit(selected(line, chordIndex)) { it.renameChord(line, chordIndex, name) }

    override fun moveChord(line: Int, chordIndex: Int, delta: Int) = edit(selected(line, chordIndex)) { it.moveChord(line, chordIndex, delta) }

    override fun moveChordTo(line: Int, chordIndex: Int, to: DocPosition) = edit { it.moveChordTo(line, chordIndex, to) }

    override fun removeChord(line: Int, chordIndex: Int) = edit { it.removeChord(line, chordIndex) }

    override fun insertSectionHeader(name: String) {
        if (!tab.isLoaded) return
        val before = snapshot()
        val (newContent, cursor) = editor.insertSectionHeader(cursorOrEnd().line, name)
        update { it.withCursorMovedTo(cursor, newContent) }
        onEdited(before)
    }

    override fun insertTablature() {
        if (!tab.isLoaded) return
        // the staff's strings are named after the tuning, so choose that first; drums have none, so their lines are the kit's
        val lines = if (tunings.isEmpty()) {
            TabStaff.DRUM_LINES
        } else {
            (tab.instrument.tuning ?: return tab.askForTuning(toInsertTablature = true)).strings
        }
        val staff = TabStaff.emptyStaff(TabStaff.stringNames(lines))
        val before = snapshot()
        val (newContent, cursor) = editor.insertStaff(cursorOrEnd().line, staff)
        val firstCell = cursor.copy(column = TabStaff.firstColumn(staff.first()))
        update { it.withCursorMovedTo(firstCell, newContent).copy(staffAsText = false, fretPadOpen = true) }
        onEdited(before)
        lastDigit = null
    }

    /** The editor showing [newContent] with the cursor moved to [cursor], which takes the focus */
    private fun DocumentEditorState.withCursorMovedTo(cursor: DocPosition, newContent: EditorContent) =
        copy(content = newContent, selection = DocSelection(cursor), composition = null, focusRequest = focusRequest + 1, cursorFromHistory = false)

    /** The cursor in the editor, or the end of the content if it hasn't been placed */
    private fun cursorOrEnd(): DocPosition = selection?.start ?: editor.lines.lastIndex.coerceAtLeast(0).let { line ->
        DocPosition(line, editor.lines.getOrNull(line)?.line?.text?.length ?: 0)
    }

    /** Applies [change] to the editor's content, and writes it to the markup. The cursor goes with [selectedChord], which stays selected. */
    private fun edit(selectedChord: ChordPlace? = null, change: (EditorContent) -> EditorContent) {
        val before = snapshot()
        update(selectedChord) {
            val content = change(it.content)
            it.copy(content = content, selection = selectedChord?.let(content::cursorAt)?.let { cursor -> DocSelection(cursor) } ?: it.selection)
        }
        onEdited(before)
    }

    /** Writes the editor's content to the markup, and [record]s how to undo it, unless it's still as it was [before] */
    private fun onEdited(before: EditorSnapshot, record: EditorHistory.() -> EditorHistory = { edited(before) }) {
        if (editor == before.content) return
        writeMarkup()
        forgetImport()
        setHistory(history.record())
    }

    /** Whether the last step of the history is an import, which its message's Undo takes back */
    private var lastEditIsImport = false

    /** Takes the import's message away, as its Undo would take back another edit */
    private fun forgetImport() {
        lastEditIsImport = false
        userMessage.update { message -> message?.takeUnless { it.message == Message.TabImported } }
    }

    override fun undo() = goTo(history.undo(fullSnapshot()))

    override fun redo() = goTo(history.redo(fullSnapshot()))

    /** The editor as it is now, with what else a step of the history can change */
    private fun fullSnapshot() = snapshot().copy(instrument = tab.instrument, capo = tab.capo)

    /** Shows the editor as it was at a [step] of the history, if there is one */
    private fun goTo(step: Pair<EditorSnapshot, EditorHistory>?) {
        val (snapshot, historyThen) = step ?: return
        val sectionBefore = selection?.start?.let(editor::sectionIndexOf)
        val section = snapshot.selection?.start?.let(snapshot.content::sectionIndexOf)
        val isInStaff = section != null && snapshot.content.sections[section].kind == EditorSection.Kind.Staff
        lastDigit = null
        forgetImport()
        // the message's button would put the staff back a second time
        deletedStaff = null
        userMessage.update { message -> message?.takeUnless { it.action == UserMessage.Action.UndoDelete } }
        update {
            it.copy(
                content = snapshot.content,
                selection = snapshot.selection,
                composition = null,
                fretPadOpen = it.fretPadOpen && isInStaff,
                staffAsText = snapshot.staffAsText && isInStaff && !it.fretPadOpen,
                // closing the fret pad leaves the keyboard closed, which would open under a finger still tapping Undo
                focusRequest = if (section != sectionBefore && !it.fretPadOpen) it.focusRequest + 1 else it.focusRequest,
                cursorFromHistory = true,
            )
        }
        snapshot.instrument?.let { tab.instrument = it }
        snapshot.capo?.let { tab.capo = it }
        _markup.value = snapshot.markup
        setHistory(historyThen)
    }

    /** Replaces the content with [text], and shows it in the editor, with nothing to undo */
    fun startEditing(text: String) {
        _markup.value = text
        setHistory(EditorHistory())
        update { it.copy(content = EditorContent.fromMarkup(text), selection = null, composition = null, fretPadOpen = false) }
    }

    /** Replaces the content with [text] from a file, and the capo unless [capo] is null, as one step to undo, and says so */
    fun importContent(text: String, capo: Int?) {
        val before = snapshot().copy(capo = tab.capo)
        _markup.value = text
        update {
            it.copy(content = EditorContent.fromMarkup(text), selection = null, composition = null, fretPadOpen = false, staffAsText = false)
        }
        capo?.let { tab.capo = it }
        lastDigit = null
        deletedStaff = null
        setHistory(history.edited(before))
        lastEditIsImport = true
        userMessage.value = UserMessage(Message.TabImported, action = UserMessage.Action.UndoDelete)
    }

    /** Replaces the markup with the editor's content */
    private fun writeMarkup() {
        _markup.value = TabMarkup.serialize(editor.toDocument())
    }

    /** The fret pad's timing */
    private companion object {
        /** How soon, in milliseconds, a second digit has to follow the first to make a two-digit fret */
        const val TWO_DIGIT_WINDOW_MS = 1000L
    }
}
