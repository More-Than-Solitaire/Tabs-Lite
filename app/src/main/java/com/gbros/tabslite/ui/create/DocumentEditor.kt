package com.gbros.tabslite.ui.create

import android.content.ClipboardManager
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import android.view.KeyEvent.KEYCODE_S
import android.view.KeyEvent.KEYCODE_Z
import android.view.KeyEvent.META_CTRL_ON
import android.view.KeyEvent.META_SHIFT_ON
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.toFontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.editor.ChordLine
import com.gbros.tabslite.data.tab.editor.ChordPlace
import com.gbros.tabslite.data.tab.editor.DocPosition
import com.gbros.tabslite.data.tab.editor.EditorContent
import com.gbros.tabslite.data.tab.editor.EditorSection
import com.gbros.tabslite.data.tab.editor.StaffCursor
import com.gbros.tabslite.data.tab.editor.TabStaff
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.tab.ChordName
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.KeyboardFocus
import com.gbros.tabslite.utilities.OnKeyboardShortcut
import com.gbros.tabslite.utilities.ProvideKeyboardShortcutHelp
import com.gbros.tabslite.utilities.ShortcutHelp
import com.gbros.tabslite.utilities.ShortcutHelpGroup
import com.gbros.tabslite.utilities.handleShortcut
import com.gbros.tabslite.utilities.modifiers
import com.gbros.tabslite.utilities.withPlainLineBreaks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.milliseconds

/** The font size of the editor's text and chords, in sp */
private const val EDITOR_FONT_SIZE_SP = 16f

/** How tall each line of text is, as a multiple of the font size: the room above the letters holds the chords */
private const val LINE_HEIGHT_EM = 2.4f

/** How far to the left or right of a chord it can still be held */
private val CHORD_REACH_SIDEWAYS = 20.dp

/** How far above or below a chord it can still be held; any further below, a word under a chord couldn't be held to select it */
private val CHORD_REACH_UPRIGHT = 8.dp

/** How long the editor's height has to stay the same for the keyboard to have finished opening */
private val KEYBOARD_SETTLED = 80.milliseconds

/** Undoes or redoes for Ctrl+Z, Ctrl+Shift+Z and Ctrl+Y, and returns whether [event] was one of them */
private fun IDocumentEditorActions.onUndoShortcut(event: KeyEvent): Boolean {
    if (!event.isCtrlPressed) return false
    val change = when {
        event.key == Key.Z && !event.isShiftPressed -> ::undo
        event.key == Key.Z || event.key == Key.Y -> ::redo
        else -> return false
    }
    if (event.type == KeyEventType.KeyDown) change()
    return true
}

/** The fret pad's key that [event] stands for on a keyboard, or null; the same as the website's `keyOf` */
internal fun fretPadKey(event: KeyEvent): FretPadKey? {
    if (event.modifiers.any) return null
    when (event.key) {
        Key.DirectionLeft -> return FretPadKey.Left
        Key.DirectionRight -> return FretPadKey.Right
        Key.DirectionUp -> return FretPadKey.Up
        Key.DirectionDown -> return FretPadKey.Down
        Key.Backspace, Key.Delete -> return FretPadKey.Clear
        Key.Insert -> return FretPadKey.InsertColumn
    }
    // by what it types rather than which key it is, as symbols are on different keys around the world
    return when (val char = event.utf16CodePoint.toChar().lowercaseChar()) {
        in '0'..'9' -> FretPadKey.Digit(char - '0')
        '|' -> FretPadKey.Bar
        '-' -> FretPadKey.Clear
        in TabStaff.SYMBOLS -> FretPadKey.Symbol(char)
        else -> null
    }
}

/** The editor's shortcuts, for the list of keyboard shortcuts */
private val EDITOR_SHORTCUTS = ShortcutHelpGroup(
    title = R.string.shortcut_group_editor,
    shortcuts = listOf(
        ShortcutHelp(R.string.action_save_tab_draft, KEYCODE_S, META_CTRL_ON),
        ShortcutHelp(R.string.generic_action_undo, KEYCODE_Z, META_CTRL_ON),
        ShortcutHelp(R.string.generic_action_redo, KEYCODE_Z, META_CTRL_ON or META_SHIFT_ON),
    )
)

/** What the chord picker dialog is open for */
private sealed interface ChordPickerRequest {
    /** Adding a chord at the cursor */
    data object AddAtCursor : ChordPickerRequest
    /** Renaming the [chordIndex]th chord of document line [line], now named [current] */
    data class Rename(val line: Int, val chordIndex: Int, val current: String) : ChordPickerRequest
}

/**
 * The visual tab editor: the content as one document to write in, with chords drawn above the text and tablature
 * in staves of its own, and a bar of chords and sections to insert at the cursor
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentEditor(
    state: DocumentEditorState,
    actions: IDocumentEditorActions,
    modifier: Modifier = Modifier,
    /** What a staff's menu calls [onChangeStaffTuning], or null to leave it out */
    changeTuningLabel: String? = null,
    /** Asks which instrument and tuning the staff at this section is for */
    onChangeStaffTuning: (sectionIndex: Int) -> Unit = {},
    /** Whether the fret pad shows while it's open, or is hidden for a keyboard */
    fretPadDisplay: FretPadDisplay = FretPadDisplay.Shown,
    /** Shows the hidden fret pad again, or closes the message that it's hidden */
    onFretPadDisplayChange: (FretPadDisplay) -> Unit = {},
) {
    val content = state.content
    val selection = state.selection
    var chordPicker by remember { mutableStateOf<ChordPickerRequest?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    // a text field doesn't say when its text is copied or cut, and crashes if its LocalClipboard is wrapped to find out
    val currentActions by rememberUpdatedState(actions)
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    DisposableEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { currentActions.textCopied() }
        clipboard?.addPrimaryClipChangedListener(listener)
        onDispose { clipboard?.removePrimaryClipChangedListener(listener) }
    }
    // the fret pad takes the keyboard's place
    LaunchedEffect(state.fretPadOpen) {
        if (state.fretPadOpen) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }
    // with a keyboard attached there's none on screen, but the user is typing all the same
    val hasKeyboard = LocalConfiguration.current.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    val keyboardIsOpen by rememberUpdatedState(WindowInsets.isImeVisible || hasKeyboard)
    val monoFont = remember { Font(R.font.roboto_mono_regular).toFontFamily() }
    val textStyle = TextStyle(
        fontFamily = monoFont,
        fontSize = EDITOR_FONT_SIZE_SP.sp,
        color = MaterialTheme.colorScheme.onSurface,
    )
    val textMeasurer = rememberTextMeasurer()
    val charWidthPx = remember(textStyle) { textMeasurer.measure("0".repeat(10), textStyle).size.width / 10f }
    val selectedChord = state.selectedChord
    val selectedName = selectedChord?.let { (content.lines.getOrNull(it.line)?.line as? ChordLine)?.chords?.getOrNull(it.chordIndex)?.name }.orEmpty()
    val selectedSection = selection?.let { content.sectionIndexOf(it.start) }

    // a phone held sideways is too short for the pad under the staff
    val showsPad = state.fretPadOpen && fretPadDisplay.showsPad
    val padBeside = showsPad && currentWindowSize().isShortAndWide
    val scrollState = rememberScrollState()
    // the height of the sections, below which the editor is empty
    var contentHeight by remember { mutableIntStateOf(0) }
    val undoRedo = @Composable { UndoRedoButtons(canUndo = state.canUndo, canRedo = state.canRedo, onUndo = actions::undo, onRedo = actions::redo) }
    ProvideKeyboardShortcutHelp(EDITOR_SHORTCUTS)
    // the fret pad has no text field to type in, and undo has to work without one too
    OnKeyboardShortcut { event ->
        // a button that was tabbed to keeps the arrows
        val padKey = if (state.fretPadOpen && !KeyboardFocus.onControl) fretPadKey(event) else null
        actions.onUndoShortcut(event) || handleShortcut(event, padKey) {
            actions.fretPadKey(it)
            true
        }
    }
    // before the text field, whose own undo only knows its text and not the chords above it
    Row(modifier = modifier.onPreviewKeyEvent(actions::onUndoShortcut)) {
        Column(modifier = Modifier.weight(1f)) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        // not detectTapGestures, which consumes every touch, so chords couldn't be tapped or held
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            if (down.position.y + scrollState.value < contentHeight) return@awaitEachGesture
                            waitForUpOrCancellation()?.consume() ?: return@awaitEachGesture
                            currentActions.placeCursorAtEnd()
                            // a field that already has the focus doesn't bring back a hidden keyboard by itself
                            keyboardController?.show()
                        }
                    }
                    .verticalScroll(scrollState)
                    // or it would be at least as tall as the editor
                    .wrapContentHeight(Alignment.Top)
                    .onSizeChanged { contentHeight = it.height }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.message_visual_editor_hint_hold),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                content.sections.forEachIndexed { index, section ->
                    key(index) {
                        val text = content.textOf(section)
                        val holdsSelection = selectedSection == index
                        val focusRequester = remember { FocusRequester() }
                        val showsField = section.kind == EditorSection.Kind.Text || (state.staffAsText && holdsSelection)
                        // what the field shows is kept here, so typing shows at once; it's taken from the state again
                        // only when the ViewModel changed the content itself (a new revision), not when it takes in typing
                        var value by remember(index, state.revision, showsField) {
                            mutableStateOf(
                                if (holdsSelection && selection != null) {
                                    val fieldSelection = TextRange(content.offsetIn(section, selection.start), content.offsetIn(section, selection.end))
                                    TextFieldValue(text, fieldSelection, state.composition?.takeIf { it.max <= text.length }?.let { TextRange(it.start, it.end) })
                                } else {
                                    TextFieldValue(text, TextRange(text.length))
                                }
                            )
                        }
                        val onValueChange = { typed: TextFieldValue ->
                            val newValue = typed.copy(text = typed.text.withPlainLineBreaks())
                            value = newValue
                            actions.sectionTextChanged(
                                index,
                                newValue.text,
                                TextSelection(newValue.selection.start, newValue.selection.end),
                                newValue.composition?.let { TextSelection(it.start, it.end) },
                            )
                        }
                        LaunchedEffect(state.focusRequest, showsField) {
                            // taking the focus would open the keyboard, which Undo shouldn't
                            val opensKeyboard = state.cursorFromHistory && !keyboardIsOpen
                            if (state.focusRequest > 0 && holdsSelection && showsField && !state.fretPadOpen && !opensKeyboard) focusRequester.requestFocus()
                        }
                        val undoneAt = state.focusRequest.takeIf { state.cursorFromHistory && holdsSelection }
                        // left to right whatever the phone's language, as the tab screen shows it
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { when (section.kind) {
                            EditorSection.Kind.Text -> ChordTextField(
                                content = content,
                                section = section,
                                value = value,
                                textStyle = textStyle,
                                charWidthPx = charWidthPx,
                                showPlaceholder = content.sections.size == 1,
                                focusRequester = focusRequester,
                                viewportHeight = { scrollState.viewportSize },
                                undoneAt = undoneAt,
                                onAim = { offset -> value = value.copy(selection = TextRange(offset)) },
                                onValueChange = onValueChange,
                                onDropChord = actions::moveChordTo,
                                selectedChord = state.selectedChord,
                                onSelectChord = actions::selectChord,
                                onFocused = actions::closeFretPad,
                            )
                            EditorSection.Kind.Staff -> if (showsField) {
                                StaffField(
                                    value = value,
                                    textStyle = textStyle,
                                    focusRequester = focusRequester,
                                    viewportHeight = { scrollState.viewportSize },
                                    undoneAt = undoneAt,
                                    onValueChange = onValueChange,
                                )
                            } else {
                                TabStaffGrid(
                                    lines = (section.start until section.end).map { content.lines[it].line.text },
                                    cursor = selection?.start?.takeIf { holdsSelection && state.fretPadOpen }?.let { StaffCursor(it.line - section.start, it.column) },
                                    textStyle = textStyle,
                                    charWidthPx = charWidthPx,
                                    onCellTapped = { line, column -> actions.staffCellTapped(index, line, column) },
                                    onEditAsText = { actions.editStaffAsText(index) },
                                    onDelete = { actions.deleteStaff(index) },
                                    changeTuningLabel = changeTuningLabel,
                                    onChangeTuning = { onChangeStaffTuning(index) },
                                )
                            }
                        } }
                    }
                }
            }

            if (!padBeside) HorizontalDivider()
            if (showsPad) {
                if (!padBeside) FretPad(onKey = actions::fretPadKey, onDone = actions::closeFretPad, undoRedo = undoRedo)
            } else if (state.fretPadOpen && fretPadDisplay == FretPadDisplay.Replaced) {
                FretPadHiddenBar(
                    onShow = { onFretPadDisplayChange(FretPadDisplay.Kept) },
                    onClose = { onFretPadDisplayChange(FretPadDisplay.Hidden) },
                    undoRedo = undoRedo,
                )
            } else if (selectedChord != null) {
                val (line, chordIndex) = selectedChord
                SelectedChordBar(
                    name = selectedName,
                    onChange = { chordPicker = ChordPickerRequest.Rename(line, chordIndex, selectedName) },
                    onMoveLeft = { actions.moveChord(line, chordIndex, -1) },
                    onMoveRight = { actions.moveChord(line, chordIndex, 1) },
                    onDelete = { actions.removeChord(line, chordIndex) },
                    onClose = actions::deselectChord,
                    undoRedo = undoRedo,
                )
            } else {
                EditorChordBar(
                    usedChords = content.usedChords,
                    onInsertChord = actions::addChordAtCursor,
                    onNewChord = { chordPicker = ChordPickerRequest.AddAtCursor },
                    onInsertSection = actions::insertSectionHeader,
                    onInsertTablature = actions::insertTablature,
                    undoRedo = undoRedo,
                )
            }
        }
        if (padBeside) {
            VerticalDivider()
            FretPad(
                onKey = actions::fretPadKey,
                onDone = actions::closeFretPad,
                undoRedo = undoRedo,
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            )
        }
    }

    chordPicker?.let { request ->
        ChordPickerDialog(
            title = stringResource(id = if (request is ChordPickerRequest.Rename) R.string.action_change_chord else R.string.title_add_chord),
            initialChord = (request as? ChordPickerRequest.Rename)?.current.orEmpty(),
            usedChords = content.usedChords,
            onConfirm = { name ->
                when (request) {
                    ChordPickerRequest.AddAtCursor -> actions.addChordAtCursor(name)
                    is ChordPickerRequest.Rename -> actions.renameChord(request.line, request.chordIndex, name)
                }
                chordPicker = null
            },
            onDismiss = { chordPicker = null }
        )
    }
}

/**
 * A chord drawn above the text: the [chordIndex]th chord of document line [line], above character [anchor] of the
 * section's text, or [extraColumns] characters past it when it's past the end of its line
 */
private data class ChordMark(val line: Int, val chordIndex: Int, val name: String, val anchor: Int, val extraColumns: Int)

/** The chords drawn above [section]'s text */
private fun chordMarks(content: EditorContent, section: EditorSection): List<ChordMark> {
    val marks = mutableListOf<ChordMark>()
    var lineStart = 0
    for (line in section.start until section.end) {
        val editorLine = content.lines[line].line
        (editorLine as? ChordLine)?.chords?.forEachIndexed { index, chord ->
            val column = chord.offset.coerceAtMost(editorLine.text.length)
            marks += ChordMark(line, index, chord.name, lineStart + column, chord.offset - column)
        }
        lineStart += editorLine.text.length + 1
    }
    return marks
}

/**
 * A section of text, with its chords drawn in the room above each line. A tap only ever moves the cursor, on a chord
 * to the letter it's above, which selects it. Holding a chord, or just beside it, does too, or drags it above another
 * letter of the section.
 */
@Composable
private fun ChordTextField(
    content: EditorContent,
    section: EditorSection,
    value: TextFieldValue,
    textStyle: TextStyle,
    charWidthPx: Float,
    showPlaceholder: Boolean,
    focusRequester: FocusRequester,
    /** As in [showsCursor] */
    viewportHeight: () -> Int,
    /** As in [showsCursor] */
    undoneAt: Int?,
    /** Puts the cursor of the field, which doesn't have the focus yet, at this offset of its text without telling the ViewModel */
    onAim: (offset: Int) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onDropChord: (line: Int, chordIndex: Int, to: DocPosition) -> Unit,
    /** The chord to highlight, or null for none */
    selectedChord: ChordPlace?,
    /** Called for a chord that was tapped, once the cursor is at it */
    onSelectChord: (line: Int, chordIndex: Int) -> Unit,
    onFocused: () -> Unit,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    // where each of the marks was last drawn, to tell which letter one is dragged to
    val chordBounds = remember { mutableMapOf<Int, Rect>() }
    // while a chord is dragged: the letter it would go above
    var dropTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // the chord being held (one of the marks) and how far it has been dragged, or null
    var held by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    val haptics = LocalHapticFeedback.current
    val systemConfiguration = LocalViewConfiguration.current
    val fieldConfiguration = remember(systemConfiguration) { FieldViewConfiguration(systemConfiguration) }
    val currentFieldConfiguration by rememberUpdatedState(fieldConfiguration)
    val dropColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
    val fieldStyle = textStyle.copy(
        lineHeight = LINE_HEIGHT_EM.em,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None),
    )
    val fontSizePx = with(LocalDensity.current) { EDITOR_FONT_SIZE_SP.sp.toPx() }
    val marks = chordMarks(content, section)
    val currentMarks by rememberUpdatedState(marks)
    val currentOnDropChord by rememberUpdatedState(onDropChord)
    val currentText by rememberUpdatedState(value.text)
    val keyboardController = LocalSoftwareKeyboardController.current
    var isFocused by remember { mutableStateOf(false) }
    val currentOnAim by rememberUpdatedState(onAim)
    val currentValue by rememberUpdatedState(value)
    // whether onAim moved the cursor, which nothing was told yet
    var isAimed by remember { mutableStateOf(false) }

    // whether the finger that's down is on a chord's name, so the field shouldn't move the cursor to it
    var isOnChord by remember { mutableStateOf(false) }

    // the touch handler keeps the functions it started with, so they can only use what's current
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnSelectChord by rememberUpdatedState(onSelectChord)
    val currentSection by rememberUpdatedState(section)
    fun chordTapped(mark: ChordMark) {
        isAimed = false
        currentOnValueChange(currentValue.copy(selection = TextRange(mark.anchor.coerceAtMost(currentValue.text.length)), composition = null))
        focusRequester.requestFocus()
        keyboardController?.show()
        currentOnSelectChord(mark.line, mark.chordIndex)
    }

    /** Where the chord [mark] would go if it was dropped after dragging it this far */
    fun targetOf(mark: Int, dragged: Offset): Pair<Int, Int>? {
        val textLayout = layout ?: return null
        val bounds = chordBounds[mark] ?: return null
        // a chord's left edge is at the letter it's above
        val corner = Offset(bounds.left + charWidthPx / 2, bounds.center.y) + dragged
        return dropTarget(textLayout, currentText, corner, charWidthPx)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.hasFocus }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val sideways = if (down.type == PointerType.Touch) CHORD_REACH_SIDEWAYS.toPx() else 0f
                    val upright = if (down.type == PointerType.Touch) CHORD_REACH_UPRIGHT.toPx() else 0f
                    val index = chordNear(chordBounds, down.position, sideways, upright)
                    val touchedMark = index?.takeIf { chordBounds[it]?.contains(down.position) == true }?.let(currentMarks::getOrNull)
                    isOnChord = touchedMark != null
                    // a tap gives the field the focus before it moves the cursor, and the field scrolls to where its cursor is then
                    if (!isFocused) layout?.let {
                        isAimed = true
                        currentOnAim(touchedMark?.anchor?.coerceAtMost(currentText.length) ?: it.getOffsetForPosition(down.position))
                    }
                    // taps stay the field's own, so only its long press has to be kept from selecting a word
                    currentFieldConfiguration.ignoresLongPress = index != null
                    if (index == null) return@awaitEachGesture
                    if (!awaitHold(down)) {
                        // one that's consumed already was cancelled
                        val isTap = currentEvent.changes.singleOrNull()?.changedToUp() == true
                        if (touchedMark != null && isTap) {
                            // the field has to see the tap first: it closes the menu it may have open for selected text
                            awaitPointerEvent(PointerEventPass.Final)
                            chordTapped(touchedMark)
                        }
                        // or the field would ignore what's typed next
                        isOnChord = false
                        return@awaitEachGesture
                    }

                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    isAimed = false
                    isOnChord = true
                    try {
                        held = index to Offset.Zero
                        val dragged = dragHeld(down) { by ->
                            held = index to by
                            dropTarget = targetOf(index, by)
                        }
                        val mark = currentMarks.getOrNull(index)
                        when {
                            dragged == null || mark == null -> {}
                            dragged == Offset.Zero -> {
                                awaitPointerEvent(PointerEventPass.Final)
                                chordTapped(mark)
                            }
                            else -> targetOf(index, dragged)?.let { currentOnDropChord(mark.line, mark.chordIndex, positionOf(currentText, currentSection.start, it)) }
                        }
                    } finally {
                        isOnChord = false
                        held = null
                        dropTarget = null
                    }
                }
            }
            .drawBehind {
                val textLayout = layout ?: return@drawBehind
                val (offset, extraColumns) = dropTarget ?: return@drawBehind
                val (visualLine, x) = chordPlace(textLayout, offset, extraColumns, charWidthPx)
                drawRect(
                    color = dropColor,
                    topLeft = Offset(x, textLayout.getLineBaseline(visualLine) - fontSizePx),
                    size = Size(charWidthPx, fontSizePx * 1.25f),
                )
            }
    ) {
        CompositionLocalProvider(LocalViewConfiguration provides fieldConfiguration) {
            BasicTextField(
                value = value,
                onValueChange = { if (!isOnChord) onValueChange(it) },
                textStyle = fieldStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = SectionHeaderTransformation,
                onTextLayout = { layout = it },
                decorationBox = { innerTextField ->
                    Box {
                        if (showPlaceholder && value.text.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.hint_visual_editor_line),
                                style = fieldStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        if (!it.isFocused) return@onFocusChanged
                        onFocused()
                        // the tap finds the cursor where it goes already, so the field doesn't report it as moved
                        if (isAimed) onValueChange(currentValue)
                        isAimed = false
                    }
                    .showsCursor({ layout }, value.selection.end, viewportHeight, undoneAt)
            )
        }

        Layout(
            modifier = Modifier.matchParentSize(),
            content = {
                marks.forEachIndexed { index, mark ->
                    PlacedChordName(
                        name = mark.name,
                        isSelected = selectedChord == ChordPlace(mark.line, mark.chordIndex),
                        dragged = held?.takeIf { it.first == index }?.second,
                        onTap = { chordTapped(mark) },
                    )
                }
            }
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(Constraints()) }
            val textLayout = layout
            chordBounds.clear()
            layout(constraints.maxWidth, constraints.maxHeight) {
                if (textLayout == null || marks.size != placeables.size) return@layout
                val gap = 4.dp.roundToPx()
                val lastRight = mutableMapOf<Int, Int>()
                marks.indices
                    .map { i -> i to chordPlace(textLayout, marks[i].anchor, marks[i].extraColumns, charWidthPx) }
                    .sortedWith(compareBy({ it.second.first }, { it.second.second }))
                    .forEach { (i, place) ->
                        val (visualLine, x) = place
                        val placeable = placeables[i]
                        val left = maxOf(x.toInt(), lastRight[visualLine] ?: 0)
                            .coerceAtMost((constraints.maxWidth - placeable.width).coerceAtLeast(0))
                        lastRight[visualLine] = left + placeable.width + gap
                        val top = (textLayout.getLineBaseline(visualLine) - fontSizePx - placeable.height)
                            .toInt()
                            .coerceAtLeast(textLayout.getLineTop(visualLine).toInt())
                        placeable.placeRelative(left, top)
                        chordBounds[i] = Rect(left.toFloat(), top.toFloat(), (left + placeable.width).toFloat(), (top + placeable.height).toFloat())
                    }
            }
        }
    }
}

/** The system's touch settings, except that the text field that has these can be told to leave the next long press alone */
private class FieldViewConfiguration(private val system: ViewConfiguration) : ViewConfiguration by system {
    /** Whether the touch that just started isn't the field's to hold */
    var ignoresLongPress = false

    override val longPressTimeoutMillis: Long get() = if (ignoresLongPress) Int.MAX_VALUE.toLong() else system.longPressTimeoutMillis
}

/** The key in [bounds] of the chord nearest to [position], or null if none is within [sideways] and [upright] pixels of it */
private fun chordNear(bounds: Map<Int, Rect>, position: Offset, sideways: Float, upright: Float): Int? = bounds
    .mapValues { (_, chord) ->
        Offset(
            maxOf(chord.left - position.x, position.x - chord.right, 0f),
            maxOf(chord.top - position.y, position.y - chord.bottom, 0f),
        )
    }
    .filterValues { it.x <= sideways && it.y <= upright }
    .minByOrNull { it.value.getDistanceSquared() }
    ?.key

/** Waits while the finger that went [down] stays where it is; returns whether it did for as long as a long press takes */
private suspend fun AwaitPointerEventScope.awaitHold(down: PointerInputChange): Boolean =
    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        do {
            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
            val change = changes.singleOrNull()
            val isStill = change != null && change.pressed && (change.position - down.position).getDistance() <= viewConfiguration.touchSlop
        } while (isStill)
    } == null

/**
 * Follows the finger that went [down] until it's let go, keeping it from the text and from scrolling once it moves. Calls
 * [onDrag] with how far it has gone, and returns that: zero if it stayed where it was, or null if the touch was cancelled.
 */
private suspend fun AwaitPointerEventScope.dragHeld(down: PointerInputChange, onDrag: (Offset) -> Unit): Offset? {
    var by = Offset.Zero
    // a finger is never quite still, so it has to go further than that to count as dragging
    var moved = false
    while (true) {
        val changes = awaitPointerEvent(PointerEventPass.Initial).changes
        val change = changes.firstOrNull { it.id == down.id } ?: return null
        val isCancelled = change.isConsumed
        by += change.positionChangeIgnoreConsumed()
        val isUp = change.changedToUpIgnoreConsumed()
        if (!isUp && by.getDistance() > viewConfiguration.touchSlop) moved = true
        // one that stays is a tap to the field
        if (moved) changes.forEach { it.consume() }
        if (isUp) return if (isCancelled) null else if (moved) by else Offset.Zero
        if (moved) onDrag(by)
    }
}

/**
 * Scrolls a text field so its cursor (at [offset] of its text, laid out as [layout]) is in sight: when the keyboard
 * leaves less room than before, and when undo or redo moves it, which [undoneAt] changes for.
 */
@Composable
private fun Modifier.showsCursor(layout: () -> TextLayoutResult?, offset: Int, viewportHeight: () -> Int, undoneAt: Int?): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var isFocused by remember { mutableStateOf(false) }
    val currentOffset by rememberUpdatedState(offset)
    suspend fun show() {
        val textLayout = snapshotFlow(layout).filterNotNull().first()
        val cursor = textLayout.getCursorRect(currentOffset.coerceIn(0, textLayout.layoutInput.text.length))
        // with some of the line below it
        requester.bringIntoView(cursor.copy(bottom = cursor.bottom + cursor.height / 2))
    }
    // the field itself only follows its cursor when that moves, not when the keyboard then opens over it
    LaunchedEffect(requester) {
        snapshotFlow(viewportHeight).collectLatest {
            // it changes with every frame the keyboard slides, so scroll once, when it's there
            delay(KEYBOARD_SETTLED)
            if (isFocused) show()
        }
    }
    LaunchedEffect(undoneAt) { if (undoneAt != null) show() }
    return bringIntoViewRequester(requester).onFocusChanged { isFocused = it.isFocused }
}

/** The visual line a chord above character [offset] (or [extraColumns] past it) is drawn above, and how far from the left */
private fun chordPlace(layout: TextLayoutResult, offset: Int, extraColumns: Int, charWidthPx: Float): Pair<Int, Float> {
    val anchor = offset.coerceIn(0, layout.layoutInput.text.length)
    val visualLine = layout.getLineForOffset(anchor)
    return visualLine to layout.getHorizontalPosition(anchor, usePrimaryDirection = true) + extraColumns * charWidthPx
}

/** The place in the document of [target], a character of [text] (which starts at [firstLine]) and how many columns past it */
private fun positionOf(text: String, firstLine: Int, target: Pair<Int, Int>): DocPosition =
    EditorContent.positionIn(text, firstLine, target.first).let { it.copy(column = it.column + target.second) }

/**
 * Where a chord dropped at [position] goes, above the nearest line of text: the offset of the character under it in
 * [text], and how many characters past the end of its line it is
 */
private fun dropTarget(layout: TextLayoutResult, text: String, position: Offset, charWidthPx: Float): Pair<Int, Int> {
    val visualLine = layout.getLineForVerticalPosition(position.y.coerceIn(0f, (layout.size.height - 1f).coerceAtLeast(0f)))
    return columnAt(layout, text, visualLine, position.x.coerceAtLeast(0f), charWidthPx)
}

/**
 * The offset in [text] of the character [x] pixels along [visualLine], and how many characters past the end of its
 * line that is
 */
private fun columnAt(layout: TextLayoutResult, text: String, visualLine: Int, x: Float, charWidthPx: Float): Pair<Int, Int> {
    val lineEnd = layout.getLineEnd(visualLine, visibleEnd = true)
    val lineRight = layout.getHorizontalPosition(lineEnd, usePrimaryDirection = true)
    if (x > lineRight) {
        // past the end of the text: keep the column it's in
        val extra = ((x - lineRight) / charWidthPx).toInt()
        val endsLogicalLine = lineEnd >= text.length || text[lineEnd] == '\n'
        return if (endsLogicalLine) lineEnd to extra else lineEnd to 0
    }
    var offset = layout.getOffsetForPosition(Offset(x, layout.getLineBaseline(visualLine) - 1))
    // the offset is the nearest boundary between letters; the chord goes above the letter at [x]
    if (offset > layout.getLineStart(visualLine) && layout.getHorizontalPosition(offset, usePrimaryDirection = true) > x) offset--
    return offset to 0
}

/** Bolds lines that are section headings such as `[Chorus]`, without moving any characters */
private val SectionHeaderTransformation = VisualTransformation { text ->
    val heading = Regex("^\\s*\\[[^\\[\\]]+]\\s*$", RegexOption.MULTILINE)
    val styled = buildAnnotatedString {
        append(text)
        heading.findAll(text.text).forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1) }
    }
    TransformedText(styled, OffsetMapping.Identity)
}

/**
 * A staff of tablature: monospace lines that keep their alignment, scrolled sideways rather than wrapped (the
 * sideways scroll gives the field all the width it needs)
 */
@Composable
private fun StaffField(
    value: TextFieldValue,
    textStyle: TextStyle,
    focusRequester: FocusRequester,
    /** As in [showsCursor] */
    viewportHeight: () -> Int,
    /** As in [showsCursor] */
    undoneAt: Int?,
    onValueChange: (TextFieldValue) -> Unit,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
            .horizontalScroll(rememberScrollState())
            .padding(8.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = textStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            onTextLayout = { layout = it },
            modifier = Modifier
                .widthIn(min = 200.dp)
                .focusRequester(focusRequester)
                .showsCursor({ layout }, value.selection.end, viewportHeight, undoneAt)
        )
    }
}

/**
 * A chord above the text, moved by [dragged] while it's held (null while it isn't). [ChordTextField] handles touches on
 * it; [onTap] is for screen readers.
 */
@Composable
private fun PlacedChordName(name: String, isSelected: Boolean, dragged: Offset?, onTap: () -> Unit) {
    val optionsLabel = stringResource(id = R.string.action_chord_options)
    Box(
        modifier = Modifier
            .zIndex(if (dragged != null) 1f else 0f)
            .semantics(mergeDescendants = true) {
                selected = isSelected
                onClick(label = optionsLabel) { onTap(); true }
            }
            .graphicsLayer {
                translationX = dragged?.x ?: 0f
                translationY = dragged?.y ?: 0f
            }
    ) {
        ChordName(text = name, fontSizeSp = EDITOR_FONT_SIZE_SP, highlighted = isSelected || dragged != null)
    }
}

/** Undo and Redo, each disabled while there's nothing for it to do */
@Composable
private fun UndoRedoButtons(canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit) {
    Row {
        IconButton(onClick = onUndo, enabled = canUndo) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(id = R.string.generic_action_undo))
        }
        IconButton(onClick = onRedo, enabled = canRedo) {
            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(id = R.string.generic_action_redo))
        }
    }
}

/**
 * The bar under the editor: [undoRedo], which stays put, and beside it a section heading, the chords already in the
 * tab, a new chord, or a staff of tablature, each added at the cursor
 */
@Composable
private fun EditorChordBar(
    usedChords: List<String>,
    onInsertChord: (String) -> Unit,
    onNewChord: () -> Unit,
    onInsertSection: (String) -> Unit,
    onInsertTablature: () -> Unit,
    undoRedo: @Composable () -> Unit,
) {
    val sections = listOf(
        R.string.section_intro, R.string.section_verse, R.string.section_pre_chorus, R.string.section_chorus,
        R.string.section_bridge, R.string.section_solo, R.string.section_outro,
    ).map { stringResource(id = it) }
    var sectionMenuExpanded by remember { mutableStateOf(false) }
    val addIcon = @Composable { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        undoRedo()
        VerticalDivider(modifier = Modifier.height(24.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
                .padding(start = 8.dp, end = 16.dp)
        ) {
            Box {
                AssistChip(
                    onClick = { sectionMenuExpanded = true },
                    label = { Text(stringResource(id = R.string.action_add_section)) },
                    leadingIcon = addIcon,
                )
                DropdownMenu(expanded = sectionMenuExpanded, onDismissRequest = { sectionMenuExpanded = false }) {
                    sections.forEach { section ->
                        DropdownMenuItem(
                            text = { Text(section) },
                            onClick = { sectionMenuExpanded = false; onInsertSection(section) }
                        )
                    }
                }
            }
            usedChords.forEach { chord ->
                AssistChip(
                    onClick = { onInsertChord(chord) },
                    label = { Text(chord, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                )
            }
            AssistChip(
                onClick = onNewChord,
                label = { Text(stringResource(id = R.string.label_create_tab_chord)) },
                leadingIcon = addIcon,
            )
            AssistChip(
                onClick = onInsertTablature,
                label = { Text(stringResource(id = R.string.action_add_tablature)) },
                leadingIcon = addIcon,
            )
        }
    }
}

/**
 * What takes [EditorChordBar]'s place while the chord [name] is selected: [undoRedo], and buttons to change, move or
 * delete it, or to go back to that bar
 */
@Composable
private fun SelectedChordBar(
    name: String,
    onChange: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    undoRedo: @Composable () -> Unit,
) {
    val button = @Composable { icon: ImageVector, label: Int, onClick: () -> Unit ->
        IconButton(onClick = onClick) { Icon(icon, contentDescription = stringResource(id = label)) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        undoRedo()
        VerticalDivider(modifier = Modifier.height(24.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        button(Icons.AutoMirrored.Filled.ArrowBack, R.string.action_move_chord_left, onMoveLeft)
        button(Icons.AutoMirrored.Filled.ArrowForward, R.string.action_move_chord_right, onMoveRight)
        button(Icons.Default.Edit, R.string.action_change_chord, onChange)
        button(Icons.Default.Delete, R.string.generic_action_delete, onDelete)
        button(Icons.Default.Close, R.string.generic_action_close, onClose)
    }
}

/** Preview of [DocumentEditor] with a heading, chords and a staff */
@Preview(showBackground = true)
@Composable
private fun DocumentEditorPreview() {
    AppTheme {
        DocumentEditor(
            state = DocumentEditorState(EditorContent.fromMarkup("[Chorus]\n[tab]{ch:Bb}Even if the {ch:F}sun refused to shine\nEven if we {ch:Gm}lived[/tab]\n[tab]e|--0--|\nB|--1--|[/tab]"), selection = null, composition = null, focusRequest = 0),
            actions = object : IDocumentEditorActions {
                override fun sectionTextChanged(sectionIndex: Int, text: String, selection: TextSelection, composition: TextSelection?) {}
                override fun textCopied() {}
                override fun placeCursorAtEnd() {}
                override fun addChordAtCursor(name: String) {}
                override fun selectChord(line: Int, chordIndex: Int) {}
                override fun deselectChord() {}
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
                override fun changeStaffTuning(sectionIndex: Int, kind: NewTabKind, tuning: TabTuning?, wholeTab: Boolean) {}
                override fun undo() {}
                override fun redo() {}
            },
        )
    }
}
