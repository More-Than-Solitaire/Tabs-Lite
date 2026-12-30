package com.gbros.tabslite.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.common.MoreSongsUiState
import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.search.SearchErrorCard
import com.gbros.tabslite.ui.theme.AppTheme

/** The end of a list while there are more songs: that they're loading or couldn't be, or a button to load them */
@Composable
fun MoreSongs(more: MoreSongsUiState, onLoadMore: () -> Unit) {
    val loadingState = more.loadingState
    if (loadingState is LoadingState.Error) {
        SearchErrorCard(error = loadingState, onRetry = onLoadMore)
        return
    }
    // as tall whether or not they're loading, so the list doesn't jump
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(top = 4.dp)
    ) {
        if (loadingState is LoadingState.Loading) {
            CircularProgressIndicator()
        } else if (!more.loadsAtEnd) {
            OutlinedButton(onClick = onLoadMore) { Text(stringResource(R.string.action_load_more)) }
        }
    }
}

/** Preview of [MoreSongs] with its button */
@Composable @Preview
private fun MoreSongsPreview() {
    AppTheme { MoreSongs(MoreSongsUiState(loadsAtEnd = false), onLoadMore = {}) }
}
