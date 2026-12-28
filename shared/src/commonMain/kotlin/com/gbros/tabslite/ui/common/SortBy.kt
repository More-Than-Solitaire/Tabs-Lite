package com.gbros.tabslite.ui.common

/** The ways a song list can be sorted */
enum class SortBy {
    DateAdded,
    Name,
    ArtistName,
    Popularity,

    /** The songs last played longest ago first, which only Favorites can be sorted by */
    NotPlayedRecently;

    companion object {
        /** The ways Popular can be sorted */
        val FOR_POPULAR: List<SortBy> = entries - NotPlayedRecently

        /** The ways Favorites can be sorted, with [NotPlayedRecently] only while a play history is kept */
        fun forFavorites(keepsPlayHistory: Boolean): List<SortBy> = if (keepsPlayHistory) entries else entries - NotPlayedRecently
    }
}
