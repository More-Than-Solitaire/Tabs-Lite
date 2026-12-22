package com.gbros.tabslite.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme

/** A tappable card with a suggested search */
@Composable
fun SearchSuggestion(modifier: Modifier = Modifier, suggestionText: String, onClick: () -> Unit) {
    Card(
        modifier = modifier
            .clickable(onClick = onClick)
    ) {
        Text(
            text = suggestionText,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .wrapContentHeight()
                .padding(all = 4.dp)
        )
    }
}

/** Preview of [SearchSuggestion] */
@Composable @Preview
private fun SearchSuggestionPreview() {
    AppTheme {
        SearchSuggestion(suggestionText = "This is an example suggested search (clickable)", onClick = {})
    }
}