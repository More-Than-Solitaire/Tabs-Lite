package com.gbros.tabslite.data.sync

import com.gbros.tabslite.data.sync.SharingRules.Access
import com.gbros.tabslite.data.sync.SharingRules.InviteCheck
import com.gbros.tabslite.data.sync.SharingRules.Target
import com.gbros.tabslite.data.tab.Tab
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ported from `web/test/sharing.test.ts`; keep the two in step
 */
class SharingRulesTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_800_000_000_000L

    //#region invite secrets

    @Test
    fun aSecretIs32BytesAsUnpaddedBase64Url() {
        val bytes = ByteArray(32) { i -> ((i * 37 + 251) % 256).toByte() }
        val secret = SharingRules.newSecret(bytes)
        assertEquals(43, secret.length)
        assertFalse(secret.any { it in "+/=" })
        assertTrue(SharingRules.isSecret(secret))
        // round trip through standard base64
        val decoded = Base64.decode(secret.replace('-', '+').replace('_', '/') + "=")
        assertEquals(bytes.toList(), decoded.toList())
    }

    @Test
    fun aSecretUsesDashAndUnderscoreWhereBase64HasPlusAndSlash() {
        val dashes = SharingRules.newSecret(ByteArray(32) { 0xfb.toByte() })
        assertTrue(Regex("[-_A-Za-z0-9]+").matches(dashes))
        assertTrue('-' in dashes)
        assertTrue('_' in SharingRules.newSecret(ByteArray(32) { 0xff.toByte() }))
    }

    @Test
    fun eachSecretIsDifferent() {
        assertNotEquals(SharingRules.newSecret(), SharingRules.newSecret())
        assertTrue(SharingRules.isSecret(SharingRules.newSecret()))
    }

    @Test
    fun textThatIsntASecretIsRejected() {
        assertFalse(SharingRules.isSecret(""))
        assertFalse(SharingRules.isSecret("a".repeat(42)))
        assertFalse(SharingRules.isSecret("a".repeat(44)))
        assertFalse(SharingRules.isSecret("a".repeat(42) + "="))
        assertFalse(SharingRules.isSecret("a".repeat(42) + "+"))
    }

    //#endregion

    //#region invite links

    private val secret = SharingRules.newSecret(ByteArray(32) { 7 })

    @Test
    fun linksAreBuiltForTabsAndPlaylists() {
        assertEquals("https://tabslite.com/tab/abc?invite=$secret", SharingRules.inviteLink(Target.Tab, "abc", secret))
        assertEquals(
            "https://tabslite.com/playlist/0123456789abcdef0123456789abcdef?invite=$secret",
            SharingRules.inviteLink(Target.Playlist, "0123456789abcdef0123456789abcdef", secret),
        )
    }

    @Test
    fun theLinksItBuildsAreParsed() {
        assertEquals(SharingRules.InviteLink(Target.Tab, "abc", secret), SharingRules.parseInviteLink(SharingRules.inviteLink(Target.Tab, "abc", secret)))
        assertEquals(SharingRules.InviteLink(Target.Playlist, "p1", secret), SharingRules.parseInviteLink(SharingRules.inviteLink(Target.Playlist, "p1", secret)))
    }

    @Test
    fun linksOnOtherOriginsAndWithATrailingSlashAreParsed() {
        assertEquals(SharingRules.InviteLink(Target.Tab, "abc", secret), SharingRules.parseInviteLink("http://localhost:5173/tab/abc/?invite=$secret"))
        assertEquals(SharingRules.InviteLink(Target.Tab, "abc", secret), SharingRules.parseInviteLink("https://tabslite.com/tab/abc?utm=x&invite=$secret"))
    }

    @Test
    fun linksWithoutAValidInviteAreIgnored() {
        assertNull(SharingRules.parseInviteLink("https://tabslite.com/tab/abc"))
        assertNull(SharingRules.parseInviteLink("https://tabslite.com/tab/abc?invite=short"))
        assertNull(SharingRules.parseInviteLink("https://tabslite.com/song/abc?invite=$secret"))
        assertNull(SharingRules.parseInviteLink("not a url"))
    }

    //#endregion

    //#region invites

    @Test
    fun anInviteExpiresALittleUnderSevenDaysAfterItsMade() {
        assertEquals(7 * day, SharingRules.INVITE_LIFETIME.inWholeMilliseconds)
        assertTrue(SharingRules.inviteExpiry(now) <= now + 7 * day)
        assertTrue(SharingRules.inviteExpiry(now) > now + 7 * day - 60 * 60 * 1000)
    }

    @Test
    fun anInviteRecordsWhoMadeItAndWhenItExpires() {
        assertEquals(SharingRules.Invite("me", SharingRules.inviteExpiry(now)), SharingRules.newInvite("me", now))
    }

    @Test
    fun malformedInviteDocumentsAreRejected() {
        assertEquals(SharingRules.Invite("u3", 7), SharingRules.parseInvite(mapOf("expiresAt" to 7L, "by" to "u3")))
        assertNull(SharingRules.parseInvite(mapOf("expiresAt" to 7L)))
        assertNull(SharingRules.parseInvite(mapOf("by" to "u")))
        assertNull(SharingRules.parseInvite(null))
    }

    @Test
    fun anInviteCanBeUsedUntilItExpires() {
        assertEquals(InviteCheck.Live("u"), SharingRules.checkInvite(SharingRules.Invite("u", now + 1), now))
        assertEquals(InviteCheck.Expired, SharingRules.checkInvite(SharingRules.Invite("u", now), now))
        assertEquals(InviteCheck.Missing, SharingRules.checkInvite(null, now))
    }

    //#endregion

    //#region joining

    @Test
    fun theNameTheOwnerSeesIsTidied() {
        assertEquals("Ada Lovelace", SharingRules.normalizeName("  Ada   Lovelace \n"))
        assertEquals(SharingRules.MAX_NAME_LENGTH, SharingRules.normalizeName("x".repeat(150)).length)
        assertFalse(SharingRules.isValidName("   "))
        assertTrue(SharingRules.isValidName("Ada"))
        assertEquals("", SharingRules.suggestedName(null))
        assertEquals("Ada", SharingRules.suggestedName(" Ada "))
    }

    @Test
    fun theAccessDocumentNamesTheInviteOrThePlaylist() {
        assertEquals(
            mapOf("uid" to "me", "name" to "Ada", "invite" to "secret", "invitedBy" to "owner"),
            SharingRules.accessDocument("me", " Ada ", SharingRules.Via.Invite("secret", "owner")),
        )
        assertEquals(mapOf("uid" to "me", "name" to "Ada", "playlist" to "p"), SharingRules.accessDocument("me", "Ada", SharingRules.Via.Playlist("p")))
    }

    @Test
    fun theTabsThatDidntLoadAreJoinedOnceEach() {
        assertEquals(listOf("b", "c"), SharingRules.tabsToJoin(listOf("a", "b", "c", "b"), setOf("a")))
        assertEquals(listOf("b"), SharingRules.tabsToJoin(listOf("a", "b", "c"), setOf("a"), setOf("c")))
    }

    @Test
    fun theMembersOfAPlaylistAreKnown() {
        assertTrue(SharingRules.isMember(mapOf("members" to listOf("a", "b")), "b"))
        assertFalse(SharingRules.isMember(mapOf("members" to listOf("a")), "b"))
        assertFalse(SharingRules.isMember(mapOf("members" to listOf("b"), "deleted" to true), "b"))
        assertFalse(SharingRules.isMember(mapOf("members" to listOf("b")), null))
    }

    //#endregion

    //#region private tabs

    private fun tab(
        id: String = "t",
        status: String = Tab.STATUS_PRIVATE,
        readers: List<String> = listOf("owner"),
        sharedVia: List<String> = emptyList(),
        author: String = "owner",
    ) = Tab(tabId = id, status = status, readers = readers, sharedVia = sharedVia, contributorUserId = author)

    @Test
    fun aSharedPlaylistIsAddedToTheOwnersOwnPrivateTabsThatDontListIt() {
        val full = List(SharingRules.MAX_SHARED_VIA) { "p$it" }
        val tabs = listOf(
            tab(id = "mine"),
            tab(id = "listed", sharedVia = listOf("P")),
            tab(id = "public", status = "approved"),
            tab(id = "taken-down", status = "takedown"),
            tab(id = "theirs", author = "someone"),
            tab(id = "full", sharedVia = full),
            tab(id = "mine"),
        )
        assertEquals(listOf("mine"), SharingRules.tabsToShareVia(tabs, "P", "owner"))
    }

    //#endregion

    //#region playlists shared with people

    @Test
    fun membersAndInvitesThisDeviceMadeCount() {
        assertTrue(SharingRules.isSharedWithPeople(mapOf("members" to listOf("a")), null, now))
        assertTrue(SharingRules.isSharedWithPeople(mapOf("members" to emptyList<String>()), now + 1, now))
        assertFalse(SharingRules.isSharedWithPeople(mapOf("members" to emptyList<String>()), now, now))
        assertFalse(SharingRules.isSharedWithPeople(emptyMap(), null, now))
        assertFalse(SharingRules.isSharedWithPeople(mapOf("members" to listOf("a"), "deleted" to true), null, now))
        assertFalse(SharingRules.isSharedWithPeople(mapOf("members" to emptyList<String>(), "visibility" to "link"), now + 1, now))
        assertFalse(SharingRules.isSharedWithPeople(null, now + 1, now))
    }

    //#endregion

    //#region access lists

    @Test
    fun accessDocumentsAreRead() {
        assertEquals(Access("u1", "Ada", 3, null), SharingRules.parseAccess("u1", mapOf("uid" to "u1", "name" to "Ada", "joinedAt" to 3L, "invite" to "s")))
        assertEquals(Access("u2", "", 0, "p"), SharingRules.parseAccess("u2", mapOf("playlist" to "p")))
    }

    @Test
    fun everyoneButTheOwnerIsListedByNameWithPeopleWithoutANameLast() {
        val access = listOf(
            Access("b", "Bea", 2, null),
            Access("a", "Al", 1, null),
            Access("gone", "Gone", 1, null),
        )
        assertEquals(listOf("a", "b", "x"), SharingRules.peopleWithAccess(listOf("owner", "b", "x", "a", "a"), access, "owner").map { it.uid })
    }

    @Test
    fun peopleWhoCameInThroughAPlaylistAreKnown() {
        assertTrue(SharingRules.cameThroughPlaylist(Access("u", "", 0, "p"), "p"))
        assertFalse(SharingRules.cameThroughPlaylist(Access("u", "", 0, null), "p"))
        assertFalse(SharingRules.cameThroughPlaylist(null, "p"))
    }

    //#endregion
}
