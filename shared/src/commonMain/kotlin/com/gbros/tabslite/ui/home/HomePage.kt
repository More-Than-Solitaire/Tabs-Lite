package com.gbros.tabslite.ui.home

/**
 * In the order the home screen shows them. [metricName] is stored in the metrics, so it doesn't
 * change with the name here.
 */
enum class HomePage(val metricName: String) {
    Favorites("favorites"),
    Popular("popular"),
    Playlists("playlists"),
}
