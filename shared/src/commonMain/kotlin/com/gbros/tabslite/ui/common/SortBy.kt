package com.gbros.tabslite.ui.common

/**
 * The ways a song list can be sorted, and their string representations
 */
enum class SortBy {
    DateAdded,
    Name,
    ArtistName,
    Popularity;

    // labels: SortByLabels.kt in the app
    companion object
}
