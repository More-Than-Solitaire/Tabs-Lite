package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.sync.SharingRules

/**
 * A tab or playlist shared with specific people. Its requests throw [com.gbros.tabslite.utilities.AccessDeniedException] if the
 * rules refuse them, and [com.gbros.tabslite.utilities.TabsBackend.NoInternetException] offline.
 */
internal class SharedDocument(
    /** Where the document is stored */
    private val firestore: FirestoreBridge,
    /** The document's path; its invites and access records are collections under it */
    private val path: String,
    /** The document's field with the uids of the people it's shared with */
    private val membersField: String,
    /** The most people it can be shared with, so the most access records there are */
    private val maxMembers: Int,
) {
    /** The path of the collection of invites */
    private val invites = "$path/${SharingRules.INVITES_COLLECTION}"

    /** The path of the collection of access records, each named by the uid of who joined */
    private val access = "$path/${SharingRules.ACCESS_COLLECTION}"

    /** Stores [invite], which whoever has [secret] can join with */
    suspend fun createInvite(secret: String, invite: SharingRules.Invite) = firestoreCall {
        firestore.set("$invites/$secret", mapOf("by" to invite.by, "expiresAt" to FirestoreFieldValue.Timestamp(invite.expiresAtMs)))
    }

    /** The invite with [secret], expired or not, or null if there's none */
    suspend fun readInvite(secret: String): SharingRules.Invite? = firestoreCall {
        SharingRules.parseInvite(firestore.get("$invites/$secret", serverOnly = true)?.fields)
    }

    /** Whether any invite hasn't expired by [nowMs], in epoch milliseconds */
    suspend fun hasLiveInvites(nowMs: Long): Boolean = firestoreCall {
        firestore.get(FirestoreQuery(invites, expiringAfter(nowMs), limit = 1), serverOnly = true).documents.isNotEmpty()
    }

    /** Deletes the invites that haven't expired by [nowMs], in epoch milliseconds; people who joined stay */
    suspend fun cancelLiveInvites(nowMs: Long) = deleteInvites(expiringAfter(nowMs))

    /** Deletes the invites [uid] made, expired or not */
    suspend fun cancelInvitesBy(uid: String) = deleteInvites(FirestoreFilter.EqualTo("by", uid))

    /** Adds [uid] to the members, with [record] and the time as how they joined */
    suspend fun join(uid: String, record: Map<String, Any>) = firestoreCall {
        firestore.batch(
            FirestoreWrite.Set("$access/$uid", record + ("joinedAt" to FirestoreFieldValue.ServerTimestamp), merge = false),
            FirestoreWrite.Update(path, mapOf(membersField to FirestoreFieldValue.ArrayUnion(listOf(uid)))),
        )
    }

    /** Takes [uid] off the members and forgets how they joined, writing [alsoChange] to the document in the same update */
    suspend fun removeMember(uid: String, alsoChange: Map<String, Any?> = emptyMap()) = firestoreCall {
        firestore.batch(
            FirestoreWrite.Update(path, mapOf(membersField to FirestoreFieldValue.ArrayRemove(listOf(uid))) + alsoChange),
            FirestoreWrite.Delete("$access/$uid"),
        )
    }

    /** How everyone who has access joined */
    suspend fun readAccess(): List<SharingRules.Access> = firestoreCall {
        firestore.get(allAccess(), serverOnly = true).documents.map { SharingRules.parseAccess(it.id, it.fields) }
    }

    /** How [uid] joined, or null if there's no record of it */
    suspend fun readAccess(uid: String): SharingRules.Access? = firestoreCall {
        firestore.get("$access/$uid", serverOnly = true)?.let { SharingRules.parseAccess(uid, it.fields) }
    }

    /** Deletes every access record and invite. The rules for these need the document to exist, so call this before deleting it. */
    suspend fun deleteAccessAndInvites() {
        firestoreCall { deleteAll(allAccess()) }
        deleteInvites(expiringAfter(0))
    }

    /** Every access record: the rules make each have a `joinedAt` time, so the filter leaves none out */
    private fun allAccess() = FirestoreQuery(access, FirestoreFilter.GreaterThan("joinedAt", FirestoreFieldValue.Timestamp(0)), limit = maxMembers)

    /** Invites that expire after [timeMs], in epoch milliseconds: all of them for 0, as the rules make each have an `expiresAt` time */
    private fun expiringAfter(timeMs: Long): FirestoreFilter = FirestoreFilter.GreaterThan("expiresAt", FirestoreFieldValue.Timestamp(timeMs))

    /** Deletes every invite that matches [filter] */
    private suspend fun deleteInvites(filter: FirestoreFilter) = firestoreCall { deleteAll(FirestoreQuery(invites, filter, limit = INVITES_PER_QUERY)) }

    /** Deletes everything that matches [query], a page of its limit at a time */
    private suspend fun deleteAll(query: FirestoreQuery) {
        do {
            val found = firestore.get(query, serverOnly = true).documents
            for (chunk in found.chunked(DELETE_BATCH_SIZE)) {
                firestore.batch(*chunk.map { FirestoreWrite.Delete("${query.collectionPath}/${it.id}") }.toTypedArray())
            }
        } while (found.size >= query.limit)
    }

    private companion object {
        /** How many documents one batch deletes: firestore.rules reads the tab or playlist for each, and limits those reads */
        const val DELETE_BATCH_SIZE = 10

        /** As the website's `cancelInvites` */
        const val INVITES_PER_QUERY = 100
    }
}
