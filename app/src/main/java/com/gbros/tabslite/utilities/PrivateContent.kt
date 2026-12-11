package com.gbros.tabslite.utilities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.concurrent.atomic.AtomicInteger

/**
 * Whether something showing personal data is on screen, such as who a tab is shared with or the
 * email field of the feedback form. These are dialogs and sheets over a screen that's otherwise
 * fine to show, so error reports skip their screenshot and layout only while one is shown (in the
 * full edition, with `SentryScreens.isPrivate` for whole screens).
 */
object PrivateContent {
    private val shown = AtomicInteger(0)

    /**
     * Whether any [MarkPrivateWhileShown] is in the composition now
     */
    val isShown: Boolean get() = shown.get() > 0

    internal fun add() {
        shown.incrementAndGet()
    }

    internal fun remove() {
        shown.decrementAndGet()
    }
}

/**
 * Keep screenshots and layouts out of error reports while this is in the composition, because the
 * content around it shows personal data
 */
@Composable
fun MarkPrivateWhileShown() {
    DisposableEffect(Unit) {
        PrivateContent.add()
        onDispose { PrivateContent.remove() }
    }
}
