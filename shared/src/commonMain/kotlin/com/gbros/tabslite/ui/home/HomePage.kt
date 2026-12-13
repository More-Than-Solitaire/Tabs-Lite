package com.gbros.tabslite.ui.home

/**
 * The pages of the home screen, in the order it shows them
 *
 * @param metricName What `home.page.viewed` calls the page. Stored in the metrics, so it doesn't
 * change with the name here.
 */
enum class HomePage(val metricName: String) {
    Favorites("favorites"),
    Popular("popular"),
    Playlists("playlists"),
}
