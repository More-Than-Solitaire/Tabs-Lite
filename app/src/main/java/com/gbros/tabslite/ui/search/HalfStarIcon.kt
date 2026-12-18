package com.gbros.tabslite.ui.search

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

/** A rating star with its left half in [filledColor] and its right half in [emptyColor] */
@Composable
fun HalfStarIcon(filledColor: Color = MaterialTheme.colorScheme.primary, emptyColor: Color = MaterialTheme.colorScheme.background) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(id = R.drawable.ic_rating_star_left_half),
            contentDescription = stringResource(id = R.string.app_icon_description_half_star),
            tint = filledColor,
        )
        Icon(
            imageVector = ImageVector.vectorResource(id = R.drawable.ic_rating_star_right_half),
            contentDescription = null,
            tint = emptyColor,

        )
    }
}

/** Preview of [HalfStarIcon] */
@Composable @Preview
private fun HalfStarIconPreview() {
    AppTheme {
        HalfStarIcon()
    }
}