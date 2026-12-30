package com.gbros.tabslite.testing

import com.gbros.tabslite.data.sync.PlaylistSync
import com.gbros.tabslite.data.sync.RemotePlaylists
import com.gbros.tabslite.data.sync.RemoteTags
import com.gbros.tabslite.data.tag.TagColor

/** An in-memory stand-in for the accounts' tags on the server, so tests see what the user's other devices do */
class FakeRemoteTagStore : FakeRemoteItemStore() {
    /** The IDs of the tabs with each of [uid]'s tags, by the tag's name */
    fun tags(uid: String): Map<String, Set<String>> = live(uid).entries.associate { (id, fields) ->
        val content = RemoteTags.parse(id, fields).content
        content.title to content.entries.mapTo(mutableSetOf()) { it.tabId }
    }

    /** The color of each of [uid]'s tags, by the tag's name */
    fun colors(uid: String): Map<String, String> = live(uid).values.associate { it["name"] as String to it["color"] as String }

    /** The IDs of [uid]'s tags that aren't deleted */
    fun ids(uid: String): Set<String> = live(uid).keys

    /** Another of [uid]'s devices saves a tag called [name] with the color [color] on the songs [tabIds]; the [id] is new unless given */
    fun saveOnAnotherDevice(uid: String, name: String, tabIds: List<String>, id: String = idOf(uid, name) ?: RemotePlaylists.newId(), color: String = TagColor.Red.hex) {
        val entries = tabIds.map { PlaylistSync.Entry(it, transpose = 0, dateAdded = 0) }
        write(uid, id, RemoteTags.document(dateCreated = 0, RemoteTags.contentOf(name, color, entries)))
    }

    /** Another of [uid]'s devices deletes its tag called [name] */
    fun deleteOnAnotherDevice(uid: String, name: String) = write(uid, idOf(uid, name)!!, RemoteTags.tombstone())

    /** The ID of [uid]'s tag called [name], or null if there's none */
    private fun idOf(uid: String, name: String): String? = live(uid).entries.firstOrNull { it.value["name"] == name }?.key

    override fun checkRules(fields: Map<String, Any?>) {
        check((fields["name"] as String).length in 1..100) { "The rules refuse the name" }
        check(fields["color"].let { it == null || it == TagColor.parse(it as String) }) { "The rules refuse the color" }
    }
}
