package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.gbros.tabslite.ui.theme.AppTheme

/** A star in the primary color across the left [fillPercentage] (0 to 1) of its width, the rest an outline */
@Composable
fun ProportionallyFilledStar(
    fillPercentage: Float,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Icon(
            imageVector = Icons.Default.StarBorder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
        )

        Icon(
            imageVector = Icons.Default.Star,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RectShape(fillPercentage))
        )
    }
}

/** Clips to the left [fillPercentage] (0 to 1) of the shape's width */
private class RectShape(private val fillPercentage: Float) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        return Outline.Rectangle(
            Rect(
                left = 0f,
                top = 0f,
                right = size.width * fillPercentage,
                bottom = size.height
            )
        )
    }
}

/** Preview of [ProportionallyFilledStar] at several fills */
@Composable @Preview
private fun ProportionallyFilledStarPreview(){
    AppTheme {
        Column {
            for (fill in listOf(1f, 0.75f, 0.5f, 0.1f, 0f)) {
                ProportionallyFilledStar(fillPercentage = fill)
            }
        }
    }
}
