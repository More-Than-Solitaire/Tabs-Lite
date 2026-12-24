package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.tuner.TuningName

/** An instrument or tuning to pick in an [InstrumentTuningPicker] */
data class PickerOption<T>(
    /** What picking it gives */
    val value: T,
    /** Its name, on the button while it's picked */
    val label: String,
    /** Its name in the menu */
    val menuLabel: String = label,
    /** Shown beside its name, if any */
    val icon: ImageVector? = null,
    /** Whether it's marked as needing Pro */
    val isPlus: Boolean = false,
)

/**
 * Two buttons that open menus to pick an instrument and a tuning. Either is left out when there's only one to pick.
 * [onInstrumentSelected] and [onTuningSelected] are called with one that isn't picked already.
 */
@Composable
fun <I, T> InstrumentTuningPicker(
    instruments: List<PickerOption<I>>,
    instrument: I,
    onInstrumentSelected: (I) -> Unit,
    tunings: List<PickerOption<T>>,
    /** Null if none is picked, or there's none */
    tuning: T?,
    onTuningSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the user has Pro, which only matters if some options need it */
    isPlus: Boolean = true,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        if (instruments.size > 1) {
            val picked = instruments.firstOrNull { it.value == instrument }
            DropdownButton(
                label = picked?.label.orEmpty(),
                icon = picked?.icon,
                filled = true,
                menuDescription = stringResource(R.string.chord_instrument_menu_description),
            ) { close ->
                instruments.forEach { option ->
                    MenuOption(option, selected = option == picked, isPlus = isPlus) {
                        close()
                        if (option != picked) onInstrumentSelected(option.value)
                    }
                }
            }
        }

        if (tunings.size > 1) {
            val picked = tunings.firstOrNull { it.value == tuning }
            DropdownButton(
                label = picked?.label ?: stringResource(R.string.action_set_tuning),
                icon = null,
                filled = false,
                menuDescription = stringResource(R.string.chord_tuning_menu_description),
            ) { close ->
                tunings.forEach { option ->
                    MenuOption(option, selected = option == picked, isPlus = isPlus) {
                        close()
                        if (option != picked) onTuningSelected(option.value)
                    }
                }
            }
        }
    }
}

/** The name of a tuning called [name] (null if it has none) with its [notes], or just the notes */
@Composable
fun tuningNameWithNotes(name: TuningName?, notes: String): String =
    name?.let { stringResource(R.string.chord_tuning_name_with_notes, stringResource(it.nameRes), notes) } ?: notes

/** The icon shown beside this instrument's name */
@Composable
fun Instrument.icon(): ImageVector = when (this) {
    Instrument.Guitar, Instrument.SevenStringGuitar -> ImageVector.vectorResource(id = R.drawable.ic_tabslite_guitar)
    Instrument.Bass -> ImageVector.vectorResource(id = R.drawable.ic_bass)
    Instrument.Ukulele -> ImageVector.vectorResource(id = R.drawable.ic_ukulele)
    Instrument.Banjo, Instrument.TenorBanjo -> ImageVector.vectorResource(id = R.drawable.ic_banjo)
    Instrument.Piano -> Icons.Filled.Piano
}

/** A button showing [label] that opens a menu drawn by [menuContent], which is passed a function that closes it. */
@Composable
private fun DropdownButton(
    label: String,
    icon: ImageVector?,
    filled: Boolean,
    menuDescription: String,
    menuContent: @Composable (close: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        val content: @Composable () -> Unit = {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(imageVector = Icons.Filled.ArrowDropDown, contentDescription = menuDescription)
        }
        if (filled) {
            FilledTonalButton(onClick = { expanded = true }) { content() }
        } else {
            OutlinedButton(onClick = { expanded = true }) { content() }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            menuContent { expanded = false }
        }
    }
}

/** A menu item for [option], with a check if it's [selected] and a Pro badge if it needs Pro */
@Composable
private fun MenuOption(option: PickerOption<*>, selected: Boolean, isPlus: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(option.menuLabel) },
        onClick = onClick,
        leadingIcon = option.icon?.let { { Icon(imageVector = it, contentDescription = null) } },
        trailingIcon = if (option.isPlus || selected) {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (option.isPlus) ProBadge(isPlus = isPlus)
                    if (selected) Icon(imageVector = Icons.Filled.Check, contentDescription = stringResource(R.string.chord_option_selected))
                }
            }
        } else null,
    )
}
