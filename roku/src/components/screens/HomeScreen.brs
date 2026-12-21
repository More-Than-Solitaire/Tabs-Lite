' Sets up the menu and starts loading Popular
sub Init()
    m.menu = m.top.FindNode("menu")
    m.heading = m.top.FindNode("heading")
    m.songs = m.top.FindNode("songs")
    m.hint = m.top.FindNode("hint")
    m.text = m.top.FindNode("text")
    m.settingsPanel = m.top.FindNode("settings")
    colors = Theme()
    m.top.FindNode("logo").color = colors.accent
    m.heading.color = colors.text
    m.hint.color = colors.muted
    m.text.color = colors.text
    m.menu.color = colors.muted
    m.menu.focusedColor = colors.text

    m.account = m.global.account
    m.settings = LoadSettings()
    m.sections = ["Popular", "Favorites", "Playlists", "Search", "Settings", "About"]
    if HasAccounts() then m.sections = ["Popular", "Favorites", "Playlists", "Search", "Account", "Settings", "About"]
    content = CreateObject("roSGNode", "ContentNode")
    for each section in m.sections
        content.CreateChild("ContentNode").title = section
    end for
    m.menu.content = content
    m.section = "Popular"
    m.popular = invalid
    m.popularFailed = false
    m.contentFocused = false

    m.menu.ObserveField("itemFocused", "OnMenuFocused")
    m.menu.ObserveField("itemSelected", "OnMenuSelected")
    m.songs.ObserveField("picked", "OnPicked")
    m.settingsPanel.ObserveField("change", "OnSettingChange")
    m.account.ObserveField("library", "OnAccountChange")
    m.account.ObserveField("libraryStatus", "OnAccountChange")
    m.account.ObserveField("state", "OnAccountChange")
    m.account.ObserveField("answer", "OnAccountAnswer")
    m.top.ObserveField("shown", "OnShown")
    ShowSection()
    LoadPopular()
end sub

' What About says
function AboutText() as string
    info = CreateObject("roAppInfo")
    breaks = Chr(10) + Chr(10)
    text = "Tabs Lite " + info.GetVersion() + breaks
    text = text + "Guitar, bass, ukulele, banjo and drum tabs and chords, free and without ads." + breaks
    text = text + "While a tab is open: up and down scroll, play/pause starts and stops autoscroll, left and right change its speed, and * opens the options, where you can transpose the tab, simplify its chords and more." + breaks
    return text + "Questions or problems: support@tabslite.com" + Chr(10) + "Privacy policy: tabslite.com/privacy"
end function

' What the Account section says before it's opened
function AccountText() as string
    state = m.account.state
    if not state.signedIn then return "Press OK to sign in or create a free account. With Tabs Lite Pro, your favorites and playlists are the same on all your devices."
    plan = "Tabs Lite Pro isn't active."
    if state.pro then plan = "Tabs Lite Pro is active."
    return "Signed in as " + state.email + Chr(10) + Chr(10) + plan + " Press OK to manage your account."
end function

' Loads the Popular list
sub LoadPopular()
    m.popularFailed = false
    m.task = CreateObject("roSGNode", "ApiTask")
    m.task.path = PopularPath()
    m.task.shape = "songs"
    m.task.ObserveField("result", "OnPopular")
    m.task.control = "RUN"
    ShowSection()
end sub

' Shows the Popular list, or says it couldn't be loaded
sub OnPopular()
    result = m.task.result
    m.popularFailed = result.status <> "ok"
    if not m.popularFailed then m.popular = result.data.songs
    if m.section = "Popular" then ShowSection()
    m.top.ready = true
end sub

' Shows the highlighted section on the right
sub ShowSection()
    m.heading.text = m.section
    m.settingsPanel.visible = m.section = "Settings"
    m.text.visible = m.section = "About" or m.section = "Account"
    m.heading.visible = m.section <> "Settings"
    m.songs.visible = not m.settingsPanel.visible and not m.text.visible
    m.hint.text = ""
    m.routes = []
    items = []
    library = m.account.library
    if m.section = "Popular"
        if m.popular <> invalid
            for each song in m.popular
                items.Push({ title: song.title, subtitle: song.artist })
                m.routes.Push(SongRoute(song))
            end for
        else if m.popularFailed
            m.songs.message = "Couldn't load the popular songs. Check the internet connection, then press OK to try again."
        else
            m.songs.message = "Loading..."
        end if
    else if m.section = "Favorites"
        m.songs.message = LibraryMessage("No favorites yet. Press * while a tab is open to add it.")
        for each index in SortedIndexes(library.favorites.entries, m.settings.sortFavorites)
            entry = library.favorites.entries[index]
            items.Push({ title: EntryTitle(entry), subtitle: entry.artist })
            m.routes.Push({ screen: "TabScreen", args: { tabId: entry.tabId } })
        end for
        if items.Count() > 1 then m.hint.text = "*: sort   Sorted by " + LCase(m.settings.sortFavorites)
    else if m.section = "Playlists"
        m.songs.message = LibraryMessage("No playlists yet. Press * to make one.")
        for each playlist in SortedPlaylists(library.playlists, m.settings.sortPlaylists)
            items.Push({ title: playlist.title, subtitle: SongCount(playlist) })
            m.routes.Push({ screen: "PlaylistScreen", args: { playlistId: playlist.id } })
        end for
        m.hint.text = "*: new playlist, sort"
    else if m.section = "Search"
        m.songs.message = "Press OK to search for a song or artist."
    else if m.section = "Account"
        m.text.text = AccountText()
    else if m.section = "Settings"
        m.settingsPanel.options = SettingRows(m.settings, m.account.state.pro)
    else
        m.text.text = AboutText()
    end if
    m.songs.items = items
end sub

' Says why favorites or playlists can't be shown, or else empty
function LibraryMessage(empty as string) as string
    if m.account.libraryStatus = "loading" then return "Loading..."
    if m.account.libraryStatus = "error" then return "Couldn't load what's in your account. Check the internet connection, then press OK to try again."
    return empty
end function

' Another menu entry was highlighted
sub OnMenuFocused()
    section = m.sections[m.menu.itemFocused]
    if section = m.section then return
    m.section = section
    ShowSection()
    ' to show what other devices changed meanwhile
    if section = "Favorites" or section = "Playlists" then m.account.CallFunc("Reload", invalid)
end sub

' OK on a menu entry: opens it, tries again if it failed, or moves to what it shows
sub OnMenuSelected()
    if m.section = "Search"
        m.top.navigate = { screen: "SearchScreen", args: {} }
    else if m.section = "Account"
        m.top.navigate = { screen: "AccountScreen", args: {} }
    else if m.section = "Popular" and m.popularFailed
        LoadPopular()
    else if (m.section = "Favorites" or m.section = "Playlists") and m.account.libraryStatus = "error"
        m.account.CallFunc("Reload", invalid)
    else
        FocusContent()
    end if
end sub

' Moves to what the section shows if there's anything to do there; whether it did
function FocusContent() as boolean
    if m.section = "Settings"
        m.settingsPanel.active = true
        m.settingsPanel.SetFocus(true)
    else if m.routes.Count() > 0
        m.songs.takeFocus = true
    else
        return false
    end if
    m.contentFocused = true
    return true
end function

' Moves back to the menu
sub FocusMenu()
    m.contentFocused = false
    m.settingsPanel.active = false
    m.menu.SetFocus(true)
end sub

' Opens what was picked
sub OnPicked()
    route = m.routes[m.songs.picked]
    if route <> invalid then m.top.navigate = route
end sub

' Changes a setting
sub OnSettingChange()
    change = m.settingsPanel.change
    if StepSetting(m.settings, change.id, change.step, m.account.state.pro) then SaveSettings(m.settings)
    ShowSection()
end sub

' The account, or its favorites and playlists, changed
sub OnAccountChange()
    if m.section = "Popular" or m.section = "Search" or m.section = "About" then return
    ShowSection()
    if m.contentFocused and m.top.visible and m.section <> "Settings" and m.routes.Count() = 0 then FocusMenu()
end sub

' Something that wasn't asked for on another screen went wrong
sub OnAccountAnswer()
    answer = m.account.answer
    if (answer.action = "saved" or answer.action = "signedOut") and m.top.visible then ShowMessage("Tabs Lite", [answer.message], ["OK"])
end sub

' The screen came to the front, perhaps after a favorite or a setting was changed
sub OnShown()
    m.settings = LoadSettings()
    if m.section <> "Popular" then ShowSection()
    if m.contentFocused and FocusContent() then return
    FocusMenu()
end sub

' Sorts, or for playlists offers to make one too
sub ShowListOptions()
    if m.section = "Favorites"
        SortNext()
    else if m.section = "Playlists"
        ShowMessage("Playlists", [], ["New playlist", "Sort differently", "Cancel"], "OnListOption")
    end if
end sub

' An option for playlists was picked
sub OnListOption()
    button = DialogButton()
    if button = 0 then AskForText("New playlist", [], "generic", "", "Create", "OnNewPlaylist")
    if button = 1 then SortNext()
end sub

' Makes the playlist named
sub OnNewPlaylist()
    title = DialogText().Trim()
    if DialogButton() <> 0 or title = "" then return
    problem = m.account.CallFunc("Create", { title: title })
    if problem <> "" then ShowMessage("New playlist", [problem], ["OK"])
end sub

' Sorts the list shown by the next name there is
sub SortNext()
    setting = "sortFavorites"
    names = SortNames()
    if m.section = "Playlists"
        setting = "sortPlaylists"
        names = PlaylistSortNames()
    end if
    index = 0
    for i = 0 to names.Count() - 1
        if names[i] = m.settings[setting] then index = i
    end for
    m.settings[setting] = names[(index + 1) mod names.Count()]
    SaveSettings(m.settings)
    ShowSection()
end sub

' Right moves from the menu to what's shown; left and Back move back
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "right" and not m.contentFocused then return FocusContent()
    if key = "options"
        ShowListOptions()
        return true
    end if
    if (key = "left" or key = "back") and m.contentFocused
        FocusMenu()
        return true
    end if
    return false
end function
