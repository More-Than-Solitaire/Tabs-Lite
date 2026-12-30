package com.gbros.tabslite.testing

import com.gbros.tabslite.data.search.SavedSearch
import com.gbros.tabslite.data.sync.RemoteSavedSearches

/** An in-memory stand-in for the accounts' saved searches on the server, so tests see what the user's other devices do */
class FakeRemoteSavedSearchStore : FakeRemoteItemStore() {
    /** The [uid]'s saved searches that aren't deleted, by ID */
    fun searches(uid: String): Map<String, SavedSearch> = live(uid).mapValues { (id, fields) ->
        RemoteSavedSearches.apply(RemoteSavedSearches.parse(id, fields).content, SavedSearch(syncId = id, name = null, dateCreated = 0))
    }

    /** Another of [uid]'s devices saves [search], replacing any with its sync ID */
    fun saveOnAnotherDevice(uid: String, search: SavedSearch) =
        write(uid, search.syncId, RemoteSavedSearches.document(search.dateCreated, RemoteSavedSearches.contentOf(search)))

    /** Another of [uid]'s devices deletes the saved search [id] */
    fun deleteOnAnotherDevice(uid: String, id: String) = write(uid, id, RemoteSavedSearches.tombstone())

    override fun checkRules(fields: Map<String, Any?>) {
        check((fields["name"] as String).length <= SavedSearch.MAX_NAME_LENGTH) { "The rules refuse the name" }
        check((fields["query"] as String).length <= SavedSearch.MAX_QUERY_LENGTH) { "The rules refuse the query" }
        check(fields["recent"] in listOf("", "opened", "played")) { "The rules refuse ${fields["recent"]}" }
    }
}
