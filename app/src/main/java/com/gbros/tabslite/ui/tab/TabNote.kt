package com.gbros.tabslite.ui.tab

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.withPlainLineBreaks
import kotlin.math.roundToInt

/** The user's private note on the tab, shown above the tab's content; tapping calls [onClick] */
@Composable
fun TabNote(note: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium
    val color = MaterialTheme.colorScheme.onSecondaryContainer
    // not a Card, which would take 48dp for a note of one line and push the music down; Compose widens where it takes touches
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClickLabel = stringResource(R.string.tab_edit_note), role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Notes,
            contentDescription = stringResource(R.string.tab_note_title),
            tint = color,
            // centered on the note's first line
            modifier = Modifier.width(18.dp).height(with(LocalDensity.current) { style.lineHeight.toDp() }),
        )
        Text(text = note, style = style, color = color)
    }
}

/** In place of the user's note on the tab, when it couldn't be loaded, with a button to try again */
@Composable
fun NoteLoadFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Text(
                text = stringResource(R.string.tab_note_load_failed),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp)
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.generic_action_try_again))
            }
        }
    }
}

/** The [note] that's still only on this device, with why; its text can be selected to copy it into the account's note */
@Composable
fun LeftoverNote(note: String, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            Text(text = stringResource(R.string.tab_note_on_device), style = MaterialTheme.typography.labelLarge)
            Text(text = stringResource(R.string.tab_note_on_device_description), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            SelectionContainer { Text(text = note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
            TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.generic_action_delete)) }
        }
    }
}

/** What [TabNoteArea] shows */
private enum class NoteAreaContent { Nothing, Note, LoadFailed, Editor }

/** The user's [note] on the tab, or that it didn't load, or the box they write it in while there's a [draft]; the box grows out from under the note chip */
@Composable
internal fun TabNoteArea(
    note: String?,
    noteState: NoteState,
    draft: TextFieldValue?,
    onDraftChange: (TextFieldValue) -> Unit,
    onEdit: () -> Unit,
    /** Saves the note, or deletes it if the text is empty */
    onSave: (text: String) -> Unit,
    onCancel: () -> Unit,
    /** Loads the note again */
    onRetry: () -> Unit,
    /** The box was laid out here, or closed (null) */
    onEditorMoved: (LayoutCoordinates?) -> Unit,
) {
    val content = when {
        // not "no note": one may be there, which a new note would replace
        noteState == NoteState.Failed -> NoteAreaContent.LoadFailed
        noteState == NoteState.Loading -> NoteAreaContent.Nothing
        draft != null -> NoteAreaContent.Editor
        note != null -> NoteAreaContent.Note
        else -> NoteAreaContent.Nothing
    }
    val padding = Modifier.padding(vertical = 4.dp)
    AnimatedContent(
        // what's fading out keeps the text it had
        targetState = Triple(content, note, draft),
        contentKey = { it.first },
        transitionSpec = { fadeIn() togetherWith fadeOut() using SizeTransform() },
        label = "note",
    ) { (shown, shownNote, shownDraft) ->
        when (shown) {
            NoteAreaContent.Nothing -> {}
            NoteAreaContent.Note -> TabNote(shownNote.orEmpty(), onClick = onEdit, modifier = padding)
            NoteAreaContent.LoadFailed -> NoteLoadFailed(onRetry = onRetry, modifier = padding)
            NoteAreaContent.Editor -> NoteEditor(
                draft = shownDraft ?: TextFieldValue(),
                onDraftChange = onDraftChange,
                hasNote = shownNote != null,
                onSave = onSave,
                onCancel = onCancel,
                onMoved = onEditorMoved,
                // its buttons have room of their own below
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** The box to write or change the user's private note in; saving an empty one deletes it, and Back closes it without saving. */
@Composable
private fun NoteEditor(
    draft: TextFieldValue,
    onDraftChange: (TextFieldValue) -> Unit,
    /** Whether there's a note to delete */
    hasNote: Boolean,
    onSave: (text: String) -> Unit,
    onCancel: () -> Unit,
    /** The box was laid out here, or closed (null) */
    onMoved: (LayoutCoordinates?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    // ready to type, with the keyboard open
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    BackHandler(onBack = onCancel)
    DisposableEffect(Unit) { onDispose { onMoved(null) } }
    // a phone on its side only has room for a few lines above the keyboard
    val short = LocalWindowInfo.current.containerDpSize.height < SHORT_WINDOW_HEIGHT

    Column(modifier = Modifier.onGloballyPositioned { onMoved(it) }.then(modifier).fillMaxWidth()) {
        OutlinedTextField(
            value = draft.copy(text = draft.text.withPlainLineBreaks()),
            onValueChange = { onDraftChange(if (it.text.length <= TabRepository.MAX_NOTE_LENGTH) it else it.copy(text = it.text.take(TabRepository.MAX_NOTE_LENGTH))) },
            label = { Text(stringResource(R.string.tab_note_title)) },
            placeholder = { Text(stringResource(R.string.tab_note_hint)) },
            minLines = 2,
            maxLines = if (short) 2 else 8,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
        )
        // laid out less tall than a button's 48dp, which would leave a gap above the music; Compose still widens where they take touches
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Row(modifier = Modifier.align(Alignment.End)) {
                if (hasNote) NoteEditorButton(stringResource(R.string.generic_action_delete)) { onSave("") }
                NoteEditorButton(stringResource(R.string.generic_action_cancel), onCancel)
                NoteEditorButton(stringResource(R.string.generic_action_save)) { onSave(draft.text) }
            }
        }
    }
}

/** A button called [text] under the box a note is written in, no taller than it needs to be */
@Composable
private fun NoteEditorButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), modifier = Modifier.heightIn(min = NOTE_BUTTON_HEIGHT)) {
        Text(text)
    }
}

/** The height of the buttons under the box a note is written in, unless large text needs more */
private val NOTE_BUTTON_HEIGHT = 32.dp

/** Windows less tall than this get the small note box */
private val SHORT_WINDOW_HEIGHT = 480.dp

/** How far to move the tab up for the box the user writes their note in to stay clear of the keyboard; the tab may be too short to scroll there */
@Stable
internal class NoteAboveKeyboard {
    /** How far up to draw the tab, in pixels */
    var shift by mutableIntStateOf(0)
        private set

    /** Where the tab's list is, moved up or not */
    var list: LayoutCoordinates? = null

    /** Where the box is, or null while it's closed */
    var editor: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())

    /** The box's height in pixels, or null while it's closed */
    val editorHeight: Int? get() = editor?.takeIf { it.isAttached }?.size?.height

    /** Moves the tab so the bottom of the box is above the keyboard, [keyboardHeight] pixels tall */
    fun update(keyboardHeight: Int) {
        val list = list?.takeIf { it.isAttached }
        val editor = editor?.takeIf { it.isAttached }
        if (list == null || editor == null || keyboardHeight == 0) {
            shift = 0
            return
        }
        val root = list.findRootCoordinates()
        // measured in the list's parent, which the shift doesn't move
        val listTop = list.parentLayoutCoordinates?.localPositionOf(list)?.y ?: 0f
        val parentTop = root.localPositionOf(list).y - listTop
        val bottom = parentTop + list.localPositionOf(editor).y + editor.size.height
        shift = (bottom - (root.size.height - keyboardHeight)).roundToInt().coerceAtLeast(0)
    }
}

/** Keeps the box the user writes their note in above the keyboard, as it opens and while they type [draft]; the user can still scroll the tab */
@Composable
internal fun rememberNoteAboveKeyboard(draft: TextFieldValue?): NoteAboveKeyboard {
    val noteAboveKeyboard = remember { NoteAboveKeyboard() }
    val currentDraft by rememberUpdatedState(draft)
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(keyboard, density) {
        snapshotFlow { Triple(keyboard.getBottom(density), noteAboveKeyboard.editorHeight, currentDraft) }
            .collect { (keyboardHeight) -> noteAboveKeyboard.update(keyboardHeight) }
    }
    return noteAboveKeyboard
}

/** Preview of a note. */
@Composable @Preview(showBackground = true)
private fun TabNotePreview() {
    AppTheme {
        TabNote(note = "Capo 2 when playing with Sam.\nSkip the second bridge.", onClick = {}, modifier = Modifier.padding(8.dp))
    }
}

/** Preview of a note that's still only on this device */
@Composable @Preview(showBackground = true)
private fun LeftoverNotePreview() {
    AppTheme {
        LeftoverNote(note = "Skip the second bridge.", onDelete = {}, modifier = Modifier.padding(8.dp))
    }
}

/** Preview of the box a note is written in. */
@Composable @Preview(showBackground = true)
private fun NoteEditorPreview() {
    AppTheme {
        NoteEditor(draft = TextFieldValue("Capo 2 when playing with Sam."), onDraftChange = {}, hasNote = true, onSave = {}, onCancel = {}, onMoved = {})
    }
}
