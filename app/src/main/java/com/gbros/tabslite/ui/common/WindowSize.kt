package com.gbros.tabslite.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material's window size classes, from the size of the window the app is drawn in (not the
 * screen, so split screen and freeform windows count), for choosing a layout: compact is a phone,
 * medium and expanded a tablet, a foldable opened or a large window.
 */
enum class SizeClass { Compact, Medium, Expanded }

/**
 * How big the app's window is, for layouts that change with it rather than with the orientation
 * (a tablet in portrait is wider than a phone in landscape is tall).
 */
data class WindowSize(val width: Dp, val height: Dp) {
    /** Compact below 600dp, medium below 840dp, expanded from there */
    val widthClass: SizeClass
        get() = when {
            width < 600.dp -> SizeClass.Compact
            width < 840.dp -> SizeClass.Medium
            else -> SizeClass.Expanded
        }

    /** Compact below 480dp (a phone in landscape), medium below 900dp, expanded from there */
    val heightClass: SizeClass
        get() = when {
            height < 480.dp -> SizeClass.Compact
            height < 900.dp -> SizeClass.Medium
            else -> SizeClass.Expanded
        }

    /**
     * Whether this is a tablet-sized window, with room for a navigation rail and side panels:
     * neither a phone in portrait (compact width) nor in landscape (compact height)
     */
    val isLarge: Boolean
        get() = widthClass != SizeClass.Compact && heightClass != SizeClass.Compact

    /**
     * Whether the window is wider than it's tall with too little height for a stacked layout, as a
     * phone in landscape, where content goes side by side
     */
    val isShortAndWide: Boolean
        get() = widthClass != SizeClass.Compact && heightClass == SizeClass.Compact

    /**
     * Whether content that's stacked on a phone in portrait goes side by side: a phone in
     * landscape, or a tablet-sized window wider than it's tall
     */
    val isWide: Boolean
        get() = isShortAndWide || (isLarge && width > height)
}

/**
 * The size of the window the app is drawn in
 */
@Composable
fun currentWindowSize(): WindowSize {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { WindowSize(size.width.toDp(), size.height.toDp()) }
}
