package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.ui.common.labelResId
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * A gear button that opens a small menu of the settings for how chords are written: flats or
 * sharps, how far they're simplified, and the chord names (English, German or Do Re Mi)
 */
@Composable
fun ChordSettingsButton(
    useFlats: Boolean,
    onUseFlatsToggled: (Boolean) -> Unit,
    simplify: SimplifyChordsUiState,
    /** Null to leave simplifying chords out of the menu */
    onSimplifyClick: (() -> Unit)?,
    notation: ChordNotation,
    onNotationChange: (ChordNotation) -> Unit,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.chord_settings_action))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            // stays open, so the chords can be seen changing behind it
            UseFlatsMenuItem(useFlats = useFlats, onClick = { onUseFlatsToggled(!useFlats) })
            if (onSimplifyClick != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.simplify_title)) },
                    trailingIcon = {
                        Row {
                            if (simplify.active) {
                                Text(
                                    text = stringResource(simplify.shortLabelResId()),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp, end = 4.dp),
                                )
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    },
                    onClick = {
                        expanded = false
                        onSimplifyClick()
                    },
                )
            }
            HorizontalDivider()
            Text(
                text = stringResource(R.string.chord_notation_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            ChordNotation.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelResId())) },
                    leadingIcon = { RadioButton(selected = option == notation, onClick = null) },
                    onClick = { onNotationChange(option) },
                    modifier = Modifier.semantics {
                        role = Role.RadioButton
                        selected = option == notation
                    },
                )
            }
        }
    }
}

/**
 * A "Use flats" menu item with a switch, and an italic "b" in the icon's place
 */
@Composable
fun UseFlatsMenuItem(useFlats: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Row {
                Text(
                    text = "b",
                    fontStyle = FontStyle.Italic,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .width(24.dp)
                        .padding(top = 2.dp)
                        .clearAndSetSemantics { },
                )
                Text(text = stringResource(R.string.tab_use_flats), modifier = Modifier.padding(top = 2.dp, start = 4.dp))
            }
        },
        // the whole item toggles it, so the switch itself takes no clicks
        trailingIcon = { Switch(checked = useFlats, onCheckedChange = null) },
        onClick = onClick,
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(useFlats)
        },
    )
}

@Preview
@Composable
private fun ChordSettingsButtonPreview() {
    AppTheme {
        ChordSettingsButton(
            useFlats = true,
            onUseFlatsToggled = {},
            simplify = SimplifyChordsUiState(level = 1),
            onSimplifyClick = {},
            notation = ChordNotation.German,
            onNotationChange = {},
            initiallyExpanded = true,
        )
    }
}
