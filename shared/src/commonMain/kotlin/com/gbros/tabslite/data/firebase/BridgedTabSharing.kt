package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabSharingBackend

/** [TabSharingBackend] over [FirestoreBridge], for the full edition on Android and iOS */
internal class BridgedTabSharing(
    /** Where the tabs are */
    private val firestore: FirestoreBridge,
    /** The signed-in account's uid; throws [IllegalStateException] if nobody is signed in */
    private val signedInUid: () -> String,
) : TabSharingBackend {
    override suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite) {
        sharedTab(firestore, tabId).createInvite(secret, invite)
        AppLog.v(TAG, "Created an invite to tab $tabId")
    }

    override suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite? = sharedTab(firestore, tabId).readInvite(secret)

    override suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>) {
        sharedTab(firestore, tabId).join(uid, access)
        AppLog.v(TAG, "Joined tab $tabId")
    }

    override suspend fun removeTabReader(tabId: String, uid: String) {
        val isLeaving = uid == signedInUid()
        // the rules let a reader who leaves change only the readers, and need the author's changes to say when they made them
        sharedTab(firestore, tabId).removeMember(uid, alsoChange = if (isLeaving) emptyMap() else mapOf("updated_at" to FirestoreFieldValue.ServerTimestamp))
        AppLog.v(TAG, "Removed a reader from tab $tabId")
    }

    override suspend fun hasLiveTabInvites(tabId: String, nowMs: Long): Boolean = sharedTab(firestore, tabId).hasLiveInvites(nowMs)

    override suspend fun cancelTabInvites(tabId: String, nowMs: Long) {
        sharedTab(firestore, tabId).cancelLiveInvites(nowMs)
        AppLog.v(TAG, "Cancelled the invites to tab $tabId")
    }

    override suspend fun cancelTabInvitesBy(tabId: String, uid: String) = sharedTab(firestore, tabId).cancelInvitesBy(uid)

    override suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access> = sharedTab(firestore, tabId).readAccess()

    override suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access? = sharedTab(firestore, tabId).readAccess(uid)

    override suspend fun shareTabVia(tabId: String, playlistId: String) {
        signedInUid()
        firestoreCall {
            firestore.update(
                "${BridgedTabsBackend.TABS}/$tabId",
                mapOf(
                    SharingRules.SHARED_VIA_FIELD to FirestoreFieldValue.ArrayUnion(listOf(playlistId)),
                    "updated_at" to FirestoreFieldValue.ServerTimestamp,
                ),
            )
        }
        AppLog.v(TAG, "Shared tab $tabId through playlist $playlistId")
    }

    companion object {
        /** The tab [tabId] in [firestore], for sharing it with people */
        fun sharedTab(firestore: FirestoreBridge, tabId: String) =
            SharedDocument(firestore, "${BridgedTabsBackend.TABS}/$tabId", SharingRules.READERS_FIELD, SharingRules.MAX_READERS)
    }
}
