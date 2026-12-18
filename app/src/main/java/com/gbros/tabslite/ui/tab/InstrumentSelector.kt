package com.gbros.tabslite.ui.tab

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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.nameRes
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.ui.common.ProBadge
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Picks the chord diagrams' instrument from [instruments] and, if [tunings] has more than one, the tuning; Pro
 * options are marked, and picking one without Pro calls [onNavigateToAccount] instead.
 */
@Composable
fun InstrumentSelector(
    instrument: Instrument,
    tuning: ChordTuning?,
    isPlus: Boolean,
    onInstrumentSelected: (Instrument) -> Unit,
    onTuningSelected: (ChordTuning) -> Unit,
    onNavigateToAccount: () -> Unit,
    modifier: Modifier = Modifier,
    instruments: List<Instrument> = Instrument.entries,
    tunings: List<ChordTuning> = ChordTuning.forInstrument(instrument),
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        DropdownButton(
            label = stringResource(instrument.nameRes),
            icon = instrument.icon(),
            filled = true,
            menuDescription = stringResource(R.string.chord_instrument_menu_description),
        ) { close ->
            instruments.forEach { option ->
                val available = isPlus || !option.isPlus
                MenuOption(
                    text = stringResource(option.nameRes),
                    icon = option.icon(),
                    selected = option == instrument,
                    proBadge = option.isPlus,
                    isPlus = isPlus,
                    onClick = {
                        close()
                        if (!available) onNavigateToAccount() else if (option != instrument) onInstrumentSelected(option)
                    },
                )
            }
        }

        if (tuning != null && tunings.size > 1) {
            DropdownButton(
                label = tuning.name(),
                icon = null,
                filled = false,
                menuDescription = stringResource(R.string.chord_tuning_menu_description),
            ) { close ->
                tunings.forEach { option ->
                    MenuOption(
                        text = option.fullName(),
                        icon = null,
                        selected = option == tuning,
                        proBadge = option.isPlus,
                        isPlus = isPlus,
                        onClick = {
                            close()
                            if (!option.isAvailable(isPlus)) onNavigateToAccount() else if (option != tuning) onTuningSelected(option)
                        },
                    )
                }
            }
        }
    }
}

/** The tuning's name, or its notes if it has no name */
@Composable
private fun ChordTuning.name(): String = name?.let { stringResource(it.nameRes) } ?: notes

/** The tuning's name with its notes, or just the notes if it has no name */
@Composable
private fun ChordTuning.fullName(): String =
    name?.let { stringResource(R.string.chord_tuning_name_with_notes, stringResource(it.nameRes), notes) } ?: notes

/** The icon shown beside this instrument's name. */
@Composable
private fun Instrument.icon(): ImageVector = when (this) {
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
            Text(text = label)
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

/** A menu item with a check if [selected], and a Pro badge if [proBadge]. */
@Composable
private fun MenuOption(
    text: String,
    icon: ImageVector?,
    selected: Boolean,
    proBadge: Boolean,
    isPlus: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text) },
        onClick = onClick,
        leadingIcon = icon?.let { { Icon(imageVector = it, contentDescription = null) } },
        trailingIcon = if (proBadge || selected) {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (proBadge) ProBadge(isPlus = isPlus)
                    if (selected) Icon(imageVector = Icons.Filled.Check, contentDescription = stringResource(R.string.chord_option_selected))
                }
            }
        } else null,
    )
}

/** Preview of the guitar selector without Pro. */
@Preview
@Composable
private fun InstrumentSelectorPreview() {
    AppTheme {
        InstrumentSelector(Instrument.Guitar, ChordTuning.standard(Instrument.Guitar), isPlus = false, {}, {}, {})
    }
}

/** Preview of the banjo selector. */
@Preview
@Composable
private fun InstrumentSelectorBanjoPreview() {
    AppTheme {
        InstrumentSelector(Instrument.Banjo, ChordTuning.standard(Instrument.Banjo), isPlus = true, {}, {}, {})
    }
}

/** Preview of the 7-string guitar selector. */
@Preview
@Composable
private fun InstrumentSelectorSevenStringGuitarPreview() {
    AppTheme {
        InstrumentSelector(Instrument.SevenStringGuitar, ChordTuning.standard(Instrument.SevenStringGuitar), isPlus = true, {}, {}, {})
    }
}

/** Preview of the bass selector. */
@Preview
@Composable
private fun InstrumentSelectorBassPreview() {
    AppTheme {
        InstrumentSelector(Instrument.Bass, ChordTuning.standard(Instrument.Bass), isPlus = true, {}, {}, {})
    }
}

/** Preview of the piano selector, which has no tuning. */
@Preview
@Composable
private fun InstrumentSelectorPianoPreview() {
    AppTheme {
        InstrumentSelector(Instrument.Piano, null, isPlus = false, {}, {}, {})
    }
}
