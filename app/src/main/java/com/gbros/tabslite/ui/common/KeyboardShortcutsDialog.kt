package com.gbros.tabslite.ui.common

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.tab.tabShortcutHelp
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.ShortcutHelp
import com.gbros.tabslite.utilities.ShortcutHelpGroup

/** The list of keyboard shortcuts in [groups]. The app shows its own, as Samsung's list leaves out what apps offer. */
@Composable
fun KeyboardShortcutsDialog(groups: List<ShortcutHelpGroup>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shortcut_list)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEach { group ->
                    Text(
                        text = stringResource(group.title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                    )
                    group.shortcuts.forEach { shortcut ->
                        Row(
                            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(shortcut.label), modifier = Modifier.weight(1f))
                            Text(shortcutKeys(shortcut), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.generic_action_close)) } },
    )
}

/** The keys of [shortcut] as they're written on a keyboard, such as "Ctrl ↑" */
internal fun shortcutKeys(shortcut: ShortcutHelp): String = listOfNotNull(
    "Ctrl".takeIf { shortcut.modifiers and KeyEvent.META_CTRL_ON != 0 },
    "Alt".takeIf { shortcut.modifiers and KeyEvent.META_ALT_ON != 0 },
    "Shift".takeIf { shortcut.modifiers and KeyEvent.META_SHIFT_ON != 0 },
    keyName(shortcut.keyCode),
).joinToString(" ")

/** What's written on the key [keyCode] */
private fun keyName(keyCode: Int): String = when (keyCode) {
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> ('0' + (keyCode - KeyEvent.KEYCODE_0)).toString()
    in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> ('A' + (keyCode - KeyEvent.KEYCODE_A)).toString()
    else -> KEY_NAMES[keyCode] ?: KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
}

/** The keys whose names in Android aren't what's written on them */
private val KEY_NAMES = mapOf(
    KeyEvent.KEYCODE_DPAD_UP to "↑",
    KeyEvent.KEYCODE_DPAD_DOWN to "↓",
    KeyEvent.KEYCODE_DPAD_LEFT to "←",
    KeyEvent.KEYCODE_DPAD_RIGHT to "→",
    KeyEvent.KEYCODE_EQUALS to "+",
    KeyEvent.KEYCODE_MINUS to "−",
    KeyEvent.KEYCODE_SLASH to "/",
    KeyEvent.KEYCODE_ENTER to "Enter",
    KeyEvent.KEYCODE_ESCAPE to "Esc",
    KeyEvent.KEYCODE_FORWARD_DEL to "Delete",
)

@Preview
@Composable
private fun KeyboardShortcutsDialogPreview() {
    AppTheme { KeyboardShortcutsDialog(listOf(tabShortcutHelp(playlistNavigation = true)), onDismiss = {}) }
}
