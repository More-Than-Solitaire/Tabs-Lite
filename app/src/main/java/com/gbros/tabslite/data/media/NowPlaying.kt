package com.gbros.tabslite.data.media

/**
 * The track another app on the device is playing (or has paused)
 */
data class NowPlaying(val title: String, val artist: String?) {
    /**
     * Searches for this track: its title and artist together, then each on its own
     */
    fun suggestions(): List<String> {
        val artist = artist?.trim()?.takeIf { it.isNotEmpty() }
        val title = title.trim()
        return listOfNotNull(artist?.let { "$title $it" }, title, artist).distinctBy { it.lowercase() }
    }

    /**
     * The [suggestions] to show for what's typed in the search bar: all of them while it's empty,
     * otherwise the ones containing it
     */
    fun suggestionsFor(query: String): List<String> {
        val typed = query.trim()
        return suggestions().filter { typed.isEmpty() || it.contains(typed, ignoreCase = true) }
    }

    companion object {
        /**
         * The track with this [title] and [artist], or null if it has no title
         */
        fun of(title: String?, artist: String?): NowPlaying? {
            val trimmedTitle = title?.trim()
            if (trimmedTitle.isNullOrEmpty()) return null
            return NowPlaying(trimmedTitle, artist?.trim()?.takeIf { it.isNotEmpty() })
        }
    }
}
