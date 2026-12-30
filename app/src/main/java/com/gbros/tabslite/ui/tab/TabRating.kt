package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** Stars to give the tab your own rating, which wrap below the label if needed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TabRating(
    /** The signed in user's rating of this tab, or null if they haven't rated it */
    myRating: Int?,
    onRate: (stars: Int) -> Unit,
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
        RatingPicker(stars = myRating, onRate = onRate)
    }
}

/** Preview of rated and unrated. */
@Composable @Preview(showBackground = true)
private fun TabRatingPreview() {
    AppTheme {
        Column {
            TabRating(myRating = 4, onRate = {})
            TabRating(myRating = null, onRate = {})
        }
    }
}

/** Preview of the stars wrapping on a narrow screen. */
@Composable @Preview(showBackground = true, widthDp = 240)
private fun TabRatingNarrowPreview() {
    AppTheme {
        TabRating(myRating = 3, onRate = {})
    }
}
