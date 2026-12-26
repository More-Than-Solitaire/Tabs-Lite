package com.gbros.tabslite.ui.playlist

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.ConfirmDeleteDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A playlist's song that's removed by swiping it towards the start: the swipe asks first, then
 * [onRemove] is called and the row fades out, or the row slides back if the user cancels.
 */
@Composable
fun SwipeToRemove(
    onRemove: () -> Unit,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    var removed by remember { mutableStateOf(false) }
    // saved, as the swiped away row is, so rotating keeps both
    var confirming by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) confirming = true
            // the answer comes later, so the swipe is always accepted, and undone if the user cancels
            // (returning to Settled has to be accepted too, for that)
            true
        }
    )
    LaunchedEffect(removed) {
        if (!removed) return@LaunchedEffect
        // the song leaves the list, and this row with it, long before this unless removing it failed
        delay(REMOVE_TIMEOUT_MS)
        dismissState.snapTo(SwipeToDismissBoxValue.Settled)
        removed = false
    }
    AnimatedVisibility(visible = !removed, exit = fadeOut(spring())) {
        SwipeToDismissBox(
            state = dismissState,
            backgroundContent = { RemoveBackground(swiping = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) },
            enableDismissFromStartToEnd = false,
            gesturesEnabled = enabled,
            content = content
        )
    }

    if (confirming) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.playlist_entry_remove_confirm_title),
            text = stringResource(R.string.playlist_entry_remove_confirm_message),
            onConfirm = {
                onRemove()
                confirming = false
                removed = true
            },
            onDismiss = {
                confirming = false
                scope.launch { dismissState.reset() }
            },
        )
    }
}

/** How long after a song was removed its row comes back if it's still in the playlist, in ms */
private const val REMOVE_TIMEOUT_MS = 3_000L

/** What a swipe uncovers: a delete icon at the end, on the error colour */
@Composable
private fun RemoveBackground(swiping: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(if (swiping) MaterialTheme.colorScheme.error else Color.Transparent)
            .padding(12.dp, 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End
    ) {
        if (swiping) {
            Icon(
                Icons.Default.Delete,
                tint = MaterialTheme.colorScheme.onError,
                contentDescription = stringResource(id = R.string.generic_action_delete)
            )
        }
    }
}
