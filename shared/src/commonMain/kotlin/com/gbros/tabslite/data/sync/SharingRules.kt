package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.TABSLITE_ORIGIN
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.utilities.secureRandomBytes
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Joining writes an `access/{uid}` document and adds the joiner to `readers` or `members` in one batch, since
 * the Firestore rules check the two together. The web app has the same logic in `web/src/model/sharing.ts`; keep them in step.
 */
object SharingRules {
    /** The Firestore rules' `maxInviteLifetime()` and the web's `INVITE_LIFETIME_MS` have the same value; change all three together. */
    val INVITE_LIFETIME: Duration = 7.days

    /** So a device clock running a little fast doesn't put the expiry past what the rules allow */
    private val EXPIRY_MARGIN: Duration = 5.minutes

    /** The most people a private tab can be shared with, counting its author */
    const val MAX_READERS = 50

    /** The most people a playlist can be shared with, as the rules allow */
    const val MAX_MEMBERS = 50

    /** The most playlists a private tab can be shared through, as the rules allow */
    const val MAX_SHARED_VIA = 20

    /** The longest name someone can show the owner when they join, as the rules allow */
    const val MAX_NAME_LENGTH = 100

    /** The field of `tabs/{id}` that lists who can read a private tab */
    const val READERS_FIELD = "readers"
    /** The field of `playlists/{id}` that lists who a playlist is shared with */
    const val MEMBERS_FIELD = "members"
    /** The field of `tabs/{id}` that lists the playlists a private tab is shared through */
    const val SHARED_VIA_FIELD = "shared_via"

    /** The subcollection of a tab or playlist holding its invites */
    const val INVITES_COLLECTION = "invites"
    /** The subcollection of a tab or playlist recording how each person got in */
    const val ACCESS_COLLECTION = "access"


    /** How many random bytes an invite secret has */
    private const val SECRET_BYTES = 32
    /** The shape of an invite secret: 32 bytes as base64url without padding */
    private val SECRET_PATTERN = Regex("[A-Za-z0-9_-]{43}")
    /** A tab or playlist link with a query, on any origin: groups are the path's first part, the ID and the query */
    private val LINK_PATTERN = Regex("^[a-z]+://[^/?#]+/(tab|playlist)/([^/?#]+)/?\\?([^#]*)(#.*)?$")
    /** Runs of whitespace, which names have collapsed to one space */
    private val WHITESPACE = Regex("\\s+")

    /** [path] is the first part of its link's path */
    enum class Target(val path: String) {
        Tab("tab"),
        Playlist("playlist"),
    }

    /** A new invite secret: [bytes] (by default 32 random ones) as base64url without padding */
    fun newSecret(bytes: ByteArray = secureRandomBytes(SECRET_BYTES)): String =
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)

    /** Whether [text] has the shape of an invite secret */
    fun isSecret(text: String): Boolean = SECRET_PATTERN.matches(text)

    /**
     * Null if [invite] isn't an invite secret, or in an edition without accounts, where nobody can join,
     * so the link opens like one without an invite
     */
    fun inviteToJoin(invite: String?, accountsAvailable: Boolean): String? = invite?.takeIf { accountsAvailable && isSecret(it) }

    /** Epoch milliseconds */
    fun inviteExpiry(nowMs: Long): Long = nowMs + INVITE_LIFETIME.inWholeMilliseconds - EXPIRY_MARGIN.inWholeMilliseconds

    /** The link that opens [target] [id] with the invite [secret] */
    fun inviteLink(target: Target, id: String, secret: String): String = "$TABSLITE_ORIGIN/${target.path}/${encode(id)}?invite=${encode(secret)}"

    /** The invite in a tab or playlist link */
    data class InviteLink(val target: Target, val id: String, val secret: String)

    /** Null if it isn't one. Any origin, so local builds work too. */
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

    /** [by] is the uid of whoever made it; [expiresAtMs] is epoch milliseconds */
    data class Invite(val by: String, val expiresAtMs: Long)

    /** The invite made by [by] at [nowMs] (epoch milliseconds) */
    fun newInvite(by: String, nowMs: Long): Invite = Invite(by, inviteExpiry(nowMs))

    /** Expects `expiresAt` in epoch milliseconds */
    fun parseInvite(fields: Map<String, Any?>?): Invite? {
        val expiresAt = (fields?.get("expiresAt") as? Number)?.toLong() ?: return null
        val by = fields["by"] as? String ?: return null
        return Invite(by, expiresAt)
    }

    /** Whether an invite can still be used to join */
    sealed interface InviteCheck {
        /** The invite works; [by] is the uid of whoever made it */
        data class Live(val by: String) : InviteCheck
        /** The invite has expired */
        data object Expired : InviteCheck
        /** There's no such invite */
        data object Missing : InviteCheck
    }

    /** Whether [invite] (null if there's no such invite) can still be used to join at [nowMs] */
    fun checkInvite(invite: Invite?, nowMs: Long): InviteCheck = when {
        invite == null -> InviteCheck.Missing
        invite.expiresAtMs > nowMs -> InviteCheck.Live(invite.by)
        else -> InviteCheck.Expired
    }

    /** [name] tidied: trimmed, with single spaces, at most [MAX_NAME_LENGTH] characters */
    fun normalizeName(name: String): String = name.trim().replace(WHITESPACE, " ").take(MAX_NAME_LENGTH).trim()

    /** Whether [name] can be used to join: it isn't blank */
    fun isValidName(name: String): Boolean = normalizeName(name).isNotEmpty()

    /** The name to suggest when joining: the account's display name, tidied, or empty if it has none */
    fun suggestedName(displayName: String?): String = normalizeName(displayName.orEmpty())

    /** [Playlist] is only for a tab, through the playlist that shares it */
    sealed interface Via {
        /** Joining with the invite [secret], made by [invitedBy] */
        data class Invite(val secret: String, val invitedBy: String) : Via
        /** Joining a tab through the shared playlist [playlistId] */
        data class Playlist(val playlistId: String) : Via
    }

    /** Without `joinedAt`, which is the server's time */
    fun accessDocument(uid: String, name: String, via: Via): Map<String, Any> = mapOf("uid" to uid, "name" to normalizeName(name)) + when (via) {
        is Via.Invite -> mapOf("invite" to via.secret, "invitedBy" to via.invitedBy)
        is Via.Playlist -> mapOf("playlist" to via.playlistId)
    }

    /** [joinedAtMs] is 0 if unknown; [playlist] is the one a tab was shared through, if it was */
    data class Access(val uid: String, val name: String, val joinedAtMs: Long, val playlist: String?)

    /** Expects `joinedAt` in epoch milliseconds */
    fun parseAccess(id: String, fields: Map<String, Any?>): Access = Access(
        uid = fields["uid"] as? String ?: id,
        name = fields["name"] as? String ?: "",
        joinedAtMs = (fields["joinedAt"] as? Number)?.toLong() ?: 0L,
        playlist = fields["playlist"] as? String,
    )

    /**
     * Everyone in [uids] except the owner. People without an access document (it was deleted) are
     * listed without a name, last. Sorted by name, then when they joined.
     */
    fun peopleWithAccess(uids: List<String>, access: List<Access>, ownerUid: String): List<Access> {
        val byUid = access.associateBy { it.uid }
        return uids.distinct()
            .filter { it != ownerUid }
            .map { uid -> byUid[uid] ?: Access(uid, "", 0L, null) }
            .sortedWith(compareBy<Access>({ it.name.isEmpty() }, { it.name.lowercase() }, { it.joinedAtMs }))
    }

    /** If so, removing them from the playlist also removes them from the tab */
    fun cameThroughPlaylist(access: Access?, playlistId: String): Boolean = access?.playlist == playlistId

    /** They need [playlistId] added to their `shared_via` so members can join them */
    fun tabsToShareVia(tabs: List<Tab>, playlistId: String, owner: String): List<String> = tabs
        .filter { it.isPrivate && it.isWrittenBy(owner) && playlistId !in it.sharedVia && it.sharedVia.size < MAX_SHARED_VIA }
        .map { it.tabId }
        .distinct()

    /** Tabs that didn't load are private tabs the member can't read yet (or tabs that are gone) */
    fun tabsToJoin(tabIds: List<String>, loaded: Set<String>, alreadyTried: Set<String> = emptySet()): List<String> =
        tabIds.distinct().filter { it !in loaded && it !in alreadyTried }

    /** The uids in a `members` or `readers` field value; empty if it isn't a list */
    fun uidsOf(value: Any?): List<String> = (value as? List<*>).orEmpty().filterIsInstance<String>()

    /** Whether a playlist document's `members` isn't empty */
    fun hasMembers(fields: Map<String, Any?>?): Boolean = uidsOf(fields?.get(MEMBERS_FIELD)).isNotEmpty()

    /** False for a deleted playlist */
    fun isMember(fields: Map<String, Any?>?, uid: String?): Boolean =
        uid != null && fields != null && !RemotePlaylists.isDeleted(fields) && uid in uidsOf(fields[MEMBERS_FIELD])

    /** Also if this device made an invite to it that may still be used ([invitedUntilMs], epoch milliseconds) */
    fun isSharedWithPeople(fields: Map<String, Any?>?, invitedUntilMs: Long?, nowMs: Long): Boolean {
        if (fields == null || RemotePlaylists.isDeleted(fields) || fields[RemotePlaylists.VISIBILITY_FIELD] == RemotePlaylists.LINK) return false
        return hasMembers(fields) || (invitedUntilMs ?: 0L) > nowMs
    }

    /** [text] percent-encoded as UTF-8, leaving only ASCII letters, digits and `-_.~` as they are */
    private fun encode(text: String): String = buildString {
        for (byte in text.encodeToByteArray()) {
            val c = byte.toInt().toChar()
            if (c.isLetterOrDigit() && c.code < 128 || c in "-_.~") append(c) else append('%').append((byte.toInt() and 0xff).toString(16).uppercase().padStart(2, '0'))
        }
    }

    /** [text] with its percent-escapes decoded as UTF-8; a `%` that doesn't start an escape stays as it is */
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
