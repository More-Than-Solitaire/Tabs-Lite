package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** The playlist's [title] with buttons to go to the previous and next songs in it. */
@Composable
fun TabPlaylistNavigation(modifier: Modifier = Modifier, title: String, nextSongButtonEnabled: Boolean, previousSongButtonEnabled: Boolean, onNextSongClick: () -> Unit, onPreviousSongClick: () -> Unit) {
    Row(modifier = modifier) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .padding(all = 6.dp)
                        .weight(1f)
                )
                IconButton(
                    enabled = previousSongButtonEnabled,
                    onClick = onPreviousSongClick,
                    modifier = Modifier.tapsWhileScrolling(previousSongButtonEnabled, onPreviousSongClick),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_skip_back) ,
                        contentDescription = stringResource(R.string.shortcut_previous_song)
                    )
                }
                IconButton(
                    enabled = nextSongButtonEnabled,
                    onClick = onNextSongClick,
                    modifier = Modifier.tapsWhileScrolling(nextSongButtonEnabled, onNextSongClick),
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_skip_forward),
                        contentDescription = stringResource(R.string.shortcut_next_song)
                    )
                }
            }
        }
    }
}

/**
 * Calls [onTap] for the taps a button in a list never gets: while the list scrolls by itself (a fling, or Smart Scroll),
 * it takes any touch as one to stop it. Add it to a button whose own click calls [onTap] otherwise.
 */
@Composable
private fun Modifier.tapsWhileScrolling(enabled: Boolean, onTap: () -> Unit): Modifier {
    val currentOnTap by rememberUpdatedState(onTap)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (!enabled) return this
    return pointerInput(lifecycle) {
        awaitEachGesture {
            // on the way down to the button, whose own click takes the touch after this
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // touches between screens are taken on purpose too, so a double tap doesn't skip two songs
            if (!down.isConsumed || lifecycle.currentState != Lifecycle.State.RESUMED) return@awaitEachGesture
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: return@awaitEachGesture
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                if (change.changedToUpIgnoreConsumed()) break
            }
            currentOnTap()
        }
    }
}

/** Preview of the first song of a playlist. */
@Composable @Preview
private fun TabPlaylistNavigationPreview() {
    AppTheme {
        TabPlaylistNavigation(
            title = "My Playlist",
            nextSongButtonEnabled = true,
            previousSongButtonEnabled = false,
            onPreviousSongClick = {},
            onNextSongClick = {})
    }
}