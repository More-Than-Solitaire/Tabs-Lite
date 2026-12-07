package com.gbros.tabslite.view.ratingicon

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/**
 * Five stars the user taps to give a rating from 1 to 5
 *
 * @param [stars] The current rating, or null for none
 * @param [onRate] Called with the number of stars tapped
 */
@Composable
fun RatingPicker(stars: Int?, onRate: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier) {
        for (star in 1..5) {
            val filled = stars != null && star <= stars
            IconButton(onClick = { onRate(star) }, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (filled) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = stringResource(R.string.tab_rate_stars, star),
                    tint = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable @Preview(showBackground = true)
private fun RatingPickerPreview() {
    AppTheme {
        Column {
            RatingPicker(stars = null, onRate = {})
            RatingPicker(stars = 3, onRate = {})
            RatingPicker(stars = 5, onRate = {})
        }
    }
}
