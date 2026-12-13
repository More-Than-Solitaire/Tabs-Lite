package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.TABSLITE_ORIGIN
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.secureRandomBytes
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Sharing private tabs, and private playlists, with specific people through invite links. Pure
 * logic, unit tested directly; [com.gbros.tabslite.data.TabRepository] and [PlaylistSharing] do the
 * reads and writes. The web app has the same logic in `web/src/model/sharing.ts`, so keep the two
 * in step.
 *
 * - A private tab (`status: private`) is readable by the uids in its `readers`, always including
 *   its author.
 * - A private playlist with `members` is shared with those people.
 * - An invite is a random secret in a link, and the ID of an `invites/{secret}` document under the
 *   tab or playlist, holding who made it (`by`) and when it expires (`expiresAt`). Joining reads it
 *   (to show "expired" and to learn `by`), then in one batch writes an `access/{uid}` document
 *   naming the invite (or, for a tab, the playlist it was shared through) and adds the joiner to
 *   `readers` or `members`; the Firestore rules check the two together.
 */
object SharingRules {
    /**
     * How long an invite link works. The Firestore rules' `maxInviteLifetime()` and the web's
     * `INVITE_LIFETIME_MS` have the same value; change all three together.
     */
    val INVITE_LIFETIME: Duration = 7.days

    /**
     * How much earlier than the full lifetime invites expire, so a device clock running a little
     * fast doesn't put the expiry past what the rules allow
     */
    private val EXPIRY_MARGIN: Duration = 5.minutes

    /** The most people a private tab can be shared with, counting its author */
    const val MAX_READERS = 50

    /** The most people a playlist can be shared with */
    const val MAX_MEMBERS = 50

    /** The most playlists a private tab can be shared through */
    const val MAX_SHARED_VIA = 20

    /** The longest name someone can show the owner when they join */
    const val MAX_NAME_LENGTH = 100

    /** The fields of `tabs/{id}` and `playlists/{id}` that list who it's shared with */
    const val READERS_FIELD = "readers"
    const val MEMBERS_FIELD = "members"
    const val SHARED_VIA_FIELD = "shared_via"

    /** The subcollections of a tab or playlist holding its invites and how each person got in */
    const val INVITES_COLLECTION = "invites"
    const val ACCESS_COLLECTION = "access"


    private const val SECRET_BYTES = 32
    private val SECRET_PATTERN = Regex("[A-Za-z0-9_-]{43}")
    private val LINK_PATTERN = Regex("^[a-z]+://[^/?#]+/(tab|playlist)/([^/?#]+)/?\\?([^#]*)(#.*)?$")
    private val WHITESPACE = Regex("\\s+")

    //#region invites

    /**
     * What an invite opens
     *
     * @property path The first part of its link's path
     */
    enum class Target(val path: String) {
        Tab("tab"),
        Playlist("playlist"),
    }

    /**
     * 32 random bytes, base64url without padding (43 characters)
     */
    fun newSecret(bytes: ByteArray = secureRandomBytes(SECRET_BYTES)): String =
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)

    /**
     * Whether [text] has the shape of an invite secret
     */
    fun isSecret(text: String): Boolean = SECRET_PATTERN.matches(text)

    /**
     * The invite secret a tab or playlist link opened with ([invite], its `?invite=`) that the app
     * should offer to join with, or null if there's none: not an invite secret, or an edition without
     * accounts, where nobody can join, so the link opens like one without an invite
     */
    fun inviteToJoin(invite: String?, accountsAvailable: Boolean): String? = invite?.takeIf { accountsAvailable && isSecret(it) }

    /**
     * When an invite made at [nowMs] expires (epoch milliseconds)
     */
    fun inviteExpiry(nowMs: Long): Long = nowMs + INVITE_LIFETIME.inWholeMilliseconds - EXPIRY_MARGIN.inWholeMilliseconds

    /**
     * The link that opens [target] [id] with the invite [secret]
     */
    fun inviteLink(target: Target, id: String, secret: String): String = "$TABSLITE_ORIGIN/${target.path}/${encode(id)}?invite=${encode(secret)}"

    /**
     * The invite in a tab or playlist link
     */
    data class InviteLink(val target: Target, val id: String, val secret: String)

    /**
     * The invite in a tab or playlist link, or null if it isn't one. Any origin, so local builds work too.
     */
    fun parseInviteLink(url: String): InviteLink? {
        val match = LINK_PATTERN.matchEntire(url) ?: return null
        val (path, id, query) = match.destructured
        val target = Target.entries.first { it.path == path }
        val secret = query.split('&')
            .map { it.split('=', limit = 2) }
            .firstOrNull { it.first() == "invite" }
            ?.getOrNull(1)
            ?.let(::decode)
            ?.takeIf(::isSecret)
            ?: return null
        return InviteLink(target, decode(id), secret)
    }

    /**
     * An `invites/{secret}` document
     *
     * @property by The uid of whoever made it
     * @property expiresAtMs When it stops working, in epoch milliseconds
     */
    data class Invite(val by: String, val expiresAtMs: Long)

    /**
     * The invite made by [by] at [nowMs]
     */
    fun newInvite(by: String, nowMs: Long): Invite = Invite(by, inviteExpiry(nowMs))

    /**
     * Reads an `invites/{secret}` document, with `expiresAt` in epoch milliseconds
     */
    fun parseInvite(fields: Map<String, Any?>?): Invite? {
        val expiresAt = (fields?.get("expiresAt") as? Number)?.toLong() ?: return null
        val by = fields["by"] as? String ?: return null
        return Invite(by, expiresAt)
    }

    /**
     * Whether an invite can still be used to join
     */
    sealed interface InviteCheck {
        data class Live(val by: String) : InviteCheck
        data object Expired : InviteCheck
        data object Missing : InviteCheck
    }

    /**
     * Whether an invite can still be used to join at [nowMs], from its document (or null if there isn't one)
     */
    fun checkInvite(invite: Invite?, nowMs: Long): InviteCheck = when {
        invite == null -> InviteCheck.Missing
        invite.expiresAtMs > nowMs -> InviteCheck.Live(invite.by)
        else -> InviteCheck.Expired
    }

    //#endregion

    //#region joining

    /**
     * The name someone joining shows the owner, tidied: trimmed, single spaces, at most [MAX_NAME_LENGTH]
     */
    fun normalizeName(name: String): String = name.trim().replace(WHITESPACE, " ").take(MAX_NAME_LENGTH).trim()

    /**
     * Whether [name] can be used to join
     */
    fun isValidName(name: String): Boolean = normalizeName(name).isNotEmpty()

    /**
     * The name to suggest when joining: the account's display name, if it has one
     */
    fun suggestedName(displayName: String?): String = normalizeName(displayName.orEmpty())

    /**
     * How someone joins: with an invite (its secret, and `by` from the invite's document), or for a
     * tab, through the playlist that shares it
     */
    sealed interface Via {
        data class Invite(val secret: String, val invitedBy: String) : Via
        data class Playlist(val playlistId: String) : Via
    }

    /**
     * The `access/{uid}` document for joining a tab or playlist, without `joinedAt` (the server's time)
     */
    fun accessDocument(uid: String, name: String, via: Via): Map<String, Any> = mapOf("uid" to uid, "name" to normalizeName(name)) + when (via) {
        is Via.Invite -> mapOf("invite" to via.secret, "invitedBy" to via.invitedBy)
        is Via.Playlist -> mapOf("playlist" to via.playlistId)
    }

    /**
     * How someone got access to a tab or playlist, read from its `access/{uid}` document
     *
     * @property joinedAtMs When they joined, in epoch milliseconds, or 0 if unknown
     * @property playlist The playlist a tab was shared through, if it was
     */
    data class Access(val uid: String, val name: String, val joinedAtMs: Long, val playlist: String?)

    /**
     * Reads the `access/{uid}` document with ID [id], with `joinedAt` in epoch milliseconds
     */
    fun parseAccess(id: String, fields: Map<String, Any?>): Access = Access(
        uid = fields["uid"] as? String ?: id,
        name = fields["name"] as? String ?: "",
        joinedAtMs = (fields["joinedAt"] as? Number)?.toLong() ?: 0L,
        playlist = fields["playlist"] as? String,
    )

    /**
     * The people with access, for the owner's list: everyone in [uids] except the owner, with the
     * name from their access document. People without one (it was deleted) are listed without a
     * name, last. Sorted by name, then when they joined.
     */
    fun peopleWithAccess(uids: List<String>, access: List<Access>, ownerUid: String): List<Access> {
        val byUid = access.associateBy { it.uid }
        return uids.distinct()
            .filter { it != ownerUid }
            .map { uid -> byUid[uid] ?: Access(uid, "", 0L, null) }
            .sortedWith(compareBy<Access>({ it.name.isEmpty() }, { it.name.lowercase() }, { it.joinedAtMs }))
    }

    /**
     * Whether an access document says someone got into a tab through [playlistId], so removing them
     * from the playlist also removes them from the tab
     */
    fun cameThroughPlaylist(access: Access?, playlistId: String): Boolean = access?.playlist == playlistId

    //#endregion

    //#region tabs and playlists

    /**
     * The tabs of a playlist shared with people that need [playlistId] added to their `shared_via`,
     * so members can join them: [owner]'s own private tabs that don't list it yet and have room
     */
    fun tabsToShareVia(tabs: List<Tab>, playlistId: String, owner: String): List<String> = tabs
        .filter { it.isPrivate && it.isWrittenBy(owner) && playlistId !in it.sharedVia && it.sharedVia.size < MAX_SHARED_VIA }
        .map { it.tabId }
        .distinct()

    /**
     * The playlist entries a member should try to join through the playlist: those whose tabs didn't
     * load, so they're private tabs the member can't read yet (or tabs that are gone)
     */
    fun tabsToJoin(tabIds: List<String>, loaded: Set<String>, alreadyTried: Set<String> = emptySet()): List<String> =
        tabIds.distinct().filter { it !in loaded && it !in alreadyTried }

    /**
     * The uids in a document's `members` or `readers`
     */
    fun uidsOf(value: Any?): List<String> = (value as? List<*>).orEmpty().filterIsInstance<String>()

    /**
     * Whether a playlist document is shared with specific people (`members` isn't empty)
     */
    fun hasMembers(fields: Map<String, Any?>?): Boolean = uidsOf(fields?.get(MEMBERS_FIELD)).isNotEmpty()

    /**
     * Whether [uid] is a member of a playlist document that isn't deleted
     */
    fun isMember(fields: Map<String, Any?>?, uid: String?): Boolean =
        uid != null && fields != null && !RemotePlaylists.isDeleted(fields) && uid in uidsOf(fields[MEMBERS_FIELD])

    /**
     * Whether tabs added to a playlist should be shared through it: it has members, or this device
     * made an invite to it that may still be used ([invitedUntilMs], epoch milliseconds)
     */
    fun isSharedWithPeople(fields: Map<String, Any?>?, invitedUntilMs: Long?, nowMs: Long): Boolean {
        if (fields == null || RemotePlaylists.isDeleted(fields) || fields[RemotePlaylists.VISIBILITY_FIELD] == RemotePlaylists.LINK) return false
        return hasMembers(fields) || (invitedUntilMs ?: 0L) > nowMs
    }

    //#endregion

    private fun encode(text: String): String = buildString {
        for (byte in text.encodeToByteArray()) {
            val c = byte.toInt().toChar()
            if (c.isLetterOrDigit() && c.code < 128 || c in "-_.~") append(c) else append('%').append((byte.toInt() and 0xff).toString(16).uppercase().padStart(2, '0'))
        }
    }

    private fun decode(text: String): String {
        if ('%' !in text) return text
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%' && i + 2 < text.length) {
                val value = text.substring(i + 1, i + 3).toIntOrNull(16)
                if (value != null) {
                    bytes.add(value.toByte())
                    i += 3
                    continue
                }
            }
            bytes.addAll(c.toString().encodeToByteArray().toList())
            i++
        }
        return bytes.toByteArray().decodeToString()
    }
}
