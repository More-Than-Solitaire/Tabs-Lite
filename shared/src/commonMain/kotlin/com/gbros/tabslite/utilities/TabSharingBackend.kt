package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.sync.SharingRules

/** Shares private tabs with specific people, who join with an invite or through a shared playlist. As [TabsBackend], it only fetches or sends. */
interface TabSharingBackend {
    /** @throws AccessDeniedException if the server refuses */
    suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite)

    /** The invite [secret] to the tab [tabId], or null if there's no such invite */
    suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite?

    /** @throws AccessDeniedException if the server refuses */
    suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>)

    /** @throws AccessDeniedException if the server refuses */
    suspend fun removeTabReader(tabId: String, uid: String)

    /** @throws AccessDeniedException if the server refuses */
    suspend fun hasLiveTabInvites(tabId: String, nowMs: Long): Boolean

    /** People who joined stay. Throws [AccessDeniedException] if the server refuses. */
    suspend fun cancelTabInvites(tabId: String, nowMs: Long)

    /**
     * So [uid] can't use one to come back once they're removed. Throws [AccessDeniedException] if
     * the server refuses.
     */
    suspend fun cancelTabInvitesBy(tabId: String, uid: String)

    /** @throws AccessDeniedException if the server refuses */
    suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access>

    /** How [uid] joined the tab [tabId], or null if there's no record of it */
    suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access?

    /**
     * So the playlist's members can join the tab. Throws [AccessDeniedException] if the server
     * refuses.
     */
    suspend fun shareTabVia(tabId: String, playlistId: String)
}
