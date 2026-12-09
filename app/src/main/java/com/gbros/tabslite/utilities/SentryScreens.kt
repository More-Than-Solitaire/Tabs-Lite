package com.gbros.tabslite.utilities

import androidx.navigation.NavController
import io.sentry.Breadcrumb
import io.sentry.Sentry
import io.sentry.protocol.SentryTransaction

/**
 * Tells Sentry which screen is showing: a `screen` tag on every event and a navigation breadcrumb
 * per screen change. Only the route's name is sent, never its arguments (search queries, IDs).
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

    fun isPrivate(screen: String?): Boolean = screen in PRIVATE_SCREENS

    /**
     * Sentry's navigation transactions attach the route's arguments, which can be a search query or
     * an imported file's URI, so they're removed before [transaction] is sent
     */
    fun scrubNavigation(transaction: SentryTransaction): SentryTransaction = transaction.apply {
        contexts.trace?.takeIf { it.operation == NAVIGATION_OP }?.data?.remove("arguments")
    }

    private const val NAVIGATION_OP = "navigation"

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
            previous = screen
        }.also { navController.addOnDestinationChangedListener(it) }
    }
}
