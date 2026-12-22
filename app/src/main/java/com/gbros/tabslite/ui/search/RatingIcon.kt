package com.gbros.tabslite.ui.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StarHalf
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.ui.theme.AppTheme
import kotlin.math.ceil
import kotlin.math.floor

/** Five stars showing [rating] out of 5: a fraction of .8 or more fills a star, under .25 leaves it empty, else half. Screen readers skip them. */
@Composable
fun RatingIcon(rating: Double){
    var filledStars = floor(rating).toInt()
    var unfilledStars = (5 - ceil(rating)).toInt()
    var halfStar = false
    val remainder = rating.rem(1)

    if (remainder > 0) {
        if (remainder >= .8) filledStars++
        else if (remainder < .25) unfilledStars++
        else halfStar = true
    }

    Row(
        modifier = Modifier
            .padding(horizontal = 4.dp)
    ){
        repeat(filledStars) {
            Icon(imageVector = Icons.Default.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }

        if (halfStar) {
            // mirrored in right-to-left layouts, where the stars fill from the right
            Icon(imageVector = Icons.AutoMirrored.Filled.StarHalf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }

        repeat(unfilledStars) {
            Icon(
                imageVector = Icons.Default.StarBorder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** Preview of [RatingIcon] for ratings from 5 to 0 */
@Composable @Preview
private fun RatingIconPreview(){
    AppTheme {
        Column {
            RatingIcon(5.0)
            RatingIcon(4.9)
            RatingIcon(4.7)
            RatingIcon(4.1)
            RatingIcon(0.9)
            RatingIcon(0.5)
            RatingIcon(0.1)
            RatingIcon(0.0)
        }
    }
}