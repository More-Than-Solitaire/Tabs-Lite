package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.utilities.UsageMetrics

/** The user's tags with which of them a song has, or several picked together, to tick and untick */
data class TagChecklistUiState(
    /** Every tag, by name */
    val tags: List<SongTag> = emptyList(),
    /** The IDs of the tags that every one of the songs has */
    val withAll: Set<Int> = emptySet(),
    /** The IDs of the tags that some of the songs have, but not all */
    val withSome: Set<Int> = emptySet(),
) {
    /** The tags every one of the songs has */
    val onAll: List<SongTag> get() = tags.filter { it.tagId in withAll }

    /** The tags whose names have [text] in them, whatever its case and accents; all of them for no text */
    fun find(text: String): List<SongTag> {
        val key = SongTag.key(text)
        return if (key.isEmpty()) tags else tags.filter { key in SongTag.key(it.name) }
    }

    /** The color to offer for another new tag, beside the ones there are and the new ones [added] */
    fun suggestedColor(added: List<TagRepository.NewTag> = emptyList()): String = TagColor.suggest(tags.map { it.color } + added.mapNotNull { it.color })

    /** The name of the tag that could be made from [text], or null if it's empty, there is one, or it's among the new ones [added] */
    fun newName(text: String, added: List<TagRepository.NewTag> = emptyList()): String? {
        val name = SongTag.cleanName(text)
        val key = SongTag.key(name)
        return name.takeIf { it.isNotEmpty() && tags.none { tag -> SongTag.key(tag.name) == key } && added.none { new -> SongTag.key(new.name) == key } }
    }

    companion object {
        /** The checklist of [tags] for the songs [tabIds], given the tabs [tabsByTag] has for each tag ID */
        fun of(tags: List<SongTag>, tabIds: Set<String>, tabsByTag: Map<Int, Set<String>>): TagChecklistUiState {
            val counts = tags.associate { tag -> tag.tagId to tabIds.count { it in tabsByTag[tag.tagId].orEmpty() } }
            return TagChecklistUiState(
                tags = tags,
                withAll = counts.filterValues { it > 0 && it == tabIds.size }.keys,
                withSome = counts.filterValues { it > 0 && it < tabIds.size }.keys,
            )
        }
    }
}

/** Makes [change] to the tags of the tabs [tabIds], if there is any, saying how it went; [from] is where, for metrics */
internal fun TagRepository.changeTagsAndSay(tabIds: Set<String>, change: TagRepository.Change, from: String, onMessage: (UserMessage) -> Unit) {
    if (change.isEmpty) return
    edit(onFailed = { onMessage(UserMessage(Message.TagsChangeFailed, isError = true)) }) {
        val hadRoom = changeTags(tabIds, change)
        UsageMetrics.tagsChanged(from, tabIds.size, added = change.add.size + change.create.size, removed = change.remove.size, created = change.create.size)
        onMessage(if (hadRoom) UserMessage(Message.TagsChanged) else UserMessage(Message.TagsFull, isError = true))
    }
}
