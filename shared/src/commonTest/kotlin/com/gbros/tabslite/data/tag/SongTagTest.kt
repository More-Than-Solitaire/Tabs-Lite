package com.gbros.tabslite.data.tag

import com.gbros.tabslite.ui.common.TagChecklistUiState
import com.gbros.tabslite.ui.tags.ManageTagsUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class SongTagTest {
    /** Three tags with IDs 1 to 3 */
    private val tags = listOf("Café", "Campfire", "Easy").mapIndexed { i, name -> SongTag(i + 1, name, dateCreated = 0) }

    @Test
    fun namesAreOnOneLineAndShort() {
        assertEquals("At the campfire", SongTag.cleanName("  At  the\ncampfire "))
        assertEquals("", SongTag.cleanName(" \n "))
        assertEquals("a".repeat(30), SongTag.cleanName("a".repeat(40)))
        // an emoji isn't cut in half
        assertEquals("a".repeat(29), SongTag.cleanName("a".repeat(29) + "\uD83D\uDD25"))
    }

    @Test
    fun caseAndAccentsDontMakeAnotherTag() {
        assertEquals(SongTag.key("Café"), SongTag.key(" CAFE "))
        // names of nothing but symbols are still different
        assertNotEquals(SongTag.key("\uD83D\uDD25"), SongTag.key("\uD83C\uDFB8"))
    }

    @Test
    fun aTagIsFoundByPartOfItsName() {
        val checklist = TagChecklistUiState(tags)
        assertEquals(listOf("Café", "Campfire"), checklist.find("CA").map { it.name })
        assertEquals(tags, checklist.find(" "))
    }

    @Test
    fun onlyANewNameCanBeCreated() {
        val checklist = TagChecklistUiState(tags)
        assertEquals("Camp", checklist.newName(" Camp "))
        assertNull(checklist.newName("campfire"))
        assertNull(checklist.newName("camp", added = listOf(TagRepository.NewTag("Camp"))))
        assertNull(checklist.newName("  "))
    }

    @Test
    fun aChecklistForSeveralSongsSaysWhichTagsOnlySomeHave() {
        val checklist = TagChecklistUiState.of(tags, setOf("a", "b"), mapOf(1 to setOf("a", "b", "c"), 2 to setOf("b"), 3 to setOf("c")))
        assertEquals(setOf(1), checklist.withAll)
        assertEquals(setOf(2), checklist.withSome)
        assertEquals(listOf("Café"), checklist.onAll.map { it.name })
    }

    @Test
    fun renamingToAnotherTagsNameMergesThem() {
        val state = ManageTagsUiState(tags.map { ManageTagsUiState.Item(it, 1) })
        assertEquals("Campfire", state.mergeTarget(3, "campfire")?.name)
        assertNull(state.mergeTarget(2, "CAMPFIRE"))
        assertNull(state.mergeTarget(3, "Harder"))
    }
}
