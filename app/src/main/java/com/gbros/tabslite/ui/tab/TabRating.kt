package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.RatingPicker
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Stars to give the tab your own rating (or a prompt to sign in to rate). Shown after the tab's
 * content, once the user has seen the whole tab. If the label and stars don't fit on one line, the
 * stars wrap below the label.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TabRating(
    /**
     * The signed in user's rating of this tab, or null if they haven't rated it
     */
    myRating: Int?,
    /**
     * Whether the user can rate the tab (they're signed in)
     */
    canRate: Boolean,
    onRate: (stars: Int) -> Unit,
    onSignInToRate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(id = R.string.tab_your_rating),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(end = 4.dp)
        )
        if (canRate) {
            RatingPicker(stars = myRating, onRate = onRate)
        } else {
            TextButton(onClick = onSignInToRate) {
                Text(stringResource(id = R.string.tab_sign_in_to_rate))
            }
        }
    }
}

@Composable @Preview(showBackground = true)
private fun TabRatingPreview() {
    AppTheme {
        Column {
            TabRating(myRating = 4, canRate = true, onRate = {}, onSignInToRate = {})
            TabRating(myRating = null, canRate = true, onRate = {}, onSignInToRate = {})
            // signed out
            TabRating(myRating = null, canRate = false, onRate = {}, onSignInToRate = {})
        }
    }
}

@Composable @Preview(showBackground = true, widthDp = 240)
private fun TabRatingNarrowPreview() {
    AppTheme {
        TabRating(myRating = 3, canRate = true, onRate = {}, onSignInToRate = {})
    }
}
