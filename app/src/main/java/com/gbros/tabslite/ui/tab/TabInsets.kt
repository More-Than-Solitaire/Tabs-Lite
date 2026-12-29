package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf

/** Whether the tab takes the system bars' room, since they're always hidden on it */
internal val LocalTabTakesBarRoom = compositionLocalOf { false }

/**
 * The window's insets for the tab screen's own content. Elsewhere they're as if the system bars were showing, even while they're
 * hidden (`SteadySystemBarsLayout`), but a tab that always hides them ([LocalTabTakesBarRoom]) uses their room.
 */
internal object TabInsets {
    /** The status bar */
    val statusBars: WindowInsets
        @Composable get() = if (LocalTabTakesBarRoom.current) NONE else WindowInsets.statusBars

    /** The navigation bar, at the bottom or a side */
    val navigationBars: WindowInsets
        @Composable get() = if (LocalTabTakesBarRoom.current) NONE else WindowInsets.navigationBars

    /** Everything that covers the window: the bars, the cutout and the keyboard */
    val safeDrawing: WindowInsets
        @Composable get() = if (LocalTabTakesBarRoom.current) WindowInsets.displayCutout.union(WindowInsets.ime) else WindowInsets.safeDrawing

    /** [safeDrawing], and where the system takes gestures */
    val safeContent: WindowInsets
        @Composable get() = if (LocalTabTakesBarRoom.current) safeDrawing else WindowInsets.safeContent

    /** No insets */
    private val NONE = WindowInsets(0, 0, 0, 0)
}
