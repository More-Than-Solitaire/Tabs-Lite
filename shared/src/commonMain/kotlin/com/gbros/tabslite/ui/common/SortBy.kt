package com.gbros.tabslite.ui.common

/** The ways a song list can be sorted */
enum class SortBy {
    DateAdded,
    Name,
    ArtistName,
    Popularity,

    /** The songs last played longest ago first, which only Favorites can be sorted by */
    NotPlayedRecently,

    /** The songs played the most times first, which only Favorites can be sorted by */
    MostPlayed;

    /** Whether it needs a play history */
    val usesPlayHistory: Boolean get() = this == NotPlayedRecently || this == MostPlayed

    companion object {
        /** The ways Popular can be sorted */
        val FOR_POPULAR: List<SortBy> = entries.filterNot { it.usesPlayHistory }

        /** The ways Favorites can be sorted, with the ones that need a play history only while a play history is kept */
        fun forFavorites(keepsPlayHistory: Boolean): List<SortBy> = if (keepsPlayHistory) entries else FOR_POPULAR
    }
}
