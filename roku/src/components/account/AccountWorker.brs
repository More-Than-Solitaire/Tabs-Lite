' Names the function the task runs. Requests are listened for before it starts, or an early one would be missed.
sub Init()
    m.port = CreateObject("roMessagePort")
    m.top.ObserveField("request", m.port)
    m.top.functionName = "ServeRequests"
end sub

' Answers requests until the app closes
sub ServeRequests()
    ForgetAccount()
    while true
        message = Wait(0, m.port)
        if Type(message) = "roSGNodeEvent"
            request = message.GetData()
            result = Serve(request)
            result.action = request.action
            if result.message = invalid then result.message = ""
            m.top.result = result
            if request.action = "loadLibrary" and result.status = "ok" then LoadNames(result.data)
        end if
    end while
end sub

' Forgets the account and its tokens
sub ForgetAccount()
    m.uid = ""
    m.refreshToken = ""
    m.idToken = ""
    m.idTokenEnds = 0
    m.favoritesDocument = ""
end sub

' Does what's asked; the result without its action
function Serve(request as object) as object
    action = request.action
    if action = "signIn" then return SignInWith("signInWithPassword", request)
    if action = "signUp" then return SignInWith("signUp", request)
    if action = "resetPassword" then return SendPasswordLink(request.email)
    if action = "signOut"
        ForgetAccount()
        return { status: "ok" }
    end if
    if action = "restore"
        ForgetAccount()
        m.refreshToken = request.refreshToken
    end if

    token = RefreshIdToken()
    if token = "signedOut"
        ForgetAccount()
        return { status: "signedOut" }
    else if token <> "ok"
        return NoConnection()
    end if

    if action = "restore" then return { status: "ok", data: { uid: m.uid, email: AccountEmail(), refreshToken: m.refreshToken } }
    if action = "entitlement" then return LoadEntitlement()
    if action = "loadLibrary" then return LoadLibrary(request.localLibrary)
    if action = "edit" then return EditPlaylist(request.playlistId, request.change)
    if action = "create" then return CreatePlaylist(request.playlist)
    if action = "delete" then return DeletePlaylist(request.playlistId)
    if action = "link" then return LinkPurchase(request.transactionId)
    if action = "rate" then return RateTab(request.tabId, request.stars)
    if action = "myRating" then return LoadMyRating(request.tabId)
    if action = "tab" then return LoadPrivateTab(request.tabId)
    if action = "sharing" then return LoadSharing(request.playlistId)
    if action = "shareLink" then return ShareWithLink(request.playlistId)
    if action = "stopLink" then return StopLink(request.playlistId)
    if action = "invite" then return InvitePeople(request.playlistId)
    if action = "cancelInvites" then return CancelInvites(request.playlistId)
    if action = "removeMember" then return RemoveMember(request.playlistId, request.uid)
    return DeleteAccount()
end function

' The result when Firebase couldn't be reached
function NoConnection() as object
    return { status: "error", message: "Couldn't connect. Check the internet connection and try again." }
end function

' Now in seconds, from an unspecified start
function SecondsNow() as integer
    return CreateObject("roDateTime").AsSeconds()
end function

' Signs in, or makes an account, with request's email and password; data is the session to keep, {uid, email, refreshToken}
function SignInWith(method as string, request as object) as object
    answer = CallAuth(method, { "email": request.email, "password": request.password, "returnSecureToken": true })
    if answer.code <> 200 or answer.json = invalid then return { status: "error", message: AuthErrorText(answer) }
    ForgetAccount()
    m.uid = answer.json.localId
    m.refreshToken = answer.json.refreshToken
    m.idToken = answer.json.idToken
    m.idTokenEnds = SecondsNow() + Val(answer.json.expiresIn, 10)
    return { status: "ok", data: { uid: m.uid, email: TextOr(answer.json.email, request.email), refreshToken: m.refreshToken } }
end function

' Has Firebase email a link to set a new password. It says so even if there's no such account, so nobody can find out who has one.
function SendPasswordLink(email as string) as object
    answer = CallAuth("sendOobCode", { "requestType": "PASSWORD_RESET", "email": email })
    if answer.code <> 200 and AuthErrorText(answer).Instr("don't match") < 0 then return { status: "error", message: AuthErrorText(answer) }
    return { status: "ok" }
end function

' Makes sure m.idToken works for a while yet: "ok", "signedOut" if the account can't be used any more, or "error"
function RefreshIdToken() as string
    if m.refreshToken = "" then return "signedOut"
    if m.idToken <> "" and SecondsNow() < m.idTokenEnds - 120 then return "ok"
    body = "grant_type=refresh_token&refresh_token=" + m.refreshToken.EncodeUriComponent()
    answer = SendRequest(TokenUrl() + "?key=" + FirebaseApiKey(), { "Content-Type": "application/x-www-form-urlencoded" }, body)
    if answer.code = 200 and answer.json <> invalid and TextOr(answer.json.id_token, "") <> ""
        m.uid = answer.json.user_id
        m.idToken = answer.json.id_token
        m.refreshToken = answer.json.refresh_token
        m.idTokenEnds = SecondsNow() + Val(answer.json.expires_in, 10)
        return "ok"
    end if
    code = ""
    if answer.json <> invalid and answer.json.error <> invalid then code = TextOr(answer.json.error.message, "").Split(" ")[0]
    ' only these mean the session is over; signing out for anything else would lose it to a passing problem
    for each ended in ["TOKEN_EXPIRED", "USER_DISABLED", "USER_NOT_FOUND", "INVALID_REFRESH_TOKEN"]
        if code = ended then return "signedOut"
    end for
    return "error"
end function

' The account's email address, or "" if it can't be loaded
function AccountEmail() as string
    answer = CallAuth("lookup", { "idToken": m.idToken })
    if answer.code <> 200 or answer.json = invalid or answer.json.users = invalid or answer.json.users.Count() = 0 then return ""
    return TextOr(answer.json.users[0].email, "")
end function

' Whether the account has Pro, as ReadEntitlement's data
function LoadEntitlement() as object
    found = GetDocument("entitlements/" + m.uid, m.idToken)
    if found.status = "missing" then return { status: "ok", data: { pro: false, until: "", onRoku: false } }
    if found.status <> "ok" then return NoConnection()
    return { status: "ok", data: ReadEntitlement(found.doc.fields, CreateObject("roDateTime").ToISOString()) }
end function

' Finds the account's Favorites document, making its ID up if create is set and there's none; "ok", "missing" or "error"
function FindFavorites(create as boolean) as string
    if m.favoritesDocument <> "" then return "ok"
    for attempt = 1 to 2
        found = GetDocument("users/" + m.uid, m.idToken)
        if found.status = "ok" then m.favoritesDocument = FieldText(found.doc.fields.favoritesPlaylistId)
        if m.favoritesDocument <> "" then return "ok"
        if found.status <> "ok" and found.status <> "missing" then return "error"
        if not create then return "missing"
        id = NewPlaylistId()
        write = {
            "update": { "name": DatabaseName() + "/documents/users/" + m.uid, "fields": { "favoritesPlaylistId": { "stringValue": id } } },
            "currentDocument": { "exists": false }
        }
        if CommitWrites([write], m.idToken) = "ok"
            m.favoritesDocument = id
            return "ok"
        end if
        ' another device may have chosen one just now, so look again
    end for
    return "error"
end function

' Loads the account's favorites and playlists. First moves localLibrary, what was saved on this Roku without the account,
' into them. data is {favorites, playlists, moved}: moved is whether localLibrary is all in the account now.
function LoadLibrary(localLibrary as object) as object
    moved = MoveIntoAccount(localLibrary)
    if FindFavorites(false) = "error" then return NoConnection()
    documents = QueryDocuments("", PlaylistsQuery(m.uid), m.idToken)
    if documents = invalid then return NoConnection()
    library = EmptyLibrary()
    for each document in documents
        id = DocumentId(document.name)
        if id = m.favoritesDocument
            library.favorites = ReadPlaylist(FavoritesId(), document.fields)
        else
            library.playlists.Push(ReadPlaylist(id, document.fields))
        end if
    end for
    library.moved = moved
    return { status: "ok", data: library }
end function

' Adds what was saved on this Roku to the account; whether all of it is there now
function MoveIntoAccount(localLibrary as object) as boolean
    moved = true
    for each entry in localLibrary.favorites.entries
        if not SaveInFavorites(entry) then moved = false
    end for
    for each playlist in localLibrary.playlists
        status = CreatePlaylist(playlist).status
        ' "stale" is an earlier try that got through without its answer
        if status <> "ok" and status <> "stale" then moved = false
    end for
    return moved
end function

' Adds a favorite saved on this Roku unless the account has it already; whether it's there now
function SaveInFavorites(entry as object) as boolean
    if FindFavorites(true) <> "ok" then return false
    found = GetDocument("playlists/" + m.favoritesDocument, m.idToken)
    if found.status = "ok" and FindEntry(ReadPlaylist(FavoritesId(), found.doc.fields), entry.tabId) >= 0 then return true
    if found.status <> "ok" and found.status <> "missing" then return false
    return EditPlaylist(FavoritesId(), { op: "add", entry: entry }).status = "ok"
end function

' Makes a change (see ChangePlaylist) in one of the account's playlists as it is there now
function EditPlaylist(playlistId as string, change as object) as object
    document = playlistId
    if playlistId = FavoritesId()
        if FindFavorites(true) <> "ok" then return NoConnection()
        document = m.favoritesDocument
    end if
    for attempt = 1 to 3
        found = GetDocument("playlists/" + document, m.idToken)
        only = ["entries"]
        if change.op = "rename" then only = ["title"]
        if change.op = "describe" then only = ["description"]
        if found.status = "ok"
            if found.doc.fields.deleted <> invalid and found.doc.fields.deleted.booleanValue = true then return { status: "stale" }
            playlist = ReadPlaylist(playlistId, found.doc.fields)
            precondition = { "updateTime": found.doc.updateTime }
        else if found.status = "missing" and playlistId = FavoritesId()
            playlist = EmptyLibrary().favorites
            precondition = { "exists": false }
            only = ["ownerUid", "title", "description", "dateCreated", "deleted", "entries"]
        else if found.status = "error"
            return NoConnection()
        else
            return { status: "stale" }
        end if
        if not ChangePlaylist(playlist, change) then return { status: "stale" }
        fields = PlaylistFields(playlist, m.uid)
        chosen = {}
        for each name in only
            ' or a field would be sent under a name in lower case
            chosen.SetModeCaseSensitive()
            chosen[name] = fields[name]
        end for
        status = CommitWrites([PlaylistWrite(document, chosen, only, precondition)], m.idToken)
        ' a private tab added to a playlist shared with people is shared with them too
        if status = "ok" and change.op = "add" and playlist.shared = "people" then ShareTabsThrough(playlistId, [change.entry.tabId])
        if status <> "conflict" then return WriteResult(status)
        ' changed on another device since it was read: make the change in what's there now
    end for
    return WriteResult("error")
end function

' The result of a write to the account's playlists
function WriteResult(status as string) as object
    if status = "ok" then return { status: "ok" }
    if status = "denied" then return { status: "denied", message: "This account can't save playlists now. Check that Tabs Lite Pro is active." }
    return NoConnection()
end function

' Adds a new playlist to the account; "stale" if it's there already
function CreatePlaylist(playlist as object) as object
    only = ["ownerUid", "title", "description", "dateCreated", "deleted", "entries"]
    status = CommitWrites([PlaylistWrite(playlist.id, PlaylistFields(playlist, m.uid), only, { "exists": false })], m.idToken)
    if status = "conflict" then return { status: "stale" }
    return WriteResult(status)
end function

' Deletes a playlist from the account and all its devices. What's left says it's deleted, so other devices delete theirs too.
function DeletePlaylist(playlistId as string) as object
    fields = {
        "title": { "stringValue": "" },
        "description": { "stringValue": "" },
        "entries": { "arrayValue": { "values": [] } },
        "deleted": { "booleanValue": true },
        "visibility": { "stringValue": "private" }
    }
    return WriteResult(CommitWrites([PlaylistWrite(playlistId, fields, ["title", "description", "entries", "deleted", "visibility"], { "exists": true })], m.idToken))
end function

' Gives the account the Pro bought with a Roku Pay transaction
function LinkPurchase(transactionId as string) as object
    answer = CallFunction("linkRokuPurchase", { "transactionId": transactionId }, m.idToken)
    if answer.code = 200 then return { status: "ok" }
    if answer.json <> invalid and answer.json.error <> invalid and answer.json.error.status = "ALREADY_EXISTS"
        return { status: "denied", message: "The Tabs Lite Pro subscription on this Roku account belongs to another Tabs Lite account. Sign in with that one to use it." }
    end if
    return { status: "error", message: "Couldn't turn on Tabs Lite Pro yet. Your purchase is safe: the app tries again the next time it opens." }
end function

' Rates a tab with 1 to 5 stars; data is {tabId, stars}
function RateTab(tabId as string, stars as integer) as object
    answer = CallFunction("rateTab", { "tabId": tabId, "stars": stars }, m.idToken)
    if answer.code <> 200 then return { status: "error", message: "Couldn't save your rating. Try again later." }
    return { status: "ok", data: { tabId: tabId, stars: stars } }
end function

' The account's rating of a tab; data is {tabId, stars}, with 0 stars if it has none
function LoadMyRating(tabId as string) as object
    found = GetDocument("ratings/" + m.uid + "/tabs/" + tabId, m.idToken)
    ' no message: nobody asked for this
    if found.status = "error" then return { status: "error" }
    stars = 0
    if found.status = "ok" then stars = Val(FieldInteger(found.doc.fields.stars), 10)
    return { status: "ok", data: { tabId: tabId, stars: stars } }
end function

' A tab only this account and people it's shared with can read; data is {tabId, song}, with song as from ReadTab or invalid
function LoadPrivateTab(tabId as string) as object
    found = GetDocument("tabs/" + tabId, m.idToken)
    if found.status = "error" then return { status: "error", data: { tabId: tabId, song: invalid } }
    song = invalid
    if found.status = "ok" then song = ReadTab(AsApiTab(found.doc))
    return { status: "ok", data: { tabId: tabId, song: song } }
end function

' Deletes the account and everything stored for it
function DeleteAccount() as object
    answer = CallFunction("deleteAccount", {}, m.idToken)
    if answer.code <> 200 then return { status: "error", message: "Couldn't delete the account. Try again later." }
    ForgetAccount()
    return { status: "ok" }
end function

' Looks up the names of songs in library that were added without them, as on the website; sends a "names" result with them
sub LoadNames(library as object)
    missing = []
    seen = {}
    lists = [library.favorites]
    lists.Append(library.playlists)
    for each playlist in lists
        for each entry in playlist.entries
            if entry.song = "" and not seen.DoesExist(entry.tabId)
                seen[entry.tabId] = true
                missing.Push(entry.tabId)
            end if
        end for
    end for
    names = {}
    ' the answers hold whole tabs, so a few at a time, and not without end
    while missing.Count() > 0 and names.Count() < 300
        ids = []
        while missing.Count() > 0 and ids.Count() < 15
            ids.Push(missing.Shift().EncodeUriComponent())
        end while
        answer = SendRequest(ApiUrl() + "/tabs?ids=" + ids.Join(","), {}, "")
        if answer.code <> 200 or answer.json = invalid or answer.json.tabs = invalid then exit while
        for each found in answer.json.tabs
            if IsTabId(found.id) then names[found.id] = { song: TextOr(found.song_name, ""), artist: TextOr(found.artist_name, "") }
        end for
    end while
    if names.Count() > 0 then m.top.result = { action: "names", status: "ok", message: "", data: names }
end sub
