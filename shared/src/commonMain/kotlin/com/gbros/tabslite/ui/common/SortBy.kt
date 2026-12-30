package com.gbros.tabslite.ui.common

/** The ways a song list can be sorted */
enum class SortBy {
    /** The songs the user added to the list last first, which Popular can't be sorted by */
    DateAdded,
    Name,
    ArtistName,
    Popularity,

    /** The songs last played longest ago first, which only Favorites can be sorted by */
    NotPlayedRecently,

    /** The songs played the most times first, which only Favorites can be sorted by */
    MostPlayed,

    /** The songs last submitted to Tabs Lite first, which only Popular can be sorted by: another list from the server rather than the same songs */
    NewlyAdded;

    /** Whether it needs a play history */
    val usesPlayHistory: Boolean get() = this == NotPlayedRecently || this == MostPlayed

    companion object {
        /** The ways Popular can be sorted */
        val FOR_POPULAR: List<SortBy> = listOf(NewlyAdded, Name, ArtistName, Popularity)

        /** The ways Favorites can be sorted, with the ones that need a play history only while a play history is kept */
        fun forFavorites(keepsPlayHistory: Boolean): List<SortBy> = entries.filter { it != NewlyAdded && (keepsPlayHistory || !it.usesPlayHistory) }
    }
}
