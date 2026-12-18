package com.gbros.tabslite.utilities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.concurrent.atomic.AtomicInteger

/**
 * Whether something showing personal data (a dialog or sheet over a screen that's otherwise fine to show) is on
 * screen, so error reports skip their screenshot and layout while it is (`SentryScreens.isPrivate`, full edition)
 */
object PrivateContent {
    /** How many [MarkPrivateWhileShown] are in the composition */
    private val shown = AtomicInteger(0)

    /**
     * Whether any [MarkPrivateWhileShown] is in the composition now
     */
    val isShown: Boolean get() = shown.get() > 0

    /** Counts one more [MarkPrivateWhileShown] */
    internal fun add() {
        shown.incrementAndGet()
    }

    /** Counts one [MarkPrivateWhileShown] fewer */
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
