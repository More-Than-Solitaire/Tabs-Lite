package com.gbros.tabslite.ui.create

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.editor.StaffCursor
import com.gbros.tabslite.data.tab.editor.TabStaff
import com.gbros.tabslite.ui.theme.AppTheme

/** The space around a staff's text, inside its background */
private val STAFF_PADDING = 8.dp

/**
 * A staff of tablature shown as a grid: tapping a cell puts the cursor there for the fret pad. Lines keep their
 * alignment and scroll sideways rather than wrapping.
 */
@Composable
fun TabStaffGrid(
    lines: List<String>,
    cursor: StaffCursor?,
    textStyle: TextStyle,
    charWidthPx: Float,
    onCellTapped: (line: Int, column: Int) -> Unit,
    onEditAsText: () -> Unit,
    onDelete: () -> Unit,
    /** What the menu calls [onChangeTuning], or null to leave it out */
    changeTuningLabel: String? = null,
    onChangeTuning: () -> Unit = {},
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
    val currentOnCellTapped by rememberUpdatedState(onCellTapped)
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(cursor?.column, scroll.viewportSize) {
        val column = cursor?.column ?: return@LaunchedEffect
        val left = column * charWidthPx
        val viewport = scroll.viewportSize
        if (viewport > 0 && (left < scroll.value || left + charWidthPx * 2 > scroll.value + viewport)) {
            scroll.animateScrollTo((left - viewport / 2f).toInt().coerceAtLeast(0))
        }
    }

    // the fret pad can leave little room, so keep the staff it writes in on screen
    val bringIntoView = remember { BringIntoViewRequester() }
    val paddingPx = with(LocalDensity.current) { STAFF_PADDING.toPx() }
    LaunchedEffect(cursor?.line, layout) {
        val textLayout = layout ?: return@LaunchedEffect
        val staff = TabStaff.staffOf(lines, cursor?.line ?: return@LaunchedEffect)
        if (staff.last >= textLayout.lineCount) return@LaunchedEffect
        bringIntoView.bringIntoView(Rect(0f, textLayout.getLineTop(staff.first), 1f, textLayout.getLineBottom(staff.last) + 2 * paddingPx))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .bringIntoViewRequester(bringIntoView)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scroll)
                .padding(STAFF_PADDING)
        ) {
            Text(
                text = lines.joinToString("\n"),
                style = textStyle,
                softWrap = false,
                onTextLayout = { layout = it },
                modifier = Modifier
                    .drawBehind {
                        val textLayout = layout ?: return@drawBehind
                        if (cursor == null || cursor.line >= textLayout.lineCount) return@drawBehind
                        val text = lines.getOrNull(cursor.line).orEmpty()
                        // a two-digit fret is one note: highlight both digits
                        val wide = text.getOrNull(cursor.column)?.isDigit() == true && text.getOrNull(cursor.column + 1)?.isDigit() == true
                        val top = textLayout.getLineTop(cursor.line)
                        drawRect(
                            color = highlight,
                            topLeft = Offset(cursor.column * charWidthPx, top),
                            size = Size(charWidthPx * (if (wide) 2 else 1), textLayout.getLineBottom(cursor.line) - top),
                        )
                    }
                    .pointerInput(charWidthPx) {
                        detectTapGestures { position ->
                            val textLayout = layout ?: return@detectTapGestures
                            val line = textLayout.getLineForVerticalPosition(position.y)
                            currentOnCellTapped(line, (position.x / charWidthPx).toInt())
                        }
                    }
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(id = R.string.generic_action_more))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(id = R.string.action_edit_as_text)) },
                    onClick = { menuExpanded = false; onEditAsText() }
                )
                if (changeTuningLabel != null) {
                    DropdownMenuItem(
                        text = { Text(changeTuningLabel) },
                        onClick = { menuExpanded = false; onChangeTuning() }
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(id = R.string.action_delete_tablature)) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

/**
 * Keys for writing tablature, shown instead of the keyboard while a staff has the cursor: frets, techniques,
 * moving the cursor, and adding or removing columns. [undoRedo] goes in its top row, beside Done.
 */
@Composable
fun FretPad(onKey: (FretPadKey) -> Unit, onDone: () -> Unit, undoRedo: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            undoRedo()
            Text(
                text = stringResource(id = R.string.message_fret_pad_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp)
            )
            TextButton(onClick = onDone) {
                Text(stringResource(id = R.string.generic_action_done))
            }
        }
        KeyRow {
            (1..9).plus(0).forEach { digit -> PadKey(label = digit.toString(), onClick = { onKey(FretPadKey.Digit(digit)) }) }
        }
        KeyRow {
            TabStaff.SYMBOLS.forEach { symbol -> PadKey(label = symbol.toString(), onClick = { onKey(FretPadKey.Symbol(symbol)) }) }
            PadKey(label = "|", description = stringResource(id = R.string.action_add_bar_line), onClick = { onKey(FretPadKey.Bar) })
        }
        KeyRow {
            PadKey(icon = Icons.AutoMirrored.Filled.ArrowBack, description = stringResource(id = R.string.action_previous_column), onClick = { onKey(FretPadKey.Left) }, isArrow = true)
            PadKey(icon = Icons.Default.KeyboardArrowUp, description = stringResource(id = R.string.action_string_above), onClick = { onKey(FretPadKey.Up) }, isArrow = true)
            PadKey(icon = Icons.Default.KeyboardArrowDown, description = stringResource(id = R.string.action_string_below), onClick = { onKey(FretPadKey.Down) }, isArrow = true)
            PadKey(icon = Icons.AutoMirrored.Filled.ArrowForward, description = stringResource(id = R.string.action_next_column), onClick = { onKey(FretPadKey.Right) }, isArrow = true)
            PadKey(icon = Icons.Default.Add, description = stringResource(id = R.string.action_insert_column), onClick = { onKey(FretPadKey.InsertColumn) })
            PadKey(icon = Icons.Default.Remove, description = stringResource(id = R.string.action_delete_column), onClick = { onKey(FretPadKey.DeleteColumn) })
            PadKey(icon = Icons.AutoMirrored.Filled.Backspace, description = stringResource(id = R.string.action_clear_note), onClick = { onKey(FretPadKey.Clear) })
        }
    }
}

/** A row of the fret pad, its keys sharing the width */
@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth(), content = content)
}

/** A key of the fret pad, showing [icon] if given or else [label]; [description] is what screen readers say, and an [isArrow] key stands out */
@Composable
private fun RowScope.PadKey(onClick: () -> Unit, label: String? = null, icon: ImageVector? = null, description: String? = null, isArrow: Boolean = false) {
    FilledTonalButton(
        onClick = onClick,
        colors = if (isArrow) {
            ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
        contentPadding = PaddingValues(0.dp),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .weight(1f)
            .height(44.dp)
            .then(if (description != null && icon == null) Modifier.semantics { contentDescription = description } else Modifier)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
        } else {
            Text(label.orEmpty(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * In the fret pad's place once a keyboard is used: says that it's hidden, with buttons to show it ([onShow]) or close
 * this ([onClose]). [undoRedo] is where the pad has it. The navigation bar is under the review button, below this.
 */
@Composable
fun FretPadHiddenBar(onShow: () -> Unit, onClose: () -> Unit, undoRedo: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        undoRedo()
        Text(
            text = stringResource(id = R.string.message_fret_pad_hidden),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        )
        TextButton(onClick = onShow) {
            Text(stringResource(id = R.string.action_show_fret_pad))
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Default.Close, contentDescription = stringResource(id = R.string.generic_action_close))
        }
    }
}

/** Preview of [FretPadHiddenBar] */
@Composable
@Preview
private fun FretPadHiddenBarPreview() {
    AppTheme {
        FretPadHiddenBar(onShow = {}, onClose = {}, undoRedo = {})
    }
}

/** Preview of [FretPad] */
@Preview(showBackground = true)
@Composable
private fun FretPadPreview() {
    AppTheme {
        FretPad(onKey = {}, onDone = {}, undoRedo = {})
    }
}
