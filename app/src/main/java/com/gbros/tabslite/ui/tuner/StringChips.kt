package com.gbros.tabslite.ui.tuner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.tuner.Note
import com.gbros.tabslite.data.tuner.TuningPresets
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * One button per string (wrapping onto two rows past 7 strings), highlighting [activeIndex] (the string being
 * tuned) and marking [tunedStrings]. Tapping calls [onStringClick], a long press [onStringLongClick].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StringChips(
    strings: List<Int>,
    useFlats: Boolean,
    notation: ChordNotation = ChordNotation.English,
    activeIndex: Int?,
    tunedStrings: Set<Int>,
    onStringClick: (Int) -> Unit,
    onStringLongClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val perRow = if (strings.size > 7) (strings.size + 1) / 2 else strings.size
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        maxItemsInEachRow = perRow,
    ) {
        strings.forEachIndexed { index, midi ->
            val isActive = index == activeIndex
            val isTuned = index in tunedStrings
            val name = Note.name(midi, useFlats, notation)
            val description = if (isTuned) {
                stringResource(R.string.tuner_a11y_string_tuned, index + 1, Note.nameWithOctave(midi, useFlats, notation))
            } else {
                stringResource(R.string.tuner_a11y_string, index + 1, Note.nameWithOctave(midi, useFlats, notation))
            }
            val container = when {
                isActive -> MaterialTheme.colorScheme.primary
                isTuned -> InTuneColor.copy(alpha = 0.18f)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val content = when {
                isActive -> MaterialTheme.colorScheme.onPrimary
                isTuned -> InTuneColor
                else -> MaterialTheme.colorScheme.onSurface
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 64.dp)
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription = description
                        selected = isActive
                    }
                    .combinedClickable(
                        role = Role.Button,
                        onClick = { onStringClick(index) },
                        onLongClick = { onStringLongClick(index) },
                    ),
                shape = MaterialTheme.shapes.medium,
                color = container,
                contentColor = content,
                border = if (isTuned && !isActive) BorderStroke(1.dp, InTuneColor) else null,
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = name, style = MaterialTheme.typography.titleMedium, fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal)
                        if (isTuned) {
                            Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Preview of [StringChips] for a 6-string guitar */
@Preview
@Composable
private fun StringChipsPreview() {
    AppTheme {
        Surface {
            StringChips(
                strings = TuningPresets.GUITAR_STANDARD.strings,
                useFlats = false,
                activeIndex = 1,
                tunedStrings = setOf(0),
                onStringClick = {},
                onStringLongClick = {},
                modifier = Modifier.padding(8.dp)
            )
        }
    }
}

/** Preview of [StringChips] for a 12-string guitar, on two rows */
@Preview
@Composable
private fun StringChips12Preview() {
    AppTheme {
        Surface {
            StringChips(
                strings = TuningPresets.byId("guitar12_standard")!!.strings,
                useFlats = false,
                activeIndex = null,
                tunedStrings = setOf(0, 1, 2),
                onStringClick = {},
                onStringLongClick = {},
                modifier = Modifier.padding(8.dp)
            )
        }
    }
}
