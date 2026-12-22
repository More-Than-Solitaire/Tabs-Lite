package com.gbros.tabslite.ui.cast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.platform.EditionServices
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * At the bottom of every screen but the remote while casting: what the TV shows, with the Cast button.
 * A tap opens the remote.
 */
@Composable
fun CastBar(state: CastBarUiState, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            modifier = Modifier
                .clickable(enabled = state.tabId != null, onClickLabel = stringResource(R.string.cast_bar_open), onClick = onOpen)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val title = state.title
                if (title != null) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    text = when {
                        state.waitingForApp -> stringResource(R.string.cast_open_app_on, state.tvName)
                        state.connecting -> stringResource(R.string.tab_remote_connecting, state.tvName)
                        state.reconnecting -> stringResource(R.string.tab_remote_reconnecting, state.tvName)
                        title != null -> stringResource(R.string.tab_remote_casting_to, state.tvName)
                        else -> stringResource(R.string.tab_remote_waiting)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            EditionServices.CastButton()
        }
    }
}

/** Preview of [CastBar] casting a song */
@Composable
@PhoneAndTabletPreviews
private fun CastBarPreview() {
    AppTheme { CastBar(CastBarUiState(visible = true, tvName = "Living Room TV", title = "Wonderwall", tabId = "1"), onOpen = {}) }
}
