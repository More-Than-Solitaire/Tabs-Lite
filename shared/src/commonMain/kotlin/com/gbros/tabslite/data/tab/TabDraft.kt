package com.gbros.tabslite.data.tab

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gbros.tabslite.data.tab.editor.ChordLine
import com.gbros.tabslite.data.tab.editor.EditorContent

/** An unfinished tab, kept on this device only. The columns beside [draft] are what lists of drafts show ([DraftSummary]). */
@Entity(tableName = "tab_draft")
data class TabDraft(
    /**
     * What the create tab screen was open for (e.g. `new`, or `fix:` and the tab ID); a draft saved while there was
     * another for the same thing has a number after it (`new#2`)
     */
    @PrimaryKey @ColumnInfo(name = "editor") val editor: String,

    /** The draft as the create tab screen's ViewModel encodes it */
    @ColumnInfo(name = "draft") val draft: String,

    /** The song it's for, or null if none is picked or it's a new song that hasn't been added yet */
    @ColumnInfo(name = "song_id") val songId: String? = null,

    /** The song's name, or empty if none is picked or its name hadn't loaded */
    @ColumnInfo(name = "song_name", defaultValue = "''") val songName: String = "",

    /** The song's artist, or empty as [songName] is */
    @ColumnInfo(name = "artist_name", defaultValue = "''") val artistName: String = "",

    /** [firstLineOf] what's written */
    @ColumnInfo(name = "first_line", defaultValue = "''") val firstLine: String = "",

    /** When it was last saved, in epoch milliseconds; null if that was before database version 31, which didn't keep it */
    @ColumnInfo(name = "edited_at") val editedAt: Long? = null,
) {
    /** The keys drafts are saved under ([editor]) */
    companion object {
        /** Between what the screen was open for and the draft's number; IDs never have it */
        const val NUMBER_SEPARATOR = "#"

        /** What a draft of a new tab is saved for, or of one started for the song with [songId] */
        fun forNewTab(songId: String?): String = if (songId == null) DraftKind.NewTab.key else "${DraftKind.NewTab.key}:$songId"

        /** What drafts of new versions starting from the tab with [tabId] are saved for */
        fun forNewVersion(tabId: String?): String = "${DraftKind.NewVersion.key}:$tabId"

        /** What a draft of a fix to the tab with [tabId] is saved for */
        fun forFix(tabId: String?): String = "${DraftKind.Fix.key}:$tabId"

        /** What a draft of a change to the user's own tab with [tabId] is saved for */
        fun forOwnTab(tabId: String?): String = "${DraftKind.OwnTab.key}:$tabId"

        /** The number of the draft saved under [editor]: 1 without one, and higher for later drafts */
        fun numberOf(editor: String): Int = editor.substringAfterLast(NUMBER_SEPARATOR, "").toIntOrNull() ?: 1

        /** [editor] without the draft's number: what the screen was open for */
        fun withoutNumber(editor: String): String = editor.substringBeforeLast(NUMBER_SEPARATOR)

        /** The longest [firstLineOf], in characters: more than fits on a line of any list */
        private const val MAX_FIRST_LINE_LENGTH = 120

        /** The first line of the tab in [content], as plain text: its chords' names if it's only chords, and a section's name only if there's nothing else; may be empty */
        fun firstLineOf(content: String): String {
            val lines = EditorContent.fromMarkup(content).lines.map { it.line }.filterNot { it.isBlank }
            val first = lines.firstOrNull { (it as? ChordLine)?.isSectionHeader != true } ?: lines.firstOrNull() ?: return ""
            val text = first.text.trim().ifEmpty { (first as? ChordLine)?.chords.orEmpty().joinToString(" ") { it.name } }
            return text.take(MAX_FIRST_LINE_LENGTH)
        }
    }
}

/** What an unfinished tab will be once it's finished; [key] starts the [TabDraft.editor] of its drafts, so changing one loses them */
enum class DraftKind(val key: String) {
    NewTab("new"),
    NewVersion("version"),

    /** A fix to suggest to someone's tab */
    Fix("fix"),

    /** A change to the user's own private, pending or declined tab */
    OwnTab("own"),
}

/** What a list of drafts shows about one, without all that's written in it */
data class DraftSummary(
    /** [TabDraft.editor], which opens it */
    @ColumnInfo(name = "editor") val editor: String,
    /** [TabDraft.songId] */
    @ColumnInfo(name = "song_id") val songId: String?,
    /** [TabDraft.songName] */
    @ColumnInfo(name = "song_name") val songName: String,
    /** [TabDraft.artistName] */
    @ColumnInfo(name = "artist_name") val artistName: String,
    /** [TabDraft.firstLine] */
    @ColumnInfo(name = "first_line") val firstLine: String,
    /** [TabDraft.editedAt] */
    @ColumnInfo(name = "edited_at") val editedAt: Long?,
) {
    /** What it will be once it's finished */
    val kind: DraftKind get() = TabDraft.withoutNumber(editor).substringBefore(':').let { key -> DraftKind.entries.firstOrNull { it.key == key } ?: DraftKind.NewTab }

    /** The song (for a new tab) or the tab (otherwise) the editor was open for; null for a new tab started without a song */
    val startedFrom: String? get() = TabDraft.withoutNumber(editor).substringAfter(':', "").ifEmpty { null }

    /** What to open the tab editor for to carry on from it, along with [editor] itself */
    val opensFor: EditorSubject
        get() = when (kind) {
            DraftKind.NewTab -> EditorSubject(songId = startedFrom)
            DraftKind.NewVersion -> EditorSubject(songId, startingTabId = startedFrom)
            DraftKind.Fix -> EditorSubject(songId, editTabId = startedFrom)
            DraftKind.OwnTab -> EditorSubject(songId, editTabId = startedFrom, editOwn = true)
        }
}

/** What the tab editor is open for */
data class EditorSubject(
    /** The song the tab is for, or null to pick it in the editor (or, for a fix, if it isn't known) */
    val songId: String?,
    /** The tab whose content a new version starts from, or null */
    val startingTabId: String? = null,
    /** The tab to suggest a fix to (or change in place, with [editOwn]), or null for a new tab or version */
    val editTabId: String? = null,
    /** Whether [editTabId] is the user's own tab, changed in place instead of as a fix */
    val editOwn: Boolean = false,
)
