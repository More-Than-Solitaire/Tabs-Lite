package com.gbros.tabslite.testing

import kotlin.concurrent.Volatile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.SharedPlaylist
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/**
 * An in-memory stand-in for the server's synced and shared playlists, which behaves like the real one, so tests check what other devices see.
 * While not [online], the device sees the playlists as they last were (marked as cached), and transactions fail, as with Firestore.
 */
class FakeRemotePlaylistStore : RemotePlaylistStore {

    /**
     * The user the server sees as signed in, or null if nobody is. Set by [TestApp.signIn].
     */
    @Volatile
    var signedInUid: String? = null

    /**
     * The playlist documents by ID
     */
    private val documents = MutableStateFlow<Map<String, Map<String, Any?>>>(emptyMap())
    private val favoritesIds = mutableMapOf<String, String>()  // uid to the ID of its Favorites
    private val favoritesLock = Mutex()
    private var serverTime = 1_800_000_000_000L

    //#region what other devices see, and do

    /**
     * The titles of the playlists [uid]'s account has, as its other devices and the website see
     * them: not deleted, and not Favorites
     */
    fun playlistTitles(uid: String): Set<String> = ownedBy(uid)
        .filter { (id, fields) -> id != favoritesIds[uid] && fields["deleted"] != true }
        .map { (_, fields) -> fields["title"] as String }
        .toSet()

    /**
     * Another of [uid]'s devices creates a playlist named [title] holding [tabIds]
     */
    fun createOnAnotherDevice(uid: String, title: String, tabIds: List<String>) {
        val id = RemotePlaylists.newId()
        val entries = tabIds.mapIndexed { index, tabId -> PlaylistSync.Entry(tabId, transpose = 0, dateAdded = index.toLong()) }
        write(id, RemotePlaylists.document(uid, dateCreated = serverTime, PlaylistSync.contentOf(id, title, "", entries), emptyMap()))
    }

    /**
     * Someone else ([ownerUid]) shares a playlist named [title] holding these songs, by tab ID
     *
     * @return the ID it's shared with, as in its link
     */
    fun shareFromAnotherAccount(ownerUid: String, title: String, songs: Map<String, Pair<String, String>>): String {
        val id = RemotePlaylists.newId()
        val entries = songs.keys.mapIndexed { index, tabId -> PlaylistSync.Entry(tabId, transpose = 0, dateAdded = index.toLong()) }
        val content = PlaylistSync.contentOf(id, title, "", entries)
        write(id, RemotePlaylists.document(ownerUid, dateCreated = serverTime, content, songs) + (RemotePlaylists.VISIBILITY_FIELD to RemotePlaylists.LINK))
        return id
    }

    /** Puts [playlist] online as [id], owned by [ownerUid] and shared with [people], or with a link if that's null */
    @Synchronized
    fun putOnline(id: String, ownerUid: String, playlist: SharedPlaylist.Snapshot, people: List<SharingRules.Access>?) {
        val content = PlaylistSync.contentOf(id, playlist.title, playlist.description, playlist.entries.map { PlaylistSync.Entry(it.tabId, it.transpose, it.dateAdded) })
        val document = RemotePlaylists.document(ownerUid, dateCreated = serverTime, content, playlist.entries.associate { it.tabId to (it.songName to it.artistName) })
        write(id, document + (RemotePlaylists.VISIBILITY_FIELD to if (people == null) RemotePlaylists.LINK else RemotePlaylists.PRIVATE))
        people.orEmpty().forEach { addMember(id, it) }
    }

    /** Shares the playlist [id] with [person], as if they had joined it with an invite */
    @Synchronized
    fun addMember(id: String, person: SharingRules.Access) {
        accessDocuments[id to person.uid] = mapOf("uid" to person.uid, "name" to person.name, "joinedAt" to person.joinedAtMs)
        write(id, mapOf(SharingRules.MEMBERS_FIELD to (membersOf(id) + person.uid).distinct()), updateTime = false)
    }

    /** Puts [invite] to the playlist [id] online, for whoever has its [secret] */
    @Synchronized
    fun putInvite(id: String, secret: String, invite: SharingRules.Invite) {
        invites[id to secret] = invite
    }

    /**
     * The owner of the playlist shared as [id] stops sharing it
     */
    fun stopSharingFromAnotherAccount(id: String) = write(id, mapOf(RemotePlaylists.VISIBILITY_FIELD to RemotePlaylists.PRIVATE))

    /**
     * The titles of [uid]'s playlists as its other devices and the website see them (like
     * [playlistTitles]), sorted, with a title listed once per playlist that has it
     */
    fun playlistTitleList(uid: String): List<String> = ownedBy(uid)
        .filter { (id, fields) -> id != favoritesIds[uid] && fields["deleted"] != true }
        .map { (_, fields) -> fields["title"] as String }
        .sorted()

    /**
     * The tab IDs in [uid]'s playlist named [title], in order
     */
    fun tabIdsIn(uid: String, title: String): List<String> = RemotePlaylists.parseRemote(idOf(uid, title), ownedBy(uid).getValue(idOf(uid, title)))
        .content.entries.map { it.tabId }

    /**
     * Another of [uid]'s devices changes the songs in its playlist named [title] to [tabIds]
     */
    fun editOnAnotherDevice(uid: String, title: String, tabIds: List<String>) {
        val id = idOf(uid, title)
        val entries = tabIds.mapIndexed { index, tabId -> PlaylistSync.Entry(tabId, transpose = 0, dateAdded = index.toLong()) }
        val dateCreated = (documents.value.getValue(id)["dateCreated"] as? Number)?.toLong() ?: serverTime
        write(id, RemotePlaylists.document(uid, dateCreated, PlaylistSync.contentOf(id, title, "", entries), emptyMap()))
    }

    /**
     * Another of [uid]'s devices deletes its playlist named [title], leaving a tombstone
     */
    fun deleteOnAnotherDevice(uid: String, title: String) = write(idOf(uid, title), RemotePlaylists.tombstone(uid))

    /**
     * The account loses the document of its playlist named [title], as if it had never been
     * uploaded (e.g. deleted by hand on the server)
     */
    fun loseDocument(uid: String, title: String) {
        val id = idOf(uid, title)
        documents.value = documents.value - id
    }

    /**
     * The playlists read by ID ([read]), in order
     */
    val reads: MutableList<String> = mutableListOf()

    @Synchronized
    private fun recordRead(id: String) {
        reads += id
    }

    private fun idOf(uid: String, title: String): String =
        ownedBy(uid).entries.single { (_, fields) -> fields["title"] == title && fields["deleted"] != true }.key

    /**
     * Whether the server refuses this device's playlist writes, as it does when Pro has ended on
     * the server before the app noticed
     */
    @Volatile
    var refuseWrites: Boolean = false

    /**
     * Whether this device can reach the server. Offline, its listeners send what they last had,
     * marked as cached, and its transactions fail; back online, they send what the server has now.
     */
    val online = MutableStateFlow(true)

    /**
     * Whether the server is slow to answer this device's writes: they wait until [answerHeldWrites]
     * (or the app is closed, [answerHeldWritesWhileClosed])
     */
    @Volatile
    var holdWrites: Boolean = false

    /**
     * Writes waiting for the server ([holdWrites]): each one carries itself out, and returns
     * whether it wrote anything
     */
    private val held = mutableListOf<Pair<() -> Boolean, CompletableDeferred<Boolean>>>()

    /**
     * The server answers the writes it held ([holdWrites]), carrying them out
     */
    fun answerHeldWrites() {
        for ((carryOut, answer) in takeHeld()) answer.completeWith(runCatching(carryOut))
    }

    /**
     * The server answers the writes it held while the app was closed: they're carried out if
     * [accepted] (the app wasn't told), or never reach the server if not
     */
    fun answerHeldWritesWhileClosed(accepted: Boolean) {
        for ((carryOut, _) in takeHeld()) if (accepted) runCatching(carryOut)
    }

    @Synchronized
    private fun takeHeld(): List<Pair<() -> Boolean, CompletableDeferred<Boolean>>> = held.toList().also { held.clear() }

    /**
     * Something to do once, after the next write is sent but before the server carries it out: an
     * edit another device makes meanwhile, say
     */
    @Volatile
    var beforeNextWrite: (() -> Unit)? = null

    /**
     * How many of this device's next writes can't reach the server although its listeners still
     * show it as online, as in the moments before Firestore notices the connection is gone
     */
    @Volatile
    var unreachableWrites: Int = 0

    /**
     * How many of this device's writes the server refused ([refuseWrites])
     */
    @Volatile
    var refusedWrites: Int = 0
        private set

    /**
     * How many of this device's writes found the playlist changed since it was planned, so wrote nothing
     */
    @Volatile
    var conflicts: Int = 0
        private set

    //#endregion

    //#region RemotePlaylistStore

    /**
     * How many of the next [observeOwned] listeners fail as soon as they start, as when Firestore's
     * listener reports an error
     */
    @Volatile
    var failingListeners: Int = 0

    /**
     * What listeners show while they lag behind the server ([holdSnapshots]), or null if they don't
     */
    private val heldSnapshot = MutableStateFlow<Map<String, Map<String, Any?>>?>(null)

    /**
     * Until [releaseSnapshots], listeners keep showing the playlists as they are now, though this device's writes still reach the server,
     * as when a transaction was accepted but the listener hasn't been sent it yet.
     */
    fun holdSnapshots() {
        heldSnapshot.value = documents.value
    }

    /**
     * Listeners catch up with the server
     */
    fun releaseSnapshots() {
        heldSnapshot.value = null
    }

    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = flow {
        if (failingListeners > 0) {
            failingListeners--
            throw IllegalStateException("The listener failed")
        }
        var seen: Map<String, Map<String, Any?>>? = null  // what this listener last had from the server
        combine(documents, online, heldSnapshot) { all, isOnline, held -> Triple(all, isOnline, held) }.collect { (latest, isOnline, held) ->
            var all = held ?: latest
            if (isOnline && queuedOffline.isNotEmpty()) {
                // back online: the writes made offline go first, so this snapshot has them
                sendQueued()
                all = held ?: documents.value
            }
            if (isOnline) {
                // like the real query: live ones only (a document without the field isn't matched either)
                val owned = all.filterValues { fields -> fields[RemotePlaylists.OWNER_FIELD] == uid && fields[RemotePlaylists.DELETED_FIELD] == false }
                seen = owned
                emit(snapshot(owned, isFromCache = false))
            } else {
                // what's cached: nothing yet if it never reached the server
                emit(snapshot(seen.orEmpty(), isFromCache = true))
            }
        }
    }.distinctUntilChanged()

    private fun snapshot(owned: Map<String, Map<String, Any?>>, isFromCache: Boolean) =
        RemotePlaylistStore.Snapshot(owned.map { (id, fields) -> RemotePlaylistStore.Document(id, fields) }, isFromCache)

    override suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String = favoritesLock.withLock { favoritesIds.getOrPut(uid, newId) }

    override suspend fun mergeIfUnchanged(id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean {
        if (!online.value) throw TabsBackend.NoInternetException("Fake server: offline")
        if (unreachableWrites > 0) {
            unreachableWrites--
            throw TabsBackend.NoInternetException("Fake server: the connection dropped")
        }
        beforeNextWrite?.let { before ->
            beforeNextWrite = null
            before()
        }
        val carryOut: () -> Boolean = {
            if (refuseWrites) {
                refusedWrites++
                deny()
            }
            transaction(id, fields, unchanged)
        }
        if (!holdWrites) return carryOut()
        val answer = CompletableDeferred<Boolean>()
        hold(carryOut, answer)
        return answer.await()
    }

    @Synchronized
    private fun hold(carryOut: () -> Boolean, answer: CompletableDeferred<Boolean>) {
        held += carryOut to answer
    }

    @Synchronized
    private fun transaction(id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean {
        if (!unchanged(documents.value[id])) {
            conflicts++
            return false
        }
        write(id, fields)
        return true
    }

    /**
     * Writes made while offline, waiting to be sent, each with its answer
     */
    private val queuedOffline = mutableListOf<Pair<() -> Unit, CompletableDeferred<Unit>>>()

    /**
     * Carries out [write] on the server as a write Firestore queues offline: it waits until the device is back online, before listeners
     * hear from the server again, even if whoever made it stopped waiting. It can't be taken back.
     */
    private suspend fun sendWhenOnline(write: () -> Unit) {
        if (online.value) {
            sendQueued()
            write()
            return
        }
        val answer = CompletableDeferred<Unit>()
        queue(write, answer)
        answer.await()
    }

    @Synchronized
    private fun queue(write: () -> Unit, answer: CompletableDeferred<Unit>) {
        queuedOffline += write to answer
    }

    @Synchronized
    private fun takeQueued(): List<Pair<() -> Unit, CompletableDeferred<Unit>>> = queuedOffline.toList().also { queuedOffline.clear() }

    /**
     * Send the writes made while offline, now that the device is online
     */
    private fun sendQueued() {
        for ((write, answer) in takeQueued()) answer.completeWith(runCatching(write))
    }

    override suspend fun mergeAndWait(id: String, fields: Map<String, Any>) = sendWhenOnline {
        write(id, fields)
    }

    override suspend fun update(id: String, field: String, value: Any) = sendWhenOnline {
        if (refuseWrites) {
            refusedWrites++
            deny()
        }
        check(id in documents.value) { "No document $id to update" }
        write(id, mapOf(field to value), updateTime = false)
    }

    override suspend fun existsOnServer(id: String): Boolean {
        // a read from the server fails at once offline
        if (!online.value) throw TabsBackend.NoInternetException("Fake server: offline")
        return id in documents.value
    }

    /** How many of the next [read]s fail as if the connection dropped, which the listeners don't notice */
    @Volatile
    var unreachableReads: Int = 0

    override suspend fun read(id: String): Map<String, Any?>? {
        recordRead(id)
        if (unreachableReads > 0) {
            unreachableReads--
            throw TabsBackend.NoInternetException("Fake server: the connection dropped")
        }
        val fields = documents.value[id] ?: return null
        // the rules only let others read a playlist while it's shared with a link, or with them
        val notDeleted = fields["deleted"] != true
        val mayRead = fields[RemotePlaylists.OWNER_FIELD] == signedInUid ||
            (fields[RemotePlaylists.VISIBILITY_FIELD] == RemotePlaylists.LINK && notDeleted) ||
            SharingRules.isMember(fields, signedInUid)
        return if (mayRead) fields else null
    }

    override suspend fun readInvite(id: String, secret: String): SharingRules.Invite? {
        signedIn()
        return invites[id to secret]
    }

    @Synchronized
    override suspend fun createInvite(id: String, secret: String, invite: SharingRules.Invite) {
        // like firestore.rules: the owner, with Pro, of a private playlist that isn't deleted
        val uid = signedIn()
        val fields = documents.value[id] ?: deny()
        if (fields[RemotePlaylists.OWNER_FIELD] != uid || !isEntitled(uid)) deny()
        if (fields[RemotePlaylists.VISIBILITY_FIELD] == RemotePlaylists.LINK || fields["deleted"] == true) deny()
        if (!SharingRules.isSecret(secret) || invite.by != uid) deny()
        if (invite.expiresAtMs <= now() || invite.expiresAtMs > now() + SharingRules.INVITE_LIFETIME.inWholeMilliseconds) deny()
        invites[id to secret] = invite
    }

    override suspend fun join(id: String, uid: String, access: Map<String, Any>) = sendWhenOnline { joinNow(id, uid, access) }

    @Synchronized
    private fun joinNow(id: String, uid: String, access: Map<String, Any>) {
        // like firestore.rules: someone else with a live invite joins a private playlist that isn't deleted
        if (signedIn() != uid) deny()
        val fields = documents.value[id] ?: deny()
        val members = RemotePlaylists.membersOf(fields)
        if (fields[RemotePlaylists.OWNER_FIELD] == uid || uid in members || members.size >= SharingRules.MAX_MEMBERS) deny()
        if (fields[RemotePlaylists.VISIBILITY_FIELD] == RemotePlaylists.LINK || fields["deleted"] == true) deny()
        val name = access["name"] as? String ?: deny()
        if (access["uid"] != uid || name.isEmpty() || name.length > SharingRules.MAX_NAME_LENGTH || "playlist" in access) deny()
        val invite = invites[id to (access["invite"] as? String ?: deny())] ?: deny()
        if (invite.expiresAtMs <= now() || invite.by != access["invitedBy"]) deny()
        accessDocuments[id to uid] = access + ("joinedAt" to now())
        write(id, mapOf(SharingRules.MEMBERS_FIELD to members + uid), updateTime = false)
    }

    override suspend fun removeMember(id: String, uid: String) = sendWhenOnline { removeMemberNow(id, uid) }

    @Synchronized
    private fun removeMemberNow(id: String, uid: String) {
        // like firestore.rules: the owner removes anyone, and a member themselves
        val me = signedIn()
        val fields = documents.value[id] ?: deny()
        if (fields[RemotePlaylists.OWNER_FIELD] != me && uid != me) deny()
        accessDocuments.remove(id to uid)
        write(id, mapOf(SharingRules.MEMBERS_FIELD to RemotePlaylists.membersOf(fields) - uid), updateTime = false)
    }

    override suspend fun hasLiveInvites(id: String, nowMs: Long): Boolean {
        // like firestore.rules: only the owner lists them
        if (documents.value[id]?.get(RemotePlaylists.OWNER_FIELD) != signedIn()) deny()
        return invites.any { (key, invite) -> key.first == id && invite.expiresAtMs > nowMs }
    }

    override suspend fun cancelLiveInvites(id: String, nowMs: Long) = sendWhenOnline { cancelLiveInvitesNow(id, nowMs) }

    @Synchronized
    private fun cancelLiveInvitesNow(id: String, nowMs: Long) {
        // like firestore.rules: only the owner deletes them
        if (documents.value[id]?.get(RemotePlaylists.OWNER_FIELD) != signedIn()) deny()
        invites.keys.removeAll { key -> key.first == id && invites.getValue(key).expiresAtMs > nowMs }
    }

    override suspend fun readAccess(id: String): List<SharingRules.Access> {
        if (documents.value[id]?.get(RemotePlaylists.OWNER_FIELD) != signedIn()) deny()
        return accessDocuments.filterKeys { (playlistId, _) -> playlistId == id }.map { (key, fields) -> SharingRules.parseAccess(key.second, fields) }
    }

    override suspend fun readAccess(id: String, uid: String): SharingRules.Access? {
        val me = signedIn()
        if (me != uid && documents.value[id]?.get(RemotePlaylists.OWNER_FIELD) != me) deny()
        return accessDocuments[id to uid]?.let { SharingRules.parseAccess(uid, it) }
    }

    //#endregion

    //#region sharing with people

    /**
     * Whether the user with this uid has Pro, which creating invites needs. Set by [TestApp] from
     * its account server.
     */
    var isEntitled: (uid: String) -> Boolean = { true }

    /**
     * The server's time in epoch milliseconds, which invites expire by. Set by [TestApp] to its clock.
     */
    var now: () -> Long = { serverTime }

    private val invites = mutableMapOf<Pair<String, String>, SharingRules.Invite>()  // (playlist ID, secret) to invite
    private val accessDocuments = mutableMapOf<Pair<String, String>, Map<String, Any?>>()  // (playlist ID, uid) to how they joined

    /**
     * The people the playlist [id] is shared with, or an empty list if there's no such playlist
     */
    fun membersOf(id: String): List<String> = documents.value[id]?.let(RemotePlaylists::membersOf).orEmpty()

    /**
     * Whether the playlist [id] exists and isn't deleted, for the tab rules' check of a playlist
     * that shares a tab
     */
    fun isLive(id: String): Boolean = documents.value[id]?.let { it["deleted"] != true } == true

    private fun signedIn(): String = signedInUid ?: deny()

    private fun deny(): Nothing = throw AccessDeniedException("Fake server: permission-denied")

    //#endregion

    private fun ownedBy(uid: String) = documents.value.filterValues { fields -> fields[RemotePlaylists.OWNER_FIELD] == uid }

    @Synchronized
    private fun write(id: String, fields: Map<String, Any?>, updateTime: Boolean = true) {
        val time = if (updateTime) mapOf(RemotePlaylists.UPDATED_AT_FIELD to ++serverTime) else emptyMap()
        documents.value += id to (documents.value[id].orEmpty() + fields + time)
    }
}
