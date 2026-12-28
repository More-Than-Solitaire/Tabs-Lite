package com.gbros.tabslite.ui.tags

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.tag.SongTag
import com.gbros.tabslite.data.tag.TagRepository
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** What the screen to rename and delete tags shows */
data class ManageTagsUiState(
    /** The user's tags, by name */
    val tags: List<Item> = emptyList(),
    /** Whether the tags haven't been read yet */
    val isLoading: Boolean = false,
) {
    /** A [tag], and how many songs have it */
    data class Item(val tag: SongTag, val songCount: Int)

    /** The other tag that renaming [tagId] to [name] would merge it into, or null if there's none of that name */
    fun mergeTarget(tagId: Int, name: String): SongTag? {
        val key = SongTag.key(name)
        return tags.firstOrNull { it.tag.tagId != tagId && SongTag.key(it.tag.name) == key }?.tag
    }
}

/** Renaming and deleting the user's tags */
class ManageTagsViewModel(
    /** Where the tags are stored */
    private val tags: TagRepository,
) : ViewModel() {
    /** What the screen shows */
    val state: StateFlow<ManageTagsUiState> = combine(tags.tags, tags.tabsByTag) { all, tabsByTag ->
        ManageTagsUiState(all.map { ManageTagsUiState.Item(it, tabsByTag[it.tagId].orEmpty().size) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ManageTagsUiState(isLoading = true))

    /** Renames the tag, or merges it into the one that already has the name ([ManageTagsUiState.mergeTarget]) */
    fun rename(tagId: Int, name: String) {
        val merges = state.value.mergeTarget(tagId, name) != null
        tags.edit { rename(tagId, name) }
        UsageMetrics.tagManaged(if (merges) "merge" else "rename")
    }

    /** Deletes the tag; its songs stay */
    fun delete(tagId: Int) {
        tags.edit { delete(tagId) }
        UsageMetrics.tagManaged("delete")
    }
}
