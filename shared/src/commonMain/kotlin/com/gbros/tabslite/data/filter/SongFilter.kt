package com.gbros.tabslite.data.filter

import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.tabType

/** What songs can be filtered by; with [needsAll] a song must have every picked value, and otherwise any of them */
enum class FilterGroup(
    /** What metrics call it */
    val metricName: String,
    /** Whether a song must have every picked value */
    val needsAll: Boolean = false,
    /** Whether its values come from the tab itself, so they're only known once it's downloaded */
    val isTabDetail: Boolean = false,
) {
    Tags("tags", needsAll = true),
    Playlists("playlists", needsAll = true),
    Kind("kind", isTabDetail = true),
    Difficulty("difficulty", isTabDetail = true),
    Capo("capo", isTabDetail = true),
    Tuning("tuning", isTabDetail = true),
}

/** One value of a [FilterGroup] that songs can be filtered by */
sealed interface FilterValue {
    /** The group it's in */
    val group: FilterGroup

    /** With the user's tag [tagId]; the name isn't part of what's compared, as it can change */
    data class WithTag(val tagId: Int) : FilterValue {
        override val group get() = FilterGroup.Tags
    }

    /** In the user's playlist with [playlistId]; the title isn't part of what's compared, as it can be renamed */
    data class InPlaylist(val playlistId: Int) : FilterValue {
        override val group get() = FilterGroup.Playlists
    }

    /** Of the kind [type] */
    data class OfKind(val type: TabType) : FilterValue {
        override val group get() = FilterGroup.Kind
    }

    /** As hard as [difficulty], which is never [TabDifficulty.NotSet] */
    data class OfDifficulty(val difficulty: TabDifficulty) : FilterValue {
        override val group get() = FilterGroup.Difficulty
    }

    /** With a capo on [fret], or without one for 0 */
    data class WithCapo(val fret: Int) : FilterValue {
        override val group get() = FilterGroup.Capo
    }

    /** For an instrument tuned to [notes], lowest string first */
    data class InTuning(val notes: String) : FilterValue {
        override val group get() = FilterGroup.Tuning
    }
}

/** A value to pick, and how many songs would be left with it */
data class FilterOption(val value: FilterValue, val count: Int, val picked: Boolean)

/** What the user narrows a list of songs down to */
data class SongFilter(
    /** What they typed, with the syntax of [SearchText] */
    val text: String = "",
    /** The values they picked */
    val picked: Set<FilterValue> = emptySet(),
) {
    /** Whether every song matches */
    val isEmpty: Boolean get() = text.isBlank() && picked.isEmpty()

    /** This filter with [value] picked, or not if it was */
    fun toggled(value: FilterValue): SongFilter = copy(picked = if (value in picked) picked - value else picked + value)
}

/** The songs a [SongFilter] leaves, and what's left to filter by */
data class FilteredSongs<T>(
    /** The songs that match, in the order they were given */
    val songs: List<T>,
    /**
     * The values to pick in each group: ones some song that matches the rest of the filter has, and the picked ones. Groups that
     * can't narrow down the unfiltered songs are left out.
     */
    val options: Map<FilterGroup, List<FilterOption>>,
)

/**
 * The songs of this list that [filter] leaves.
 * @param tabsInPlaylists The IDs of the tabs in each of the user's playlists, by the playlist's ID
 * @param tabsByTag The IDs of the tabs with each of the user's tags, by the tag's ID
 */
fun <T> List<T>.filterSongs(
    filter: SongFilter, tabsInPlaylists: Map<Int, Set<String>> = emptyMap(), tabsByTag: Map<Int, Set<String>> = emptyMap(), tab: (T) -> Tab,
): FilteredSongs<T> {
    val songs = map { Song(it, tab(it), valuesOf(tab(it), tabsInPlaylists, tabsByTag)) }
    val text = SearchText.parse(filter.text)
    fun List<Song<T>>.matching(ignorePunctuation: Boolean) = filter { song ->
        text.matches(song.tab.songName, song.tab.artistName, ignorePunctuation) { lyricsOf(song.tab.content) }
    }
    // tried again without punctuation, since some names were stored without theirs ("Off" for OFF!)
    val withText = when {
        text.isEmpty -> songs
        else -> songs.matching(ignorePunctuation = false).ifEmpty { if (text.requiresPunctuation) songs.matching(ignorePunctuation = true) else emptyList() }
    }
    val picked = filter.picked.groupBy { it.group }
    fun Song<T>.matches(group: FilterGroup): Boolean {
        val values = picked[group] ?: return true
        return if (group.needsAll) values.all { it in this.values } else values.any { it in this.values }
    }
    val options = FilterGroup.entries.mapNotNull { group ->
        val narrows = songs.flatMap { it.values.filter { value -> value.group == group } }.groupingBy { it }.eachCount().any { it.value < songs.size }
        if (!narrows && picked[group] == null) return@mapNotNull null
        // the picked values of a group where any will do don't change what its other values would leave
        val others = FilterGroup.entries.filter { it != group || group.needsAll }
        val counts = withText.filter { song -> others.all { song.matches(it) } }
            .flatMap { it.values.filter { value -> value.group == group } }.groupingBy { it }.eachCount()
        val values = counts.keys + picked[group].orEmpty()
        group to values.sortedWith(VALUE_ORDER.thenByDescending { counts[it] ?: 0 }).map { FilterOption(it, counts[it] ?: 0, it in filter.picked) }
    }.toMap()
    return FilteredSongs(withText.filter { song -> FilterGroup.entries.all { song.matches(it) } }.map { it.item }, options)
}

/** A song of a list being filtered, with the values it has */
private class Song<T>(val item: T, val tab: Tab, val values: Set<FilterValue>)

/** Kinds, difficulties and capos in their own order; tags, playlists and tunings are equal, for the ones with most songs to be first */
private val VALUE_ORDER = compareBy<FilterValue> {
    when (it) {
        is FilterValue.OfKind -> it.type.ordinal
        is FilterValue.OfDifficulty -> it.difficulty.ordinal
        is FilterValue.WithCapo -> it.fret
        is FilterValue.WithTag, is FilterValue.InPlaylist, is FilterValue.InTuning -> 0
    }
}

/** Every value [tab] can be filtered by; a difficulty or tuning that isn't known is left out */
private fun valuesOf(tab: Tab, tabsInPlaylists: Map<Int, Set<String>>, tabsByTag: Map<Int, Set<String>>): Set<FilterValue> = buildSet {
    for ((tagId, tabIds) in tabsByTag) if (tab.tabId in tabIds) add(FilterValue.WithTag(tagId))
    for ((playlistId, tabIds) in tabsInPlaylists) if (tab.tabId in tabIds) add(FilterValue.InPlaylist(playlistId))
    tab.tabType?.let { add(FilterValue.OfKind(it)) }
    TabDifficulty.entries.firstOrNull { it != TabDifficulty.NotSet && it.name.equals(tab.difficulty, ignoreCase = true) }?.let { add(FilterValue.OfDifficulty(it)) }
    if (!tab.hasUnknownDetails) {
        add(FilterValue.WithCapo(tab.capo))
        add(FilterValue.InTuning(tab.tuning.trim()))
    }
}

/** A chord in a tab's content, which goes between or inside words of the lyrics */
private val CHORD = Regex("\\[ch].*?\\[/ch]", RegexOption.IGNORE_CASE)

/** Any other mark in a tab's content, such as `[tab]` and `[Verse 1]` */
private val MARK = Regex("\\[[^\\]\\n]*]")

/** The words of a tab's [content] without its chords, to find lyrics in; lines of tablature stay, as they have no words to find */
internal fun lyricsOf(content: String): String = content.replace(CHORD, "").replace(MARK, " ")
