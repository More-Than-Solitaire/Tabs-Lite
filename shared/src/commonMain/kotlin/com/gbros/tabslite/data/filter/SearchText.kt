package com.gbros.tabslite.data.filter

import com.gbros.tabslite.utilities.composed
import com.gbros.tabslite.utilities.decomposed

/** Where a word or phrase typed after `artist:`, `title:` or `lyrics:` must match; [key] is what the app types before the colon */
enum class SearchScope(val key: String) {
    Song("title"),
    Artist("artist"),
    Lyrics("lyrics"),
    ;

    /** The search text for exactly [name] here: `artist:"Pink Floyd"` */
    fun textFor(name: String): String = "$key:\"${name.replace("\"", "").trim()}\""

    companion object {
        /** The scope for the word before a colon, or null if it's only text, as in "Re: Stacks" */
        fun of(key: String): SearchScope? = when (key.lowercase()) {
            "artist", "by" -> Artist
            "title", "song" -> Song
            "lyrics" -> Lyrics
            else -> null
        }
    }
}

/**
 * What someone typed to find songs, read as tabslite.com's search reads it (`functions/src/searchQuery.ts` in the backend, and
 * `web/src/model/searchText.ts`; change them together). Anything that isn't syntax is a word, so no text is an error.
 */
data class SearchText(
    /** The words and phrases, in the order they were typed */
    val clauses: List<Clause>,
) {
    /** One typed word or quoted phrase */
    data class Clause(
        /** Its words without punctuation; empty for one that's only punctuation ("!!!") */
        val words: List<String>,
        /** The word or phrase folded, with its punctuation kept */
        val text: String,
        /** Whether [text] has punctuation, so it must match a name's punctuation */
        val punctuated: Boolean,
        /** Whether it was in quotes: its words must be next to each other */
        val phrase: Boolean,
        /** Where it must match, or null for the song or the artist */
        val scope: SearchScope?,
        /** Whether it started with "-": songs that match it are left out */
        val exclude: Boolean,
    )

    /** Whether there's nothing to match or leave out */
    val isEmpty: Boolean get() = clauses.isEmpty()

    /** Whether some of it must match lyrics, which only a downloaded tab has */
    val searchesLyrics: Boolean get() = clauses.any { it.scope == SearchScope.Lyrics }

    /** The words to match, folded, without syntax or left out words */
    val plainText: String get() = clauses.filterNot { it.exclude }.joinToString(" ") { it.text }

    /** Whether any of the syntax was used, rather than only words */
    val hasSyntax: Boolean get() = clauses.any { it.scope != null || it.phrase || it.exclude }

    /** Whether some word must match a name's punctuation, so finding nothing is worth trying again without it */
    val requiresPunctuation: Boolean get() = clauses.any { it.punctuated && !it.exclude && it.scope != SearchScope.Lyrics }

    /**
     * Whether a song matches every word and phrase and none of the ones to leave out. A word matches from the start of the name's
     * words, as it may be half typed.
     * @param lyrics Only called when the text asks for lyrics
     */
    fun matches(songName: String, artistName: String, ignorePunctuation: Boolean = false, lyrics: () -> String): Boolean {
        val song by lazy(LazyThreadSafetyMode.NONE) { Words(songName) }
        val artist by lazy(LazyThreadSafetyMode.NONE) { Words(artistName) }
        val lyricWords by lazy(LazyThreadSafetyMode.NONE) { Words(lyrics()) }
        return clauses.all { clause ->
            val places = when (clause.scope) {
                SearchScope.Song -> sequenceOf(song)
                SearchScope.Artist -> sequenceOf(artist)
                SearchScope.Lyrics -> sequence { yield(lyricWords) }
                null -> sequence { yield(song); yield(artist) }
            }
            places.any { it.has(clause, ignorePunctuation) } != clause.exclude
        }
    }

    /** One typed word or quoted phrase, with its syntax, by where it is in the text */
    data class Part(
        /** Where it starts, at its "-" or keyword if it has one */
        val start: Int,
        /** Where what was typed after the keyword or "-" starts, at the quote of a phrase; [end] if there's nothing yet */
        val valueStart: Int,
        /** Where it ends, after a closing quote */
        val end: Int,
        /** Where it must match, or null for the song or the artist */
        val scope: SearchScope?,
        /** Whether it's in quotes */
        val phrase: Boolean,
        /** Whether it started with "-" */
        val exclude: Boolean,
        /** What it matches, or null if there's nothing to match */
        val clause: Clause?,
    ) {
        /** Whether it's more than a word */
        val hasSyntax: Boolean get() = scope != null || phrase || exclude
    }

    /** A text's words, to match clauses with */
    private class Words(private val source: String) {
        /** Without punctuation */
        private val plain by lazy(LazyThreadSafetyMode.NONE) { plainWords(source) }
        /** With punctuation */
        private val punctuated by lazy(LazyThreadSafetyMode.NONE) { punctuatedWords(source) }

        /** Whether [clause] is here, whether or not it's to be left out */
        fun has(clause: Clause, ignorePunctuation: Boolean): Boolean {
            if (clause.punctuated && !clause.exclude && !ignorePunctuation && clause.scope != SearchScope.Lyrics) {
                return punctuated.hasInOrder(clause.text.split(" "), lastMayBePrefix = !clause.phrase)
            }
            // only punctuation, with punctuation ignored: nothing to match
            if (clause.words.isEmpty()) return !clause.exclude
            // a word to leave out is whole, or typing "-live" would first leave out every word starting with "l"
            return plain.hasInOrder(clause.words, lastMayBePrefix = !clause.phrase && !clause.exclude)
        }

        /** Whether [words] are next to each other in this list */
        private fun List<String>.hasInOrder(words: List<String>, lastMayBePrefix: Boolean): Boolean =
            (0..size - words.size).any { start ->
                words.indices.all { i ->
                    if (lastMayBePrefix && i == words.lastIndex) this[start + i].startsWith(words[i]) else this[start + i] == words[i]
                }
            }
    }

    companion object {
        /** The most clauses read; more than that is a whole lyric line, and 20 words find it */
        private const val MAX_CLAUSES = 20

        /** A decomposed Latin letter's accents; Greek and Cyrillic ones stay, except the ones [plain] drops */
        private val LATIN_ACCENTS = Regex("([A-Za-z])[\\u0300-\\u036f]+")

        /** Characters around a word that are never part of a name: brackets, quotes, commas */
        private const val EDGE_CHARACTERS = "(){}[]\"\u201c\u201d,;:"

        /** Accented Greek and Russian letters, each followed by the letter it's compared as */
        private const val OPTIONAL_ACCENTS = "\u03ac\u03b1\u03ad\u03b5\u03ae\u03b7\u03af\u03b9\u03cc\u03bf\u03cd\u03c5\u03ce\u03c9" +
            "\u0386\u0391\u0388\u0395\u0389\u0397\u038a\u0399\u038c\u039f\u038e\u03a5\u038f\u03a9\u0451\u0435\u0401\u0415"

        /** This letter as it's compared, or null for one that's left out: apostrophes, Hebrew niqqud and Arabic short vowels */
        private fun Char.plain(): Char? = when (this) {
            '\'', '\u2018', '\u2019' -> null
            in '\u0591'..'\u05bd', '\u05bf', '\u05c1', '\u05c2', '\u05c4', '\u05c5', '\u05c7', in '\u064b'..'\u065f', '\u0670' -> null
            else -> {
                val accented = if (this < '\u0386') -1 else OPTIONAL_ACCENTS.indexOf(this)
                if (accented >= 0 && accented % 2 == 0) OPTIONAL_ACCENTS[accented + 1] else this
            }
        }

        /** [text] as it's compared: lower case, without apostrophes, Latin accents or the marks most people leave out */
        fun fold(text: String): String {
            // most text is plain ASCII, and normalizing hundreds of songs' lyrics on each letter typed would be slow
            val plain = if (text.all { it < '\u0080' }) text else text.decomposed().replace(LATIN_ACCENTS, "$1").composed()
            return buildString(plain.length) { for (char in plain) char.plain()?.let(::append) }.lowercase()
        }

        /** Whether this is part of a word rather than punctuation */
        private fun Char.isWordPart(): Boolean = isLetterOrDigit() || when (category) {
            CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK,
            CharCategory.LETTER_NUMBER, CharCategory.OTHER_NUMBER,
            // half of a letter outside the basic plane, or of an emoji
            CharCategory.SURROGATE -> true
            else -> false
        }

        /** The words of [text] with their punctuation: "P!nk (Live)" is "p!nk" and "live" */
        fun punctuatedWords(text: String): List<String> =
            fold(text).split(Regex("\\s+")).map { word -> word.trim { it in EDGE_CHARACTERS } }.filter { it.isNotEmpty() }

        /** The words of [text], split at anything that isn't a letter or digit */
        private fun plainWords(text: String): List<String> {
            val words = mutableListOf<String>()
            val folded = fold(text)
            var start = -1
            for (i in 0..folded.length) {
                if (i < folded.length && folded[i].isWordPart()) {
                    if (start < 0) start = i
                } else if (start >= 0) {
                    words += folded.substring(start, i)
                    start = -1
                }
            }
            return words
        }

        /** Whether a song's or artist's [name] has the words of [typed] next to each other, of which the last may be half typed */
        fun nameHas(name: String, typed: String): Boolean {
            val words = clause(typed, phrase = false, scope = null, exclude = false) ?: return true
            return Words(name).has(words, ignorePunctuation = true)
        }

        /** [text] as it is, or only the words to match if it has syntax, for suggesting songs and searches */
        fun withoutSyntax(text: String): String = parse(text).let { if (it.hasSyntax) it.plainText else text }

        /** The clause for one typed word or phrase, or null if nothing is left of it */
        private fun clause(raw: String, phrase: Boolean, scope: SearchScope?, exclude: Boolean): Clause? {
            val text = punctuatedWords(raw).joinToString(" ")
            val words = plainWords(raw)
            // a lone "-" or "&" between words separates them; a name that's only punctuation ("!!!") is longer
            if (words.isEmpty() && text.length < 2) return null
            return Clause(words, text, punctuated = text.any { it != ' ' && !it.isWordPart() }, phrase, scope, exclude)
        }

        /**
         * Reads what was typed: `artist:` or `by:`, `title:` or `song:` and `lyrics:` say where the next word or "quoted phrase" must
         * match, and a leading `-` leaves out songs that match
         */
        fun parse(text: String): SearchText = SearchText(parts(text).mapNotNull { it.clause })

        /** As [parse], with where each word is in [source], and a keyword that has nothing after it yet */
        fun parts(source: String): List<Part> {
            val parts = mutableListOf<Part>()
            var index = 0
            fun skipSpaces() { while (index < source.length && source[index].isWhitespace()) index++ }
            while (parts.count { it.clause != null } < MAX_CLAUSES) {
                skipSpaces()
                if (index >= source.length) break
                val partStart = index
                val exclude = source[index] == '-' && index + 1 < source.length && !source[index + 1].isWhitespace()
                if (exclude) index++
                var keyEnd = index
                while (keyEnd < source.length && (source[keyEnd] in 'a'..'z' || source[keyEnd] in 'A'..'Z')) keyEnd++
                val scope = if (keyEnd < source.length && source[keyEnd] == ':') SearchScope.of(source.substring(index, keyEnd)) else null
                if (scope != null) {
                    index = keyEnd + 1
                    skipSpaces() // "artist: oasis" means the same as "artist:oasis"
                    if (index >= source.length) {
                        parts += Part(partStart, valueStart = keyEnd + 1, end = keyEnd + 1, scope, phrase = false, exclude, clause = null)
                        break
                    }
                }
                val valueStart = index
                val close = if (source[index] == '"') source.indexOf('"', index + 1) else -1
                val raw: String
                if (close > index) {
                    raw = source.substring(index + 1, close)
                    index = close + 1
                } else {
                    val start = index
                    while (index < source.length && !source[index].isWhitespace()) index++
                    raw = source.substring(start, index)
                }
                val phrase = close >= 0
                parts += Part(partStart, valueStart, end = index, scope, phrase, exclude, clause(raw, phrase, scope, exclude))
            }
            return parts
        }
    }
}
