package com.gbros.tabslite.data.tag

import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.filter.FilterValue
import com.gbros.tabslite.data.filter.SongFilter
import com.gbros.tabslite.data.filter.filterSongs
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** The user's own tags for songs. Every edition has them, without an account. */
class TagRepository(
    /** Where the tags and the tagged songs are stored */
    private val dataAccess: DataAccess,
    /** Where [edit]s run */
    private val scope: CoroutineScope,
    /** When tags are made and songs tagged */
    private val clock: Clock = Clock.System,
) {
    /** Every tag, by name */
    val tags: Flow<List<SongTag>> = dataAccess.observeTags().map { it.byName() }.distinctUntilChanged()

    /** The IDs of the tabs with each tag, by the tag's ID (left out if it has none) */
    val tabsByTag: Flow<Map<Int, Set<String>>> = dataAccess.observeTaggedTabs()
        .map { tagged -> tagged.groupBy({ it.tagId }, { it.tabId }).mapValues { it.value.toSet() } }
        .distinctUntilChanged()

    /** Each tagged tab's tags, by the tab's ID */
    val tagsOfTabs: Flow<Map<String, List<SongTag>>> = combine(tags, tabsByTag) { tags, tabsByTag ->
        buildMap<String, MutableList<SongTag>> {
            for (tag in tags) for (tabId in tabsByTag[tag.tagId].orEmpty()) getOrPut(tabId) { mutableListOf() } += tag
        }
    }.distinctUntilChanged()

    /** The IDs of the tags the tab has, as they change */
    fun observeTagIdsOfTab(tabId: String): Flow<Set<Int>> = dataAccess.observeTagIdsOfTab(tabId).map { it.toSet() }.distinctUntilChanged()

    /**
     * The stored tabs that have every one of the tags [tagIds] and match [text] ([com.gbros.tabslite.data.filter.SearchText]), by song name.
     * Tags that were deleted don't count; without any left there are none. Tabs not downloaded yet are left out until they are.
     */
    fun search(tagIds: Set<Int>, text: String): Flow<List<Tab>> = combine(dataAccess.observeTabsWithTags(), tags, tabsByTag) { tabs, tags, tabsByTag ->
        val picked = tags.filter { it.tagId in tagIds }.mapTo(mutableSetOf<FilterValue>()) { FilterValue.WithTag(it.tagId) }
        if (picked.isEmpty()) emptyList()
        else tabs.filterSongs(SongFilter(text, picked), tabsByTag = tabsByTag) { it }.songs.sortedWith(compareBy({ it.songName.lowercase() }, { it.artistName.lowercase() }))
    }.distinctUntilChanged().flowOn(scope.coroutineContext.minusKey(Job)) // finding lyrics reads every tab

    /**
     * In the app's scope rather than the screen's, so it's saved even if the screen closes right away. A failure is reported,
     * and [onFailed] called.
     */
    fun edit(onFailed: () -> Unit = {}, change: suspend TagRepository.() -> Unit) {
        scope.launch {
            try {
                change()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't save a change to the tags: ${ex.message}", ex, "tags.edit")
                onFailed()
            }
        }
    }

    /** A tag to make, called [name], with the color [color] or, if that's null, one that few of the other tags have */
    data class NewTag(val name: String, val color: String? = null)

    /** What the user changed in the tags of some songs */
    data class Change(
        /** The IDs of the tags to add to every song */
        val add: Set<Int> = emptySet(),
        /** The IDs of the tags to remove from every song */
        val remove: Set<Int> = emptySet(),
        /** New tags to add to every song; if there's already a tag of that name, it adds that and leaves its color */
        val create: List<NewTag> = emptyList(),
    ) {
        /** Whether nothing changed */
        val isEmpty: Boolean get() = add.isEmpty() && remove.isEmpty() && create.isEmpty()
    }

    /** Makes [change] to the tags of the tabs [tabIds]; returns whether there was room for all of it ([SongTag.MAX_TAGS], [SongTag.MAX_SONGS]) */
    suspend fun changeTags(tabIds: Collection<String>, change: Change): Boolean =
        dataAccess.changeTags(tabIds.distinct(), change.add, change.remove, cleaned(change.create), now())

    /** The tag [name] would be the same as, or null if there's none; [exceptTagId] doesn't count */
    suspend fun findByName(name: String, exceptTagId: Int? = null): SongTag? = dataAccess.findTagByName(name, exceptTagId)

    /** [tags] as they're stored, without the ones that have no name */
    private fun cleaned(tags: List<NewTag>): List<NewTag> =
        tags.map { NewTag(SongTag.cleanName(it.name), TagColor.parse(it.color)) }.filter { it.name.isNotEmpty() }

    /**
     * Gives the tag another name and color. If there's already one of that name, its songs get that one instead, which keeps its color,
     * and this one goes. Does nothing for an empty name.
     */
    suspend fun update(tagId: Int, name: String, color: String) {
        val clean = SongTag.cleanName(name)
        if (clean.isNotEmpty()) dataAccess.updateOrMergeTag(tagId, clean, TagColor.parse(color) ?: TagColor.DEFAULT_HEX)
    }

    /** Deletes the tag; its songs stay */
    suspend fun delete(tagId: Int) = dataAccess.deleteTag(tagId)

    /** Every tag with its songs, for a backup file */
    suspend fun export(): List<TagBackup> {
        val tagged = dataAccess.getTaggedTabs().groupBy { it.tagId }
        return dataAccess.getTags().byName().map { tag -> TagBackup(tag.name, tag.color, tagged[tag.tagId].orEmpty().map { it.tabId }) }
    }

    /** Adds the tags of a backup file and their songs to the ones there are, and returns the IDs of the tabs in them */
    suspend fun import(tags: List<TagBackup>): Set<String> {
        for (tag in tags) {
            val create = cleaned(listOf(NewTag(tag.name, tag.color)))
            if (create.isNotEmpty()) dataAccess.changeTags(tag.tabIds.distinct(), emptySet(), emptySet(), create, now())
        }
        return tags.flatMapTo(mutableSetOf()) { it.tabIds }
    }

    /** The time, in milliseconds */
    private fun now(): Long = clock.now().toEpochMilliseconds()
}
