package com.gbros.tabslite.data.tab

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of what a [DraftSummary] opens the editor for */
class DraftSummaryTest {
    /** The draft saved under [editor], for the song with [songId] */
    private fun draft(editor: String, songId: String? = null) = DraftSummary(editor, songId, songName = "", artistName = "", firstLine = "", editedAt = null)

    @Test
    fun aNewTabOpensForTheSongItWasStartedFor() {
        // not for one picked in the editor since, which the draft itself has
        assertEquals(EditorSubject(songId = null), draft(TabDraft.forNewTab(null) + "#2", songId = "song").opensFor)
        assertEquals(EditorSubject(songId = "song"), draft(TabDraft.forNewTab("song"), songId = "song").opensFor)
    }

    @Test
    fun aNewVersionOpensForTheTabItStartsFrom() {
        assertEquals(EditorSubject("song", startingTabId = "a"), draft(TabDraft.forNewVersion("a") + "#3", songId = "song").opensFor)
    }

    @Test
    fun aChangedTabOpensForThatTab() {
        assertEquals(EditorSubject(songId = null, editTabId = "a"), draft(TabDraft.forFix("a")).opensFor)
        assertEquals(EditorSubject("song", editTabId = "b", editOwn = true), draft(TabDraft.forOwnTab("b"), songId = "song").opensFor)
    }
}
