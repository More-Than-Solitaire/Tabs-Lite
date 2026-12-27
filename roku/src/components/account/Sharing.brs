' Sharing the account's playlists, as web/src/account/sharing.ts and the app's PlaylistSharing do; part of AccountWorker. A
' playlist is shared with a link anyone can open, or with people, who join it with an invite.

' How a playlist is shared; data is {playlistId, link, people, invites}: link is its link or "", people are those who joined,
' each {uid, name}, and invites is whether there are invites that still work
function LoadSharing(playlistId as string) as object
    found = GetDocument("playlists/" + playlistId, m.idToken)
    if found.status = "missing" then return { status: "stale", message: "This playlist isn't in your account any more." }
    if found.status <> "ok" then return NoConnection()
    data = { playlistId: playlistId, link: "", people: [], invites: false }
    if FieldText(found.doc.fields.visibility) = "link" then data.link = PlaylistLink(playlistId)

    names = {}
    ' or two people's IDs that differ in case would be one
    names.SetModeCaseSensitive()
    ' every record has a joinedAt, so this finds them all
    records = QueryDocuments("playlists/" + playlistId, FieldQuery("access", "joinedAt", "GREATER_THAN", { "timestampValue": "1970-01-01T00:00:00Z" }, 50), m.idToken)
    if records = invalid then return NoConnection()
    for each record in records
        names[DocumentId(record.name)] = FieldText(record.fields.name)
    end for
    for each member in FieldValues(found.doc.fields.members)
        uid = FieldText(member)
        name = TextOr(names[uid], "Someone")
        if uid <> "" then data.people.Push({ uid: uid, name: name })
    end for
    invites = LiveInvites(playlistId, 1)
    if invites = invalid then return NoConnection()
    data.invites = invites.Count() > 0
    return { status: "ok", data: data }
end function

' The address of a playlist on the website
function PlaylistLink(playlistId as string) as string
    return "https://tabslite.com/playlist/" + playlistId
end function

' Up to `limit` of a playlist's invites that still work, as documents; invalid if they couldn't be loaded
function LiveInvites(playlistId as string, limit as integer) as object
    now = CreateObject("roDateTime").ToISOString()
    return QueryDocuments("playlists/" + playlistId, FieldQuery("invites", "expiresAt", "GREATER_THAN", { "timestampValue": now }, limit), m.idToken)
end function

' Lets anyone with the link open the playlist. One with private tabs in it, or shared with people, can't be.
function ShareWithLink(playlistId as string) as object
    for attempt = 1 to 3
        found = GetDocument("playlists/" + playlistId, m.idToken)
        if found.status = "missing" then return { status: "stale", message: "This playlist isn't in your account any more." }
        if found.status <> "ok" then return NoConnection()
        playlist = ReadPlaylist(playlistId, found.doc.fields)
        if playlist.shared = "people" then return { status: "denied", message: "This playlist is shared with people. Remove them before sharing it with a link." }
        names = PublicNames(playlist)
        if names = invalid then return NoConnection()
        for each entry in playlist.entries
            if names[entry.tabId] = invalid
                private = PrivateTab(entry.tabId)
                if private.status = "error" then return NoConnection()
                if private.status = "ok" then return { status: "denied", message: "This playlist has private tabs in it, so it can only be shared with people you invite." }
            else if entry.song = ""
                ' people opening the link see the names in the playlist
                entry.song = names[entry.tabId].song
                entry.artist = names[entry.tabId].artist
            end if
        end for
        fields = { "visibility": { "stringValue": "link" }, "entries": PlaylistFields(playlist, m.uid)["entries"] }
        status = CommitWrites([PlaylistWrite(playlistId, fields, ["visibility", "entries"], { "updateTime": found.doc.updateTime })], m.idToken)
        if status <> "conflict" then return SharingResult(status, playlistId)
    end for
    return NoConnection()
end function

' Makes the playlist's link stop working
function StopLink(playlistId as string) as object
    fields = { "visibility": { "stringValue": "private" } }
    return SharingResult(CommitWrites([PlaylistWrite(playlistId, fields, ["visibility"], { "exists": true })], m.idToken), playlistId)
end function

' The result of a change to how a playlist is shared: how it's shared now, or why it didn't change
function SharingResult(status as string, playlistId as string) as object
    if status <> "ok" then return WriteResult(status)
    return LoadSharing(playlistId)
end function

' Makes an invite that works for a week; data is as LoadSharing's, with the invite's link in invite
function InvitePeople(playlistId as string) as object
    found = GetDocument("playlists/" + playlistId, m.idToken)
    if found.status = "missing" then return { status: "stale", message: "This playlist isn't in your account any more." }
    if found.status <> "ok" then return NoConnection()
    if FieldText(found.doc.fields.visibility) = "link" then return { status: "denied", message: "Stop sharing this playlist with a link before inviting people to it." }
    secret = NewInviteSecret()
    write = {
        "update": {
            "name": DatabaseName() + "/documents/playlists/" + playlistId + "/invites/" + secret,
            "fields": { "by": { "stringValue": m.uid }, "expiresAt": { "timestampValue": InviteExpiry() } }
        },
        "currentDocument": { "exists": false }
    }
    status = CommitWrites([write], m.idToken)
    if status <> "ok" then return WriteResult(status)
    tabIds = []
    for each entry in ReadPlaylist(playlistId, found.doc.fields).entries
        tabIds.Push(entry.tabId)
    end for
    ShareTabsThrough(playlistId, tabIds)
    result = LoadSharing(playlistId)
    if result.status = "ok" then result.data.invite = PlaylistLink(playlistId) + "?invite=" + secret
    return result
end function

' 32 random bytes in the letters of a link: 43 characters, the only length accounts accept
function NewInviteSecret() as string
    random = ""
    device = CreateObject("roDeviceInfo")
    for i = 1 to 4
        random = random + device.GetRandomUuid()
    end for
    bytes = CreateObject("roByteArray")
    bytes.FromAsciiString(random)
    digest = CreateObject("roEVPDigest")
    digest.Setup("sha256")
    hash = CreateObject("roByteArray")
    hash.FromHexString(digest.Process(bytes))
    return hash.ToBase64String().Replace("+", "-").Replace("/", "_").Replace("=", "")
end function

' When an invite made now ends: in a week, the longest accounts accept, less 5 minutes in case this clock is fast
function InviteExpiry() as string
    date = CreateObject("roDateTime")
    date.FromSeconds(date.AsSeconds() + 7 * 24 * 60 * 60 - 5 * 60)
    return date.ToISOString()
end function

' Makes every invite to the playlist stop working; people who joined stay
function CancelInvites(playlistId as string) as object
    while true
        invites = LiveInvites(playlistId, 100)
        if invites = invalid then return NoConnection()
        if invites.Count() = 0 then return LoadSharing(playlistId)
        writes = []
        for each invite in invites
            writes.Push({ "delete": invite.name })
        end for
        status = CommitWrites(writes, m.idToken)
        if status <> "ok" then return WriteResult(status)
    end while
    return NoConnection()
end function

' Takes a person out of the playlist, and first off the account's private tabs they joined through it, so that if it fails
' partway they're still listed and it can be tried again
function RemoveMember(playlistId as string, memberUid as string) as object
    found = GetDocument("playlists/" + playlistId, m.idToken)
    if found.status <> "ok" then return NoConnection()
    playlist = ReadPlaylist(playlistId, found.doc.fields)
    if not RemoveFromTabs(playlist, memberUid) then return NoConnection()
    status = CommitWrites(RemovalWrites("playlists/" + playlistId, "members", memberUid), m.idToken)
    if status <> "ok" then return WriteResult(status)
    ' again, in case they joined one in between
    RemoveFromTabs(playlist, memberUid)
    return LoadSharing(playlistId)
end function

' The writes that take a person off a list in a tab or playlist and delete the record of how they joined
function RemovalWrites(document as string, field as string, memberUid as string) as object
    path = DatabaseName() + "/documents/" + document
    transforms = [{ "fieldPath": field, "removeAllFromArray": { "values": [{ "stringValue": memberUid }] } }]
    ' the author's changes to a tab have to say when
    if field = "readers" then transforms.Push({ "fieldPath": "updated_at", "setToServerValue": "REQUEST_TIME" })
    return [{ "transform": { "document": path, "fieldTransforms": transforms } }, { "delete": path + "/access/" + memberUid }]
end function

' Takes a person off the account's private and pending tabs in the playlist that they joined through it, with any invites they made to
' them; false if some couldn't be
function RemoveFromTabs(playlist as object, memberUid as string) as boolean
    ' a private tab sent for review keeps its readers, and gets them back if it's withdrawn
    tabs = OwnPrivateTabs(TabIdsOf(playlist), true)
    if tabs = invalid then return false
    for each doc in tabs
        path = "tabs/" + DocumentId(doc.name)
        reads = false
        for each reader in FieldValues(doc.fields.readers)
            if FieldText(reader) = memberUid then reads = true
        end for
        if reads
            access = GetDocument(path + "/access/" + memberUid, m.idToken)
            if access.status = "error" then return false
            if access.status = "ok" and FieldText(access.doc.fields.playlist) = playlist.id
                invites = QueryDocuments(path, FieldQuery("invites", "by", "EQUAL", { "stringValue": memberUid }, 100), m.idToken)
                if invites = invalid then return false
                writes = RemovalWrites(path, "readers", memberUid)
                for each invite in invites
                    writes.Push({ "delete": invite.name })
                end for
                if CommitWrites(writes, m.idToken) <> "ok" then return false
            end if
        end if
    end for
    return true
end function

' The IDs of a playlist's tabs
function TabIdsOf(playlist as object) as object
    ids = []
    for each entry in playlist.entries
        ids.Push(entry.tabId)
    end for
    return ids
end function

' Lets the people a playlist is shared with join the account's own private tabs among tabIds. One that can't be is left out:
' other devices try again when they sync.
sub ShareTabsThrough(playlistId as string, tabIds as object)
    tabs = OwnPrivateTabs(tabIds)
    if tabs = invalid then return
    for each doc in tabs
        listed = false
        shares = FieldValues(doc.fields.shared_via)
        for each share in shares
            if FieldText(share) = playlistId then listed = true
        end for
        ' accounts accept 20 playlists for a tab
        if not listed and shares.Count() < 20
            CommitWrites([{ "transform": { "document": doc.name, "fieldTransforms": [
                { "fieldPath": "shared_via", "appendMissingElements": { "values": [{ "stringValue": playlistId }] } },
                { "fieldPath": "updated_at", "setToServerValue": "REQUEST_TIME" }
            ] } }], m.idToken)
        end if
    end for
end sub

' The account's own private tabs among tabIds, and with withPending those waiting for review, as documents; invalid if they
' couldn't be looked up
function OwnPrivateTabs(tabIds as object, withPending = false as boolean) as object
    names = PublicNames({ entries: AsEntries(tabIds) })
    if names = invalid then return invalid
    own = []
    for each tabId in tabIds
        if names[tabId] = invalid or (withPending and names[tabId].pending)
            found = PrivateTab(tabId, withPending)
            if found.status = "error" then return invalid
            if found.status = "ok" and found.author = m.uid then own.Push(found.doc)
        end if
    end for
    return own
end function

' Tab IDs as the entries of a playlist
function AsEntries(tabIds as object) as object
    entries = []
    for each tabId in tabIds
        entries.Push({ tabId: tabId, song: "" })
    end for
    return entries
end function

' A private tab, or with orPending perhaps one waiting for review, as {status, doc, author}; "missing" if it's another kind or
' this account can't read it
function PrivateTab(tabId as string, orPending = false as boolean) as object
    found = GetDocument("tabs/" + tabId, m.idToken)
    if found.status = "denied" then return { status: "missing" }
    if found.status <> "ok" then return found
    kind = FieldText(found.doc.fields.status)
    if kind <> "private" and not (orPending and kind = "pending") then return { status: "missing" }
    author = ""
    contributor = found.doc.fields.contributor
    if contributor <> invalid and contributor.mapValue <> invalid and contributor.mapValue.fields <> invalid then author = FieldText(contributor.mapValue.fields.user_id)
    return { status: "ok", doc: found.doc, author: author }
end function

' The names of the public tabs in a playlist, {song, artist, pending} by tab ID; tabs that aren't public are left out. Invalid if they
' couldn't be loaded.
function PublicNames(playlist as object) as object
    ids = []
    seen = {}
    for each entry in playlist.entries
        if not seen.DoesExist(entry.tabId) then ids.Push(entry.tabId)
        seen[entry.tabId] = true
    end for
    names = {}
    while ids.Count() > 0
        found = NextPublicTabs(ids)
        if found = invalid then return invalid
        for each item in found
            names[item.id] = { song: TextOr(item.song_name, ""), artist: TextOr(item.artist_name, ""), pending: TextOr(item.status, "") = "pending" }
        end for
    end while
    return names
end function

' Takes the next few tab IDs off ids, as the answers hold whole tabs, and returns those of their tabs that are public. Invalid if they
' couldn't be loaded.
function NextPublicTabs(ids as object) as object
    some = []
    while ids.Count() > 0 and some.Count() < 15
        some.Push(ids.Shift().EncodeUriComponent())
    end while
    answer = SendRequest(ApiUrl() + "/tabs?ids=" + some.Join(","), {}, "")
    if answer.code <> 200 or answer.json = invalid or answer.json.tabs = invalid then return invalid
    tabs = []
    for each found in answer.json.tabs
        if IsTabId(found.id) then tabs.Push(found)
    end for
    return tabs
end function
