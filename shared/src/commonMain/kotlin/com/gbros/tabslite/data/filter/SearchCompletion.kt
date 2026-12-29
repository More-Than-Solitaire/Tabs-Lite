package com.gbros.tabslite.data.filter

/** A name the end of a search with syntax ([SearchText]) can be finished with: an artist's, or a song's title */
data class SearchCompletion(
    /** Whose names fit: [SearchScope.Artist] or [SearchScope.Song] */
    val scope: SearchScope,
    /** What's typed of the name, which may be nothing yet */
    val typed: String,
    /** What's typed before it, which stays */
    val before: String,
    /** A search whose songs have the names that fit, or null if any artist or song does, as nothing else is typed */
    val songsQuery: String?,
    /** Whether [typed] is in quotes, so it may be the whole name */
    val quoted: Boolean = false,
) {
    /** The whole search once it's finished with [name] */
    fun complete(name: String): String = before + scope.textFor(name)

    /** Those of [names] that have the words of [typed], each once ignoring case; a whole name in quotes isn't suggested again */
    fun fitting(names: List<String>): List<String> = names
        .filter { it.isNotBlank() && SearchText.nameHas(it, typed) && !(quoted && SearchText.fold(it.trim()) == SearchText.fold(typed)) }
        .distinctBy { it.trim().lowercase() }

    companion object {
        /**
         * What [text] can be finished with, the likeliest first, or null if it has no keyword or "-". In `artist:pink fl` the words after the
         * keyword may be the rest of the artist's name or the start of a title, so that's both.
         */
        fun of(text: String): List<SearchCompletion>? {
            val parts = SearchText.parts(text)
            if (parts.none { it.scope != null || it.exclude }) return null
            val firstWord = parts.indexOfLast { it.hasSyntax } + 1
            val last = parts[firstWord - 1]
            val completions = mutableListOf<SearchCompletion>()

            // a phrase before other words is whole, and one at the end may still be typed in, before its closing quote
            val halfTyped = last.takeIf { (it.scope == SearchScope.Artist || it.scope == SearchScope.Song) && (!it.phrase || firstWord == parts.size) }
            if (halfTyped?.scope != null) {
                val typed = text.substring(halfTyped.valueStart).trim().let { if (halfTyped.phrase) it.trim('"').trim() else it }
                val before = text.substring(0, halfTyped.start)
                // each word gets the keyword, as the search reads it for one word only
                val words = typed.split(' ').filter { it.isNotBlank() }.joinToString("") { " ${halfTyped.scope.key}:$it" }
                completions += SearchCompletion(
                    halfTyped.scope, typed, before = if (halfTyped.exclude) "$before-" else before,
                    songsQuery = (before.trim() + words).takeIf { SearchText.parse(before).plainText.isNotEmpty() }, quoted = halfTyped.phrase,
                )
            }

            if (halfTyped == null || halfTyped.phrase || firstWord < parts.size) {
                val scopes = parts.filterNot { it.exclude }.map { it.scope }
                val missing = listOf(SearchScope.Song, SearchScope.Artist).firstOrNull { it !in scopes }
                val start = parts.getOrNull(firstWord)?.start ?: text.length
                val before = text.substring(0, start).trimEnd()
                val rest = missing?.let { SearchCompletion(it, text.substring(start).trim(), "$before ", songsQuery = text.trim()) }
                if (rest != null) completions.add(if (halfTyped?.phrase == true && halfTyped.clause != null) 0 else completions.size, rest)
            }
            return completions
        }
    }
}
