package com.gbros.tabslite.utilities

import androidx.navigation.NavController
import io.sentry.Breadcrumb
import io.sentry.Sentry

/**
 * Tells Sentry which screen is showing: a `screen` tag on every event, a navigation breadcrumb and a
 * `screen.viewed` metric per screen change. Only the route's name is sent, never its arguments (search queries, IDs).
 */
object SentryScreens {
    const val TAG = "screen"

    /** Screens whose screenshot or layout could show personal data, so neither is attached */
    private val PRIVATE_SCREENS = setOf("AccountRoute")

    /**
     * The route's class name, e.g. `TabRoute` for `com.gbros.tabslite.ui.tab.TabRoute/{tabId}?x={x}`
     */
    fun routeName(route: String?): String? = route
        ?.substringBefore('/')
        ?.substringBefore('?')
        ?.substringAfterLast('.')
        ?.takeIf { it.isNotBlank() }

    /**
     * Whether a report's screenshot and layout must be left out: on a [private screen][PRIVATE_SCREENS],
     * or while a dialog or sheet showing personal data is open over any screen ([PrivateContent])
     */
    fun isPrivate(screen: String?): Boolean = screen in PRIVATE_SCREENS || PrivateContent.isShown

    /**
     * Report [navController]'s screen changes, until the returned listener is removed
     */
    fun track(navController: NavController): NavController.OnDestinationChangedListener {
        var previous = ""
        return NavController.OnDestinationChangedListener { _, destination, _ ->
            val screen = routeName(destination.route) ?: return@OnDestinationChangedListener
            ErrorReports.capture {
                Sentry.configureScope { scope -> scope.setTag(TAG, screen) }
                Sentry.addBreadcrumb(Breadcrumb.navigation(previous, screen))
            }
            UsageMetrics.screenViewed(screen)
            previous = screen
        }.also { navController.addOnDestinationChangedListener(it) }
    }
}
