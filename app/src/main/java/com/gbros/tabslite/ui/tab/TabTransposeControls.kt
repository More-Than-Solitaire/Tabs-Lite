package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** As tall as the buttons beside it; the space around it still takes touches meant for it */
private val HEIGHT = 40.dp
/** Each of the down and up buttons, with room for the control's round end */
private val BUTTON_WIDTH = 42.dp
/** The room around the cross that resets it, which keeps it clear of the number and of the up button */
private val RESET_WIDTH = 48.dp

/**
 * One control to transpose down (left) and up (right), saying "Transpose" between them or, once transposed, by how many half
 * steps, which resets it. It's the same size either way, so the buttons stay under the finger.
 */
@Composable
fun TabTransposeControls(currentTransposition: Int, onTransposeResetClick: () -> Unit, onTransposeDownClick: () -> Unit, onTransposeUpClick: () -> Unit) {
    val transposed = currentTransposition != 0
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(HEIGHT)) {
            StepButton(ImageVector.vectorResource(id = R.drawable.ic_remove), stringResource(R.string.tab_transpose_down), onTransposeDownClick)
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxHeight()) {
                // the label and the widest number are always laid out, so the control is as wide as the wider one in any language and text size
                Text(
                    text = stringResource(R.string.tab_remote_transpose_label),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    modifier = if (transposed) Modifier.hidden() else Modifier,
                )
                TransposedBy(halfSteps = WIDEST_TRANSPOSITION, modifier = Modifier.hidden())
                if (transposed) {
                    TransposedBy(
                        halfSteps = currentTransposition,
                        modifier = Modifier.matchParentSize()
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.tab_transpose_reset), onClick = onTransposeResetClick),
                    )
                }
            }
            StepButton(Icons.Default.Add, stringResource(R.string.tab_transpose_up), onTransposeUpClick)
        }
    }
}

/** How many half steps the tab is transposed by, with a cross that says tapping it resets that */
@Composable
private fun TransposedBy(halfSteps: Int, modifier: Modifier) {
    val description = stringResource(R.string.tab_transpose, halfSteps)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxHeight(),
    ) {
        Text(
            text = if (halfSteps > 0) "+$halfSteps" else "$halfSteps",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = description },
        )
        Box(contentAlignment = Alignment.Center, modifier = Modifier.width(RESET_WIDTH)) {
            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.tab_transpose_reset), modifier = Modifier.size(20.dp))
        }
    }
}

/** One end of the control */
@Composable
private fun StepButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.width(BUTTON_WIDTH).fillMaxHeight().clickable(role = Role.Button, onClick = onClick)) {
        Icon(imageVector = icon, contentDescription = description)
    }
}

/** Takes up its room without being seen or read out */
private fun Modifier.hidden(): Modifier = alpha(0f).clearAndSetSemantics { }

/** As wide as the number of half steps gets */
private const val WIDEST_TRANSPOSITION = -11

/** Previews of the control as written and transposed up 2. */
@Composable @Preview(showBackground = true)
private fun TabTransposeControlsPreview() {
    AppTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TabTransposeControls(currentTransposition = 0, {}, {}, {})
            TabTransposeControls(currentTransposition = 2, {}, {}, {})
        }
    }
}
