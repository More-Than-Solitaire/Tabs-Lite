' Shows what's kept on this Roku until an account's session starts
sub Init()
    m.worker = m.top.FindNode("worker")
    m.store = m.top.FindNode("store")
    m.commands = []
    m.command = ""
    m.buying = false
    m.session = invalid
    m.inAccount = false
    m.library = LoadLocalLibrary()
    m.top.library = m.library
    SetState(false, { pro: false, until: "", onRoku: false })
    m.worker.ObserveField("result", "OnResult")
    m.store.ObserveField("userData", "OnUserData")
    m.store.ObserveField("catalog", "OnCatalog")
    m.store.ObserveField("purchases", "OnPurchases")
    m.store.ObserveField("orderStatus", "OnOrder")
    m.store.ObserveField("channelCred", "OnSavedCredential")
    m.store.ObserveField("storeChannelCredDataStatus", "OnCommandDone")
end sub

' Starts the account's session, or looks for one from another Roku of the same Roku account
sub Start(_nothing = invalid as dynamic)
    if not HasAccounts() then return
    m.worker.control = "RUN"
    m.session = LoadSession()
    if m.session = invalid
        RunStore("getChannelCred")
    else
        SetState(true, m.entitlement)
        BeginLoading()
        Request({ action: "restore", refreshToken: m.session.refreshToken })
    end if
end sub

' Says who's signed in and whether they have Pro
sub SetState(signedIn as boolean, entitlement as object)
    m.entitlement = entitlement
    email = ""
    if signedIn and m.session <> invalid then email = m.session.email
    m.top.state = { signedIn: signedIn, email: email, pro: signedIn and entitlement.pro, until: entitlement.until, onRoku: entitlement.onRoku }
end sub

' Passes a request to the worker
sub Request(what as object)
    m.worker.request = what
end sub

' Passes a screen's request on
sub Ask(what as object)
    Request(what)
end sub

' Answers a screen
sub Answer(action as string, status as string, message = "" as string, data = invalid as dynamic)
    m.top.answer = { action: action, status: status, message: message, data: data }
end sub

' The worker finished something
sub OnResult(event as object)
    result = event.GetData()
    action = result.action
    if result.status = "signedOut" and m.session <> invalid
        EndSession()
        Answer("signedOut", "ok", "You've been signed out. Sign in again to use your account.")
        return
    end if

    if action = "signIn" or action = "signUp"
        if result.status = "ok"
            BeginSession(result.data)
            ' so other Rokus of the same Roku account are signed in too, which Roku asks for
            RunStore("storeChannelCredData", result.data.refreshToken)
        end if
    else if action = "restore"
        if result.status = "ok"
            BeginSession(result.data)
        else if m.session <> invalid
            m.top.libraryStatus = "error"
        end if
        return
    else if action = "entitlement"
        OnEntitlement(result)
        return
    else if action = "loadLibrary"
        OnLibrary(result)
        return
    else if action = "names"
        AddNames(result.data)
        return
    else if action = "edit" or action = "create" or action = "delete"
        if result.status <> "ok"
            ' what's shown isn't what the account has
            Reload()
            if result.message <> "" then Answer("saved", result.status, result.message)
        end if
        return
    else if action = "link"
        if result.status = "ok" then Request({ action: "entitlement" })
        if m.buying
            m.buying = false
            Answer("buy", result.status, result.message)
        end if
        return
    else if action = "shareLink" or action = "stopLink" or action = "removeMember"
        ' the library says how each playlist is shared
        if result.status = "ok" then Reload()
    else if action = "deleteAccount"
        if result.status = "ok" then EndSession()
    end if
    m.top.answer = result
end sub

' Keeps a session, {uid, email, refreshToken}, and loads what the account has
sub BeginSession(session as object)
    if session.email = "" and m.session <> invalid then session.email = m.session.email
    m.session = session
    SaveSession(session)
    SetState(true, m.entitlement)
    BeginLoading()
    Request({ action: "entitlement" })
end sub

' Forgets the account on this Roku, and goes back to what's kept here
sub EndSession()
    m.session = invalid
    SaveSession(invalid)
    RunStore("storeChannelCredData", "")
    SetState(false, { pro: false, until: "", onRoku: false })
    ShowLocalLibrary()
end sub

' Signs out
sub SignOut(_nothing = invalid as dynamic)
    Request({ action: "signOut" })
    EndSession()
end sub

' Shows the favorites and playlists kept on this Roku
sub ShowLocalLibrary()
    m.inAccount = false
    m.library = LoadLocalLibrary()
    m.top.libraryStatus = "ready"
    m.top.library = m.library
end sub

' Says the library is on its way
sub BeginLoading()
    m.top.libraryStatus = "loading"
end sub

' The account has Pro or not: shows its library if it does
sub OnEntitlement(result as object)
    if m.session = invalid then return
    if result.status <> "ok"
        m.top.libraryStatus = "error"
        return
    end if
    SetState(true, result.data)
    if result.data.pro
        LoadAccountLibrary()
    else
        ShowLocalLibrary()
        ' Pro bought with this Roku account may not be linked yet, if the app was closed or offline then
        RunStore("getAllPurchases")
    end if
end sub

' Loads the account's library, moving what's kept on this Roku into it
sub LoadAccountLibrary()
    BeginLoading()
    Request({ action: "loadLibrary", localLibrary: LoadLocalLibrary() })
end sub

' Loads the account's library again, or tries to start its session again if that failed
sub Reload(_nothing = invalid as dynamic)
    if m.session = invalid then return
    if m.top.state.pro
        LoadAccountLibrary()
    else if m.top.libraryStatus = "error"
        BeginLoading()
        Request({ action: "restore", refreshToken: m.session.refreshToken })
    end if
end sub

' The account's library arrived
sub OnLibrary(result as object)
    if m.session = invalid then return
    if result.status <> "ok"
        m.top.libraryStatus = "error"
        return
    end if
    if result.data.moved then SaveLocalLibrary(EmptyLibrary())
    m.inAccount = true
    m.library = result.data
    m.top.libraryStatus = "ready"
    m.top.library = m.library
end sub

' Fills in the names of songs that were added without them
sub AddNames(names as object)
    lists = [m.library.favorites]
    lists.Append(m.library.playlists)
    for each playlist in lists
        for each entry in playlist.entries
            if entry.song = "" and names[entry.tabId] <> invalid
                entry.song = names[entry.tabId].song
                entry.artist = names[entry.tabId].artist
            end if
        end for
    end for
    m.top.library = m.library
end sub

' Why the library can't be changed now, or ""
function CannotChange() as string
    if m.top.libraryStatus = "loading" then return "Your playlists are still loading. Try again in a moment."
    if m.top.libraryStatus = "error" then return "Couldn't load your playlists. Check the internet connection."
    return ""
end function

' Shows changed, and keeps it on this Roku if it isn't in the account; "" or why it couldn't be kept
function Keep(changed as object) as string
    if not m.inAccount and not SaveLocalLibrary(changed)
        return "There's no room for more favorites and playlists on this Roku. With Tabs Lite Pro they're kept in your account, which has room for many more."
    end if
    m.library = changed
    m.top.library = changed
    return ""
end function

' A copy of the library, so a change that can't be kept leaves the library as it was
function CopyOfLibrary() as object
    return ReadJson(FormatJson(m.library))
end function

' Changes a playlist
function Edit(what as object) as string
    problem = CannotChange()
    if problem <> "" then return problem
    changed = CopyOfLibrary()
    playlist = FindPlaylist(changed, what.playlistId)
    if playlist = invalid or not ChangePlaylist(playlist, what.change) then return ""
    problem = Keep(changed)
    if problem = "" and m.inAccount then Request({ action: "edit", playlistId: what.playlistId, change: what.change })
    return problem
end function

' Adds a playlist
function Create(what as object) as string
    problem = CannotChange()
    if problem <> "" then return problem
    playlist = { id: NewPlaylistId(), title: what.title, description: "", dateCreated: NowMillis(), entries: [] }
    if what.entry <> invalid then playlist.entries.Push(what.entry)
    changed = CopyOfLibrary()
    changed.playlists.Push(playlist)
    problem = Keep(changed)
    if problem = "" and m.inAccount then Request({ action: "create", playlist: playlist })
    return problem
end function

' Deletes a playlist
function Remove(playlistId as string) as string
    problem = CannotChange()
    if problem <> "" then return problem
    changed = CopyOfLibrary()
    for i = 0 to changed.playlists.Count() - 1
        if changed.playlists[i].id = playlistId
            changed.playlists.Delete(i)
            exit for
        end if
    end for
    problem = Keep(changed)
    if problem = "" and m.inAccount then Request({ action: "delete", playlistId: playlistId })
    return problem
end function

' Runs a ChannelStore command once the ones before it are done, since it does one at a time; data is for storeChannelCredData
sub RunStore(command as string, data = "" as string)
    m.commands.Push({ command: command, data: data })
    if m.command = "" then RunNextCommand()
end sub

' Runs the first command waiting
sub RunNextCommand()
    m.command = ""
    if m.commands.Count() = 0 then return
    waiting = m.commands.Shift()
    m.command = waiting.command
    if m.command = "storeChannelCredData" then m.store.channelCredData = waiting.data
    m.store.command = m.command
end sub

' A command finished whose result doesn't matter
sub OnCommandDone()
    RunNextCommand()
end sub

' Asks to use the Roku account's email address, which Roku requires before anyone has to type one
sub AskForEmail(context as string)
    info = CreateObject("roSGNode", "ContentNode")
    info.AddFields({ "context": context })
    m.store.requestedUserDataInfo = info
    m.store.requestedUserData = "email"
    RunStore("getUserData")
end sub

' They shared the email address, or declined
sub OnUserData()
    email = ""
    if m.store.userData <> invalid then email = TextOr(m.store.userData.email, "")
    RunNextCommand()
    Answer("email", "ok", "", { email: email })
end sub

' Another Roku of this Roku account is signed in, or none is
sub OnSavedCredential()
    token = ""
    if m.store.channelCred <> invalid
        saved = ReadJson(TextOr(m.store.channelCred.json, "{}"))
        if saved <> invalid then token = TextOr(saved.channel_data, "")
    end if
    RunNextCommand()
    if token <> "" and m.session = invalid then Request({ action: "restore", refreshToken: token })
end sub

' Looks up the price
sub LoadPrice(_nothing = invalid as dynamic)
    RunStore("getCatalog")
end sub

' The products for sale arrived
sub OnCatalog()
    found = invalid
    if m.store.catalog <> invalid
        for each product in m.store.catalog.GetChildren(-1, 0)
            if product.code = ProProductCode() then found = { name: product.name, cost: TextOr(product.cost, "") }
        end for
    end if
    RunNextCommand()
    if found = invalid
        Answer("price", "error")
    else
        Answer("price", "ok", "", found)
    end if
end sub

' Sells Pro, unless this Roku account has it already
sub Buy(_nothing = invalid as dynamic)
    m.buying = true
    RunStore("getAllPurchases")
end sub

' What this Roku account has bought arrived: links Pro to the Tabs Lite account, or goes on to sell it
sub OnPurchases()
    transactionId = ""
    loaded = m.store.purchases <> invalid and m.store.purchases.status = 1
    if loaded
        for each purchase in m.store.purchases.GetChildren(-1, 0)
            if purchase.code = ProProductCode() and purchase.status = "Valid" then transactionId = TextOr(purchase.purchaseId, "")
        end for
    end if
    RunNextCommand()
    if transactionId <> "" and m.session <> invalid
        Request({ action: "link", transactionId: transactionId })
    else if m.buying and not loaded
        ' selling now could sell it twice
        m.buying = false
        Answer("buy", "error", "Couldn't connect to Roku Pay. Try again later.")
    else if m.buying
        order = CreateObject("roSGNode", "ContentNode")
        item = order.CreateChild("ContentNode")
        item.AddFields({ "code": ProProductCode(), "qty": 1 })
        m.store.order = order
        RunStore("doOrder")
    end if
end sub

' The purchase was made, or not
sub OnOrder()
    status = 0
    transactionId = ""
    if m.store.orderStatus <> invalid
        status = m.store.orderStatus.status
        if status = 1 and m.store.orderStatus.GetChildCount() > 0 then transactionId = TextOr(m.store.orderStatus.GetChild(0).purchaseId, "")
    end if
    RunNextCommand()
    if transactionId <> ""
        Request({ action: "link", transactionId: transactionId })
        return
    end if
    m.buying = false
    if status = 2
        Answer("buy", "cancelled")
    else
        Answer("buy", "error", "The purchase didn't go through. Try again later.")
    end if
end sub
