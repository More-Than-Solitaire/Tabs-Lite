package com.gbros.tabslite.view.createtab

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.toFontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.editor.ChordLine
import com.gbros.tabslite.data.tab.editor.LineAddress
import com.gbros.tabslite.data.tab.editor.LineRef
import com.gbros.tabslite.data.tab.editor.RawLine
import com.gbros.tabslite.data.tab.editor.TabDocument
import com.gbros.tabslite.data.tab.editor.TabMarkup
import com.gbros.tabslite.data.tab.editor.previousAddress
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.view.tabview.ChordButton
import kotlin.math.floor

private const val EDITOR_FONT_SIZE_SP = 16f

/**
 * Actions the visual tab editor can perform on its document.
 */
interface IVisualTabEditorActions {
    fun addChord(address: LineAddress, offset: Int, name: String)
    fun renameChord(address: LineAddress, chordIndex: Int, name: String)
    fun moveChord(address: LineAddress, chordIndex: Int, delta: Int)
    fun removeChord(address: LineAddress, chordIndex: Int)
    fun lineTextUpdated(address: LineAddress, text: String)
    fun splitLine(address: LineAddress, offset: Int)
    fun mergeLineWithPrevious(address: LineAddress)
    fun insertLineAfter(address: LineAddress)
    fun deleteLine(address: LineAddress)
    fun insertSectionAfter(address: LineAddress, sectionName: String)
    fun appendLine()
    fun appendTablature()
}

private sealed interface ChordPickerRequest {
    data class Add(val address: LineAddress, val offset: Int) : ChordPickerRequest
    data class Rename(val address: LineAddress, val chordIndex: Int, val current: String) : ChordPickerRequest
}

/**
 * A line to focus once it's composed, with the cursor position to give it.
 */
private data class FocusRequest(val address: LineAddress, val cursor: Int)

/**
 * Visual editor for tab content: each line is shown with its chords above it, as the tab view renders them.
 */
@Composable
fun VisualTabEditor(
    document: TabDocument,
    usedChords: List<String>,
    actions: IVisualTabEditorActions,
    modifier: Modifier = Modifier,
) {
    var chordPicker by remember { mutableStateOf<ChordPickerRequest?>(null) }
    var focusedLine by remember { mutableStateOf<LineAddress?>(null) }
    var pendingFocus by remember { mutableStateOf<FocusRequest?>(null) }
    val lines = document.lines

    val monoFont = remember { Font(R.font.roboto_mono_regular).toFontFamily() }
    val textStyle = TextStyle(
        fontFamily = monoFont,
        fontSize = EDITOR_FONT_SIZE_SP.sp,
        color = MaterialTheme.colorScheme.onSurface
    )
    val textMeasurer = rememberTextMeasurer()
    val charWidthPx = remember(textStyle) {
        textMeasurer.measure("0".repeat(10), textStyle).size.width / 10f
    }

    Column(modifier = modifier) {
        Text(
            text = stringResource(id = R.string.message_visual_editor_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val lineMinWidth = maxWidth - 48.dp // leave room for the line menu button
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(lines) { lineRef ->
                    EditorLineRow(
                        lineRef = lineRef,
                        canMergeWithPrevious = document.previousAddress(lineRef.address) != null,
                        textStyle = textStyle,
                        charWidthPx = charWidthPx,
                        minWidth = lineMinWidth,
                        focusRequest = pendingFocus?.takeIf { it.address == lineRef.address },
                        onFocusRequestHandled = { pendingFocus = null },
                        onFocused = { focusedLine = lineRef.address },
                        onTextChange = { actions.lineTextUpdated(lineRef.address, it) },
                        onSplit = { offset ->
                            actions.splitLine(lineRef.address, offset)
                            pendingFocus = FocusRequest(lineRef.address.copy(line = lineRef.address.line + 1), 0)
                        },
                        onMergeWithPrevious = {
                            document.previousAddress(lineRef.address)?.let { previous ->
                                val previousLine = document.blocks[previous.block].lines[previous.line]
                                val cursor = TabMarkup.parseLine(TabMarkup.serializeLine(previousLine)).text.length
                                actions.mergeLineWithPrevious(lineRef.address)
                                pendingFocus = FocusRequest(previous, cursor)
                            }
                        },
                        onInsertLineBelow = {
                            actions.insertLineAfter(lineRef.address)
                            pendingFocus = FocusRequest(lineRef.address.copy(line = lineRef.address.line + 1), 0)
                        },
                        onDeleteLine = { actions.deleteLine(lineRef.address) },
                        onChordRowTapped = { offset -> chordPicker = ChordPickerRequest.Add(lineRef.address, offset) },
                        onChangeChord = { index, name -> chordPicker = ChordPickerRequest.Rename(lineRef.address, index, name) },
                        onMoveChord = { index, delta -> actions.moveChord(lineRef.address, index, delta) },
                        onDeleteChord = { index -> actions.removeChord(lineRef.address, index) },
                    )
                }
            }
        }

        EditorToolbar(
            onAddLine = {
                actions.appendLine()
                val last = document.lines.lastOrNull()?.address
                if (last != null) pendingFocus = FocusRequest(last.copy(line = last.line + 1), 0)
            },
            onAddSection = { name ->
                val after = focusedLine?.takeIf { address -> lines.any { it.address == address } } ?: lines.last().address
                actions.insertSectionAfter(after, name)
                pendingFocus = FocusRequest(after.copy(line = after.line + 2), 0)
            },
            onAddTablature = actions::appendTablature,
        )
    }

    when (val request = chordPicker) {
        is ChordPickerRequest.Add -> ChordPickerDialog(
            title = stringResource(id = R.string.title_add_chord),
            initialChord = "",
            usedChords = usedChords,
            onConfirm = { name ->
                actions.addChord(request.address, request.offset, name)
                chordPicker = null
            },
            onDismiss = { chordPicker = null }
        )
        is ChordPickerRequest.Rename -> ChordPickerDialog(
            title = stringResource(id = R.string.action_change_chord),
            initialChord = request.current,
            usedChords = usedChords,
            onConfirm = { name ->
                actions.renameChord(request.address, request.chordIndex, name)
                chordPicker = null
            },
            onDismiss = { chordPicker = null }
        )
        null -> {}
    }
}

@Composable
private fun EditorLineRow(
    lineRef: LineRef,
    canMergeWithPrevious: Boolean,
    textStyle: TextStyle,
    charWidthPx: Float,
    minWidth: Dp,
    focusRequest: FocusRequest?,
    onFocusRequestHandled: () -> Unit,
    onFocused: () -> Unit,
    onTextChange: (String) -> Unit,
    onSplit: (offset: Int) -> Unit,
    onMergeWithPrevious: () -> Unit,
    onInsertLineBelow: () -> Unit,
    onDeleteLine: () -> Unit,
    onChordRowTapped: (offset: Int) -> Unit,
    onChangeChord: (index: Int, name: String) -> Unit,
    onMoveChord: (index: Int, delta: Int) -> Unit,
    onDeleteChord: (index: Int) -> Unit,
) {
    val line = lineRef.line
    var fieldValue by remember { mutableStateOf(TextFieldValue(line.text)) }
    var lastSeenText by remember { mutableStateOf(line.text) }
    val focusRequester = remember { FocusRequester() }

    // Keep the local field in sync when the document changes from elsewhere (split, merge, delete, mode switch).
    // This runs during composition rather than in an effect so a stale value can never overwrite newer keystrokes.
    if (line.text != lastSeenText) {
        lastSeenText = line.text
        if (fieldValue.text != line.text) {
            fieldValue = TextFieldValue(line.text, TextRange(fieldValue.selection.start.coerceAtMost(line.text.length)))
        }
    }
    LaunchedEffect(focusRequest) {
        if (focusRequest != null) {
            fieldValue = TextFieldValue(line.text, TextRange(focusRequest.cursor.coerceIn(0, line.text.length)))
            focusRequester.requestFocus()
            onFocusRequestHandled()
        }
    }

    val isHeader = line is ChordLine && line.isSectionHeader
    val fieldStyle = if (isHeader) textStyle.copy(fontWeight = FontWeight.Bold) else textStyle
    val underlineColor = MaterialTheme.colorScheme.outlineVariant

    Row(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
        ) {
            if (line is ChordLine) {
                ChordRow(
                    line = line,
                    charWidthPx = charWidthPx,
                    minWidth = minWidth,
                    onTapped = onChordRowTapped,
                    onChangeChord = onChangeChord,
                    onMoveChord = onMoveChord,
                    onDeleteChord = onDeleteChord,
                )
            }
            BasicTextField(
                value = fieldValue,
                onValueChange = { newValue ->
                    val textChanged = newValue.text != fieldValue.text
                    fieldValue = newValue
                    if (textChanged) {
                        lastSeenText = newValue.text
                        onTextChange(newValue.text)
                    }
                },
                singleLine = true,
                textStyle = fieldStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { onSplit(fieldValue.selection.start) }),
                decorationBox = { innerTextField ->
                    Box {
                        if (fieldValue.text.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.hint_visual_editor_line),
                                style = fieldStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .widthIn(min = minWidth)
                    .then(
                        if (line is RawLine) {
                            Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(2.dp))
                        } else {
                            Modifier.drawBehind {
                                drawLine(underlineColor, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                            }
                        }
                    )
                    .padding(vertical = 4.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged { if (it.isFocused) onFocused() }
                    .onPreviewKeyEvent { event ->
                        // hardware keyboard backspace at the start of a line joins it onto the line above
                        val atStart = fieldValue.selection.collapsed && fieldValue.selection.start == 0
                        if (event.type == KeyEventType.KeyDown && event.key == Key.Backspace && atStart && canMergeWithPrevious) {
                            onMergeWithPrevious()
                            true
                        } else {
                            false
                        }
                    }
            )
        }
        LineMenu(
            canMergeWithPrevious = canMergeWithPrevious,
            onInsertLineBelow = onInsertLineBelow,
            onMergeWithPrevious = onMergeWithPrevious,
            onDeleteLine = onDeleteLine,
        )
    }
}

/**
 * The strip above a line's text that shows its chords. Tapping empty space adds a chord above the character under
 * the tap; tapping a chord opens its menu.
 */
@Composable
private fun ChordRow(
    line: ChordLine,
    charWidthPx: Float,
    minWidth: Dp,
    onTapped: (offset: Int) -> Unit,
    onChangeChord: (index: Int, name: String) -> Unit,
    onMoveChord: (index: Int, delta: Int) -> Unit,
    onDeleteChord: (index: Int) -> Unit,
) {
    val chordGapPx = with(LocalDensity.current) { 4.dp.roundToPx() }
    Layout(
        modifier = Modifier
            .widthIn(min = minWidth)
            .heightIn(min = 28.dp)
            .pointerInput(charWidthPx) {
                detectTapGestures { position -> onTapped(floor(position.x / charWidthPx).toInt().coerceAtLeast(0)) }
            },
        content = {
            line.chords.forEachIndexed { index, chord ->
                ChordChip(
                    name = chord.name,
                    onChange = { onChangeChord(index, chord.name) },
                    onMoveLeft = { onMoveChord(index, -1) },
                    onMoveRight = { onMoveChord(index, 1) },
                    onDelete = { onDeleteChord(index) },
                )
            }
        }
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        var lastRight = 0
        val positions = line.chords.mapIndexed { index, chord ->
            val x = maxOf((chord.offset * charWidthPx).toInt(), lastRight)
            lastRight = x + placeables[index].width + chordGapPx
            x
        }
        val width = maxOf(constraints.minWidth, placeables.indices.maxOfOrNull { positions[it] + placeables[it].width } ?: 0)
        val height = maxOf(constraints.minHeight, placeables.maxOfOrNull { it.height } ?: 0)
        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                placeable.placeRelative(positions[index], height - placeable.height)
            }
        }
    }
}

@Composable
private fun ChordChip(
    name: String,
    onChange: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box {
        ChordButton(text = name, fontSizeSp = EDITOR_FONT_SIZE_SP, onClick = { menuExpanded = true })
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.action_change_chord)) },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                onClick = { menuExpanded = false; onChange() }
            )
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.action_move_chord_left)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) },
                onClick = onMoveLeft // keep the menu open so the chord can be nudged repeatedly
            )
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.action_move_chord_right)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null) },
                onClick = onMoveRight
            )
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.generic_action_delete)) },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                onClick = { menuExpanded = false; onDelete() }
            )
        }
    }
}

@Composable
private fun LineMenu(
    canMergeWithPrevious: Boolean,
    onInsertLineBelow: () -> Unit,
    onMergeWithPrevious: () -> Unit,
    onDeleteLine: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(id = R.string.generic_action_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.action_insert_line_below)) },
                onClick = { expanded = false; onInsertLineBelow() }
            )
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.action_join_with_previous_line)) },
                enabled = canMergeWithPrevious,
                onClick = { expanded = false; onMergeWithPrevious() }
            )
            DropdownMenuItem(
                text = { Text(stringResource(id = R.string.action_delete_line)) },
                onClick = { expanded = false; onDeleteLine() }
            )
        }
    }
}

@Composable
private fun EditorToolbar(
    onAddLine: () -> Unit,
    onAddSection: (String) -> Unit,
    onAddTablature: () -> Unit,
) {
    val sections = listOf(
        R.string.section_intro, R.string.section_verse, R.string.section_pre_chorus, R.string.section_chorus,
        R.string.section_bridge, R.string.section_solo, R.string.section_outro,
    ).map { stringResource(id = it) }
    var sectionMenuExpanded by remember { mutableStateOf(false) }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = onAddLine) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(stringResource(id = R.string.action_add_line))
        }
        Box {
            TextButton(onClick = { sectionMenuExpanded = true }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text(stringResource(id = R.string.action_add_section))
            }
            DropdownMenu(expanded = sectionMenuExpanded, onDismissRequest = { sectionMenuExpanded = false }) {
                sections.forEach { section ->
                    DropdownMenuItem(
                        text = { Text(section) },
                        onClick = { sectionMenuExpanded = false; onAddSection(section) }
                    )
                }
            }
        }
        TextButton(onClick = onAddTablature) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(stringResource(id = R.string.action_add_tablature))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun VisualTabEditorPreview() {
    AppTheme {
        VisualTabEditor(
            document = TabMarkup.parse("[Chorus]\n[tab]{ch:Bb}Even if the {ch:F}sun refused to shine\nEven if we {ch:Gm}lived[/tab]\n[tab]e|--0--|[/tab]"),
            usedChords = listOf("Bb", "F", "Gm"),
            actions = object : IVisualTabEditorActions {
                override fun addChord(address: LineAddress, offset: Int, name: String) {}
                override fun renameChord(address: LineAddress, chordIndex: Int, name: String) {}
                override fun moveChord(address: LineAddress, chordIndex: Int, delta: Int) {}
                override fun removeChord(address: LineAddress, chordIndex: Int) {}
                override fun lineTextUpdated(address: LineAddress, text: String) {}
                override fun splitLine(address: LineAddress, offset: Int) {}
                override fun mergeLineWithPrevious(address: LineAddress) {}
                override fun insertLineAfter(address: LineAddress) {}
                override fun deleteLine(address: LineAddress) {}
                override fun insertSectionAfter(address: LineAddress, sectionName: String) {}
                override fun appendLine() {}
                override fun appendTablature() {}
            },
        )
    }
}
