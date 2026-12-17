package com.gbros.tabslite.data.proxy

import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.AccountsUnavailableException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * [RemotePlaylistStore] for the FOSS edition, which has no accounts: it can only read playlists
 * shared with a link, through tabslite.com's read-only API ([TabsLiteApi]). Nobody owns any
 * playlists here, and anything that writes or needs an account throws [AccountsUnavailableException].
 */
class ProxyRemotePlaylistStore internal constructor(private val api: TabsLiteApi) : RemotePlaylistStore {
    constructor() : this(TabsLiteApi())

    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = flowOf(RemotePlaylistStore.Snapshot(emptyList(), isFromCache = false))

    override suspend fun existsOnServer(id: String): Boolean = false

    /**
     * The playlist [id] if it's shared with a link (the API leaves out its owner and members), or
     * null if there's no such playlist or it isn't
     */
    override suspend fun read(id: String): Map<String, Any?>? = api.playlist(id)

    override suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String = throw AccountsUnavailableException()

    override suspend fun mergeIfUnchanged(id: String, fields: Map<String, Any>, unchanged: (current: Map<String, Any?>?) -> Boolean): Boolean =
        throw AccountsUnavailableException()

    override suspend fun mergeAndWait(id: String, fields: Map<String, Any>): Unit = throw AccountsUnavailableException()

    override suspend fun update(id: String, field: String, value: Any): Unit = throw AccountsUnavailableException()

    override suspend fun readInvite(id: String, secret: String): SharingRules.Invite? = throw AccountsUnavailableException()

    override suspend fun createInvite(id: String, secret: String, invite: SharingRules.Invite): Unit = throw AccountsUnavailableException()

    override suspend fun join(id: String, uid: String, access: Map<String, Any>): Unit = throw AccountsUnavailableException()

    override suspend fun removeMember(id: String, uid: String): Unit = throw AccountsUnavailableException()

    override suspend fun hasLiveInvites(id: String, nowMs: Long): Boolean = throw AccountsUnavailableException()

    override suspend fun cancelLiveInvites(id: String, nowMs: Long): Unit = throw AccountsUnavailableException()

    override suspend fun readAccess(id: String): List<SharingRules.Access> = throw AccountsUnavailableException()

    override suspend fun readAccess(id: String, uid: String): SharingRules.Access? = throw AccountsUnavailableException()
}
