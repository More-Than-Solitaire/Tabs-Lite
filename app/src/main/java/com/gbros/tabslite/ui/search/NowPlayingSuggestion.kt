package com.gbros.tabslite.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * A search for the song another app is playing
 */
@Composable
fun NowPlayingSuggestion(modifier: Modifier = Modifier, suggestionText: String, onClick: () -> Unit) {
    Card(modifier = modifier.clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(all = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(
                modifier = Modifier.padding(end = 4.dp),
                imageVector = Icons.Default.MusicNote,
                contentDescription = stringResource(id = R.string.now_playing_suggestion_description)
            )
            Text(text = suggestionText, overflow = TextOverflow.Ellipsis, maxLines = 1)
        }
    }
}

@Composable @Preview
private fun NowPlayingSuggestionPreview() {
    AppTheme {
        NowPlayingSuggestion(suggestionText = "Three Little Birds Bob Marley", onClick = {})
    }
}
