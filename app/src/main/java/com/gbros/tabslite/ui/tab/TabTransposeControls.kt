package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Room for the label or the number and reset button, about the same width, so transposing doesn't move what's around it */
private val LABEL_MIN_WIDTH = 72.dp

/** Buttons to transpose down and up, then how many half steps the tab is transposed by with a button to reset it, or a label at 0 */
@Composable
fun TabTransposeControls(currentTransposition: Int, onTransposeResetClick: () -> Unit, onTransposeDownClick: () -> Unit, onTransposeUpClick: () -> Unit) {
    // the buttons come first, so they stay under the finger as the number beside them changes
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = onTransposeDownClick) {
            Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_remove), contentDescription = stringResource(R.string.tab_transpose_down))
        }
        FilledTonalIconButton(onClick = onTransposeUpClick) {
            Icon(imageVector = Icons.Default.Add, contentDescription = stringResource(R.string.tab_transpose_up))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.widthIn(min = LABEL_MIN_WIDTH)) {
            if (currentTransposition == 0) {
                Text(
                    text = stringResource(R.string.tab_remote_transpose_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 4.dp),
                )
            } else {
                val description = stringResource(R.string.tab_transpose, currentTransposition)
                Text(
                    text = if (currentTransposition > 0) "+$currentTransposition" else "$currentTransposition",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { contentDescription = description },
                )
                IconButton(onClick = onTransposeResetClick) {
                    Icon(imageVector = Icons.Default.Clear, contentDescription = stringResource(R.string.tab_transpose_reset), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** Preview of the controls transposed up 2. */
@Composable @Preview(showBackground = true)
private fun TabTransposeControlsPreview() {
    AppTheme {
        TabTransposeControls(currentTransposition = 2, {}, {}, {})
    }
}
