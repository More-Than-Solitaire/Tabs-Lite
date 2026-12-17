package com.gbros.tabslite.testing

import kotlin.concurrent.Volatile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.utilities.AccessDeniedException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * An in-memory stand-in for the server's synced and shared playlists (`playlists/{id}` and
 * `users/{uid}`). Like [FakeTabsBackend] it behaves like the real server rather than recording
 * calls, so tests can check what the account's other devices (or the website) would see with
 * [playlistTitles], and change things from elsewhere with [createOnAnotherDevice] and
 * [shareFromAnotherAccount].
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

    private fun idOf(uid: String, title: String): String =
        ownedBy(uid).entries.single { (_, fields) -> fields["title"] == title && fields["deleted"] != true }.key

    /**
     * Whether the server refuses this device's playlist writes, as it does when Pro has ended on
     * the server before the app noticed. Like Firestore, a refused write is shown in the device's
     * snapshots at once, as if it had been saved, until the server answers
     * ([answerRefusedWrites]): then its `onRejected` is called and it's rolled back.
     */
    @Volatile
    var refuseWrites: Boolean = false

    /**
     * Refused writes the server hasn't answered yet: each one's `onRejected` and its rollback
     */
    private val unanswered = mutableListOf<Pair<() -> Unit, () -> Unit>>()

    /**
     * The server answers the writes it refused ([refuseWrites]): each one's `onRejected` is called,
     * then the writes are rolled back, latest first
     */
    fun answerRefusedWrites() {
        val answers = takeUnanswered()
        for ((reject, _) in answers) reject()
        for ((_, rollBack) in answers.asReversed()) rollBack()
    }

    /**
     * The server answers the writes it refused while the app is closed: they're rolled back, but
     * nothing is left to be told ([merge]'s `onRejected`)
     */
    fun answerRefusedWritesWhileClosed() {
        for ((_, rollBack) in takeUnanswered().asReversed()) rollBack()
    }

    @Synchronized
    private fun takeUnanswered(): List<Pair<() -> Unit, () -> Unit>> = unanswered.toList().also { unanswered.clear() }

    //#endregion

    //#region RemotePlaylistStore

    /**
     * How many of the next [observeOwned] listeners fail as soon as they start, as when Firestore's
     * listener reports an error
     */
    @Volatile
    var failingListeners: Int = 0

    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = documents
        .onStart {
            if (failingListeners > 0) {
                failingListeners--
                throw IllegalStateException("The listener failed")
            }
        }
        .map { all -> all.filterValues { fields -> fields[RemotePlaylists.OWNER_FIELD] == uid } }
        .distinctUntilChanged()
        .map { owned -> RemotePlaylistStore.Snapshot(owned.map { (id, fields) -> RemotePlaylistStore.Document(id, fields) }, isFromCache = false) }

    override suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String = favoritesLock.withLock { favoritesIds.getOrPut(uid, newId) }

    @Synchronized
    override fun merge(id: String, fields: Map<String, Any>, onAccepted: () -> Unit, onRejected: (Exception) -> Unit) {
        if (!refuseWrites) {
            write(id, fields)
            return onAccepted()
        }
        val before = documents.value[id]
        write(id, fields)
        val rollBack = { documents.value = if (before == null) documents.value - id else documents.value + (id to before) }
        unanswered += Pair({ onRejected(AccessDeniedException("Fake server: permission-denied")) }, rollBack)
    }

    override suspend fun mergeAndWait(id: String, fields: Map<String, Any>) = write(id, fields)

    override suspend fun update(id: String, field: String, value: Any) {
        check(id in documents.value) { "No document $id to update" }
        write(id, mapOf(field to value), updateTime = false)
    }

    override suspend fun existsOnServer(id: String): Boolean = id in documents.value

    override suspend fun read(id: String): Map<String, Any?>? {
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

    @Synchronized
    override suspend fun join(id: String, uid: String, access: Map<String, Any>) {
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

    @Synchronized
    override suspend fun removeMember(id: String, uid: String) {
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

    @Synchronized
    override suspend fun cancelLiveInvites(id: String, nowMs: Long) {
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
