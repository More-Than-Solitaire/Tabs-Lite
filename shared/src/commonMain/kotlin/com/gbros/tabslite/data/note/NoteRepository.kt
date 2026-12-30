package com.gbros.tabslite.data.note

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.DataAccess
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * The user's notes on tabs that are only on this device, written without an account. Once someone signs in, each is added to their
 * account and removed here. If the account has another note on the tab, both texts are kept in one note.
 */
class NoteRepository(
    /** Stores the notes */
    private val dataAccess: DataAccess,
    /** The account's notes */
    private val backend: TabsBackend,
    /** Whose account the notes are added to */
    private val account: AccountRepository,
    /** For work that finishes even if the screen closes */
    private val scope: CoroutineScope,
    /** Returns once the connection is back after it was lost */
    private val awaitReconnected: suspend () -> Unit,
    /** Whether notes may be added to the account: not from the in-memory copy of the database, which would forget that they were */
    private val canMove: Boolean = true,
) {
    /** One note is added at a time, so the open tab and the work at sign-in don't both add the same one */
    private val moving = Mutex()

    /** This device's note on the tab [tabId], or null if there's none, as it changes */
    fun observe(tabId: String): Flow<String?> = dataAccess.observeDeviceNote(tabId).distinctUntilChanged()

    /** Saves [text] as this device's note on the tab [tabId], trimmed and capped as the account's are; a blank one deletes it */
    suspend fun save(tabId: String, text: String) = scope.async {
        val note = TabRepository.normalizeNote(text)
        if (note == null) dataAccess.deleteDeviceNote(tabId) else dataAccess.upsert(DeviceNote(tabId, note))
    }.await()

    /** Adds this device's notes to the account of whoever signs in, trying again when the connection is back */
    fun start() {
        if (!canMove || !account.accountsAvailable) return
        scope.launch {
            // not to an account that's being deleted, which would take the notes with it
            combine(account.signedInUid, account.deletingUid) { uid, deleting -> uid.takeIf { it != deleting } }.distinctUntilChanged().collectLatest { uid ->
                if (uid == null) return@collectLatest
                while (!moveAll()) awaitReconnected()
            }
        }
    }

    /** Adds every note on this device to the account; returns whether there's no point in trying again when the connection is back */
    private suspend fun moveAll(): Boolean {
        var reachedServer = true
        for (tabId in dataAccess.getDeviceNoteTabIds()) {
            try {
                moveToAccount(tabId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (ErrorReports.isExpected(ex)) reachedServer = false
                ErrorReports.unexpected(TAG, "Couldn't add this device's note on tab $tabId to the account", ex, "note.move")
            }
        }
        return reachedServer
    }

    /**
     * Adds this device's note on the tab [tabId], if there is one, to the signed-in user's, and then removes it here. It stays here if
     * the two together are longer than a note can be. Throws if the server can't be reached.
     */
    suspend fun moveToAccount(tabId: String) = moving.withLock {
        val uid = account.signedInUid.value
        if (!canMove || uid == null || uid == account.deletingUid.value) return@withLock
        val text = dataAccess.getDeviceNote(tabId)?.text ?: return@withLock
        val added = backend.mergeNote(uid, tabId) { current -> combined(current, text) }
        if (added) dataAccess.deleteDeviceNote(tabId, text) else AppLog.i(TAG, "The notes on tab $tabId are too long to combine")
    }

    companion object {
        /** The account's note [current] with this device's note [text] under it, or just one if it has the other's text; null if that's too long for a note */
        fun combined(current: String?, text: String): String? = when {
            current == null || current in text -> text
            text in current -> current
            else -> "$current\n\n$text".takeIf { it.length <= TabRepository.MAX_NOTE_LENGTH }
        }
    }
}
