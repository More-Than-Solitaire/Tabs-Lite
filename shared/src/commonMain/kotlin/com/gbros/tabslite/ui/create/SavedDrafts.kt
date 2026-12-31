package com.gbros.tabslite.ui.create

import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.tab.TabDraft
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.CancellationException

/** The drafts the user saved on this device, for the create screen's ViewModel, which knows which of them it has open */
internal class SavedDrafts(
    /** Where they're stored */
    private val tabs: TabRepository,
    /** What the screen is open for, which its drafts are kept for ([TabDraft.editor] without a number) */
    private val openFor: String,
) {
    /** The editor the last edited draft for this screen is under, or null if there's none or it couldn't be read */
    suspend fun latestEditor(): String? = reading { tabs.latestDraftEditor(openFor) }

    /** The draft under [editor] as it's stored, or null if there's none or it couldn't be read */
    suspend fun stored(editor: String): String? = reading { tabs.draft(editor)?.draft }

    /** The draft under [editor], or null if there's none or it couldn't be read */
    suspend fun read(editor: String): Draft? = reading { tabs.draft(editor)?.let { Draft.decode(it.draft) } }

    /** What [read] returns, or null if it fails, which is reported */
    private suspend fun <T> reading(read: suspend () -> T?): T? = try {
        read()
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        ErrorReports.unexpected(TAG, "Couldn't read the saved draft of a tab", ex, "create_tab.read_draft")
        null
    }

    /** Saves [draft] over the one under [editor], or beside any others for this screen if that's null; returns the editor it's under. Throws if it can't. */
    suspend fun save(draft: Draft, editor: String?): String =
        editor?.also { tabs.saveDraft(draft.storedUnder(it)) } ?: saveAnother(draft, openFor)

    /** Saves [draft] beside any others for [openFor], which can be another screen; returns the editor it's under. Throws if it can't. */
    suspend fun saveAnother(draft: Draft, openFor: String): String = tabs.saveAnotherDraft(draft.storedUnder(openFor))

    /** Changes the draft under [editor], if there is one, without it counting as edited; a failure is only reported */
    suspend fun update(editor: String, change: (Draft) -> Draft) {
        try {
            val saved = tabs.draft(editor)?.let { Draft.decode(it.draft) } ?: return
            tabs.updateDraft(editor, change(saved).encode())
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't update the saved draft of a tab", ex, "create_tab.save_draft")
        }
    }

    /** Deletes the draft under [editor] if [condition] is true; if either fails the draft stays, and it's only reported */
    suspend fun delete(editor: String, condition: () -> Boolean = { true }) {
        try {
            if (condition()) tabs.deleteDraft(editor)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't delete the draft of a tab", ex, "create_tab.delete_draft")
        }
    }

    /** This draft to save under [editor], with what lists of drafts show about it */
    private fun Draft.storedUnder(editor: String) = TabDraft(
        editor = editor,
        draft = encode(),
        songId = editing.songId,
        songName = kept.songName,
        artistName = kept.artistName,
        firstLine = TabDraft.firstLineOf(editing.content),
    )
}
