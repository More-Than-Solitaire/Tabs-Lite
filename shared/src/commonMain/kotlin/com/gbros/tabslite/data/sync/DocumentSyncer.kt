package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.sync.PlaylistSync.Action
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.UsageMetrics
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps documents of one kind ([PlaylistSyncer]'s playlists, [TagSyncer]'s tags) the same on this device and in the account, each document as
 * [PlaylistSync] sees a playlist. Runs only while someone is signed in with Pro; what's on the device stays when Pro ends. Each
 * write is awaited, so a document is only recorded as synced once the account has accepted it.
 */
abstract class DocumentSyncer<A : Any>(
    /** What a document is called in logs, and in reports as "[what].sync": "playlist" or "tag" */
    private val what: String,
    /** Who is signed in, and whether they have Pro */
    private val account: AccountRepository,
    /** Where [start] runs syncing */
    private val scope: CoroutineScope,
) {
    //#region what differs between the kinds

    /** Gets the local documents ready to sync with [uid]'s, which another account may have synced last */
    protected abstract suspend fun prepareLocal(uid: String)

    /** What the functions below need to know about [uid]'s account; retries until it's found */
    protected abstract suspend fun open(uid: String): A

    /** The account's live documents, as [RemotePlaylistStore.observeOwned] gives them */
    protected abstract fun observeRemote(account: A): Flow<RemotePlaylistStore.Snapshot>

    /** Emits at first, and whenever a local document may have changed */
    protected abstract fun observeLocalChanges(): Flow<Int>

    /** The local documents that sync */
    protected abstract suspend fun loadLocal(): List<PlaylistSync.LocalPlaylist>

    /** The sync ID of the account's document [documentId] */
    protected open fun syncIdOf(account: A, documentId: String): String = documentId

    /** The fields of the account's document [syncId], which may be a tombstone; null if there's none */
    protected abstract suspend fun readRemote(account: A, syncId: String): Map<String, Any?>?

    /** Merges [fields] into the account's document [syncId] as [RemotePlaylistStore.mergeIfUnchanged] does */
    protected abstract suspend fun writeRemote(account: A, syncId: String, fields: Map<String, Any>, unchanged: (Map<String, Any?>?) -> Boolean): Boolean

    /** The document [syncId] from its [fields] */
    protected abstract fun parse(syncId: String, fields: Map<String, Any?>): PlaylistSync.RemotePlaylist

    /** The fields to write for a document with [content] */
    protected abstract suspend fun documentOf(account: A, dateCreated: Long, content: PlaylistSync.Content): Map<String, Any>

    /** The fields to write for a deleted document */
    protected abstract fun tombstoneOf(account: A): Map<String, Any>

    /** Whether the document can be deleted at all */
    protected open fun canDelete(syncId: String): Boolean = true

    /** Merged [content] in the form [loadLocal] and [parse] would give it */
    protected open fun normalized(content: PlaylistSync.Content): PlaylistSync.Content = content

    /** Every document's sync state */
    protected abstract suspend fun loadStates(): List<PlaylistSync.SyncedState>

    /** Remembers that the document matched the account's at [content] */
    protected abstract suspend fun saveState(syncId: String, content: PlaylistSync.Content)

    /** Deletes the document's sync state */
    protected abstract suspend fun forgetState(syncId: String)

    /** Makes the local document match [content], creating it if needed; false, changing nothing, if its hash is no longer [localHash] */
    protected abstract suspend fun applyRemote(syncId: String, dateCreated: Long, content: PlaylistSync.Content, localHash: String?): Boolean

    /** Deletes the local document; false if its hash is no longer [localHash] */
    protected abstract suspend fun deleteLocal(syncId: String, localHash: String?): Boolean

    /** One run of syncing finished, for the usage metrics */
    protected abstract fun reportFinished(outcome: UsageMetrics.Outcome)

    //#endregion

    /** Keeps preparing the local playlists and reconciling from running at the same time */
    private val mutex = Mutex()
    /** Whether [start] has run */
    private var started = false

    /** So refused content isn't written again until the document changes (see [PlaylistSync.plan]) */
    private val rejectedHashes = AtomicReference<Map<String, String>>(emptyMap())

    /**
     * Until the listener shows a write, the last snapshot still has the document as it was before, which
     * would look like an edit made elsewhere and be applied here, undoing the upload.
     */
    private val unconfirmedWrites = AtomicReference<Map<String, UnconfirmedWrite>>(emptyMap())

    /** [before] is the [contentKey] of the document the write was planned from */
    private class UnconfirmedWrite(val before: String?, val document: Map<String, Any?>)

    /** Safe to call more than once. */
    fun start() {
        if (started) return
        started = true

        scope.launch {
            // an account being deleted would get this device's playlists again once the server deleted them
            combine(account.signedInUid, account.isPlus, account.deletingUid) { uid, plus, deleting -> uid.takeIf { plus && uid != deleting } }
                .distinctUntilChanged()
                .collectLatest { uid ->
                    // collectLatest cancels the previous account's sync when this changes
                    if (uid != null) syncAccountWithRetries(uid)
                }
        }
    }

    /** Firestore's listener reporting an error ends its flow, so without retries syncing would stop until the next sign-in */
    private suspend fun syncAccountWithRetries(uid: String) {
        var retryDelay = RESTART_MIN_MS
        while (true) {
            try {
                syncAccount(uid)
                return
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Syncing ${what}s stopped, trying again in ${retryDelay / 1000}s", ex)
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(RESTART_MAX_MS)
            }
        }
    }

    /** Syncs [uid]'s documents whenever the server's copy or the local ones change; throws if the server's listener fails */
    @OptIn(FlowPreview::class)
    private suspend fun syncAccount(uid: String) = coroutineScope {
        rejectedHashes.store(emptyMap())
        unconfirmedWrites.store(emptyMap())
        mutex.withLock { prepareLocal(uid) }
        val account = open(uid)

        // Only plan from what the server has: reconciling against a stale or incomplete cached snapshot
        // could resurrect or drop documents, or overwrite edits made on other devices while offline.
        val remote = observeRemote(account)
        val localChanges = observeLocalChanges().debounce(LOCAL_CHANGE_DEBOUNCE_MS)
        // bumped to sync again after a conflict or a write that didn't reach the server
        val retries = MutableStateFlow(0)
        var retriesInARow = 0
        combine(remote, localChanges, retries) { snapshot, _, _ -> snapshot }
            .filterNot { snapshot -> snapshot.isFromCache }
            .conflate()
            .collect { snapshot ->
                val outcomes = try {
                    reconcile(account, snapshot)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    ErrorReports.unexpected(TAG, "Syncing ${what}s failed", ex, "$what.sync")
                    if (!ErrorReports.isExpected(ex)) {
                        reportFinished(UsageMetrics.Outcome.ERROR)
                        return@collect
                    }
                    // the listener may not notice a short loss of connection, so it's tried again below
                    listOf(Outcome.OFFLINE)
                }
                reportFinished(
                    when {
                        Outcome.FAILED in outcomes -> UsageMetrics.Outcome.ERROR
                        Outcome.OFFLINE in outcomes -> UsageMetrics.Outcome.OFFLINE
                        Outcome.REFUSED in outcomes -> UsageMetrics.Outcome.UNAVAILABLE
                        else -> UsageMetrics.Outcome.SUCCESS
                    }
                )
                // the listener may not have noticed a short loss of connection, or be slow, so sync
                // again after a while anyway, a few times
                if ((Outcome.CONFLICT in outcomes || Outcome.OFFLINE in outcomes) && retriesInARow < MAX_RETRIES) {
                    val wait = (RETRY_MIN_MS shl retriesInARow).coerceAtMost(RESTART_MAX_MS)
                    retriesInARow++
                    launch {
                        delay(wait)
                        retries.value++
                    }
                } else {
                    retriesInARow = 0
                }
            }
    }

    /** How syncing one document ended */
    private enum class Outcome {
        DONE,

        /** Nothing was written; the next sync plans again */
        CONFLICT,

        /** The server couldn't be reached, or didn't answer in time */
        OFFLINE,

        /** The account refused the write (Pro may have just ended) */
        REFUSED,

        /** Something unexpected went wrong, and was reported */
        FAILED,
    }

    /** Writes to different documents go out together, so one slow or failed write doesn't hold up the others. */
    private suspend fun reconcile(account: A, snapshot: RemotePlaylistStore.Snapshot): List<Outcome> = mutex.withLock {
        val local = loadLocal()
        val listed = snapshot.documents.associate { document -> syncIdOf(account, document.id) to document.fields }
        val documents = withUnconfirmedWrites(listed + readUnlisted(account, local.map { it.syncId }.filter { it !in listed }))
        val remote = documents.map { (syncId, fields) -> parse(syncId, fields) }
        val localHashes = local.associate { it.syncId to it.content.hash }
        val syncStates = loadStates().associateBy { state -> state.syncId }
        val lastSyncedHashes = syncStates.mapValues { (_, state) -> state.hash }
        val lastSyncedContents = syncStates.mapNotNull { (id, state) -> state.content?.let { id to it } }.toMap()

        val actions = PlaylistSync.plan(local, remote, lastSyncedHashes, rejectedHashes.load(), lastSyncedContents)
            .map { action -> if (action is Action.Merge) action.copy(merged = normalized(action.merged)) else action }
        coroutineScope {
            actions.map { action -> async { perform(account, action, localHashes[action.syncId], documents[action.syncId]) } }.awaitAll()
        }
    }

    /**
     * The snapshot only has live documents, so each of these is a tombstone (deleted on another device),
     * or has no document: not uploaded yet. Usually there are none, or only a few.
     */
    private suspend fun readUnlisted(account: A, syncIds: List<String>): Map<String, Map<String, Any?>> = coroutineScope {
        syncIds.map { syncId -> async { readRemote(account, syncId)?.let { fields -> syncId to fields } } }
            .awaitAll()
            .filterNotNull()
            .toMap()
    }

    /** [documents] with this device's unconfirmed writes in place of the copies from before them */
    private fun withUnconfirmedWrites(documents: Map<String, Map<String, Any?>>): Map<String, Map<String, Any?>> {
        val unconfirmed = unconfirmedWrites.load()
        if (unconfirmed.isEmpty()) return documents
        val result = documents.toMutableMap()
        for ((syncId, write) in unconfirmed) {
            if (contentKey(syncId, documents[syncId]) == write.before) {
                // the snapshot is from before this device's write
                result[syncId] = write.document
            } else {
                // the snapshot has the write, or something written after it
                unconfirmedWrites.update { it - syncId }
            }
        }
        return result
    }

    /**
     * Local changes are skipped if the document no longer has [localHash]: the user's change starts the next sync.
     * Failures are logged (and reported if unexpected) rather than thrown, so the others still sync.
     */
    private suspend fun perform(account: A, action: Action, localHash: String?, planned: Map<String, Any?>?): Outcome = try {
        when (action) {
            is Action.Upload -> {
                if (!write(account, action, planned, documentOf(account, action.playlist.dateCreated, action.playlist.content))) return Outcome.CONFLICT
                // even if it was edited meanwhile, this is what the account has now
                saveState(action.syncId, action.playlist.content)
            }
            is Action.ApplyRemote -> {
                if (!applyRemote(action.syncId, action.playlist.dateCreated, action.playlist.content, localHash)) skipped(action)
                else saveState(action.syncId, action.playlist.content)
            }
            is Action.Merge -> {
                if (!write(account, action, planned, documentOf(account, action.dateCreated, action.merged))) return Outcome.CONFLICT
                // Edited meanwhile: the account has the merged copy, but this device doesn't, so the
                // sync state stays where both last matched, and the next sync merges the edit in.
                if (!applyRemote(action.syncId, action.dateCreated, action.merged, localHash)) skipped(action)
                else saveState(action.syncId, action.merged)
            }
            is Action.DeleteLocal -> {
                if (!deleteLocal(action.syncId, localHash)) skipped(action)
                else forgetState(action.syncId)
            }
            is Action.UploadDeletion -> {
                if (canDelete(action.syncId)) {
                    // The sync state stays until a snapshot shows the account has the tombstone: if the account
                    // refuses it, the sync state tells the next sync it was deleted here rather than never downloaded.
                    if (!write(account, action, planned, tombstoneOf(account))) return Outcome.CONFLICT
                }
            }
            is Action.MarkSynced -> saveState(action.syncId, action.content)
            is Action.Forget -> forgetState(action.syncId)
        }
        Outcome.DONE
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: AccessDeniedException) {
        AppLog.w(TAG, "The account refused $what ${action.syncId}", ex)
        Outcome.REFUSED
    } catch (ex: Exception) {
        if (ErrorReports.isExpected(ex)) {
            AppLog.w(TAG, "Couldn't sync $what ${action.syncId}, as the server couldn't be reached", ex)
            Outcome.OFFLINE
        } else {
            ErrorReports.unexpected(TAG, "Couldn't sync $what ${action.syncId}", ex, "$what.sync")
            Outcome.FAILED
        }
    }

    /** Logs that [action] was skipped because the document changed while syncing */
    private fun skipped(action: Action) {
        AppLog.i(TAG, "The $what ${action.syncId} changed while syncing; it's synced again from its changes")
    }

    /**
     * Merged, so fields sync doesn't write (like its visibility) are kept. False if the account's copy changed
     * since [planned]. If the account refuses it, the sync state isn't touched, so the next sync still sees the edit as unsent.
     */
    private suspend fun write(account: A, action: Action, planned: Map<String, Any?>?, fields: Map<String, Any>): Boolean {
        val syncId = action.syncId
        val expected = contentKey(syncId, planned)
        val written = try {
            withWriteTimeout {
                writeRemote(account, syncId, fields) { current -> contentKey(syncId, current) == expected }
            }
        } catch (ex: AccessDeniedException) {
            PlaylistSync.writtenHash(action)?.let { hash -> rejectedHashes.update { it + (syncId to hash) } }
            throw ex
        }
        if (written) {
            rejectedHashes.update { it - syncId }
            val document = planned.orEmpty() + fields
            if (contentKey(syncId, document) != expected) {
                unconfirmedWrites.update { it + (syncId to UnconfirmedWrite(expected, document)) }
            }
        } else {
            // the account has moved on from what this device last wrote, if anything
            unconfirmedWrites.update { it - syncId }
            AppLog.i(TAG, "The $what $syncId changed in the account while syncing; it's synced again from its changes")
        }
        return written
    }

    /** Null for no document */
    private fun contentKey(syncId: String, fields: Map<String, Any?>?): String? =
        fields?.let { parse(syncId, it) }?.let { document -> "${document.deleted} ${document.content.hash}" }

    companion object {
        /** How long local changes must settle before they start a sync, in milliseconds */
        private const val LOCAL_CHANGE_DEBOUNCE_MS = 1000L
        /** The first wait before retrying a stopped sync, in milliseconds; it doubles each time */
        internal const val RESTART_MIN_MS = 5_000L
        /** The longest wait between those retries, and between extra syncs, in milliseconds */
        internal const val RESTART_MAX_MS = 5 * 60_000L
        /** The first wait before an extra sync after a conflict or going offline, in milliseconds; it doubles each time */
        private const val RETRY_MIN_MS = 5_000L
        /** The most extra syncs in a row after conflicts or going offline */
        private const val MAX_RETRIES = 5
    }
}
