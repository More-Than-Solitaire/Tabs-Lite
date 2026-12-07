package com.gbros.tabslite.view.tabview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.view.ratingicon.ProportionallyFilledStar
import com.gbros.tabslite.view.ratingicon.RatingPicker

/**
 * The tab's rating, and stars to give it your own (or a prompt to sign in to rate). Shown after the
 * tab's content, once the user has seen the whole tab.
 */
@Composable
fun TabRating(
    /**
     * The tab's average rating from all users (0-5)
     */
    rating: Double,
    /**
     * How many users have rated the tab
     */
    votes: Int,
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
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
        if (votes > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                val averageRating = String.format(LocalConfiguration.current.locales[0], "%.1f", rating)
                Text(
                    text = stringResource(id = R.string.tab_rating_summary, averageRating, roundToThousands(votes)),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(end = 4.dp)
                )
                ProportionallyFilledStar(fillPercentage = (rating / 5.0).toFloat().coerceIn(0f, 1f), modifier = Modifier.width(24.dp))
            }
        }
    }
}

@Composable @Preview(showBackground = true)
private fun TabRatingPreview() {
    AppTheme {
        Column {
            TabRating(rating = 4.3, votes = 1250, myRating = 4, canRate = true, onRate = {}, onSignInToRate = {})
            TabRating(rating = 4.3, votes = 1250, myRating = null, canRate = true, onRate = {}, onSignInToRate = {})
            // signed out, no ratings yet
            TabRating(rating = 0.0, votes = 0, myRating = null, canRate = false, onRate = {}, onSignInToRate = {})
        }
    }
}
