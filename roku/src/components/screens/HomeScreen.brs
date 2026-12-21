' Sets up the menu and starts loading Popular
sub Init()
    m.menu = m.top.FindNode("menu")
    m.heading = m.top.FindNode("heading")
    m.songs = m.top.FindNode("songs")
    m.about = m.top.FindNode("about")
    colors = Theme()
    m.top.FindNode("logo").color = colors.accent
    m.heading.color = colors.text
    m.about.color = colors.text
    m.menu.color = colors.muted
    m.menu.focusedColor = colors.text

    m.sections = ["Popular", "Favorites", "Search", "About"]
    content = CreateObject("roSGNode", "ContentNode")
    for each section in m.sections
        content.CreateChild("ContentNode").title = section
    end for
    m.menu.content = content
    m.section = "Popular"
    m.popular = invalid
    m.listFocused = false

    m.about.text = AboutText()
    m.menu.ObserveField("itemFocused", "OnMenuFocused")
    m.menu.ObserveField("itemSelected", "OnMenuSelected")
    m.songs.ObserveField("picked", "OnPicked")
    m.top.ObserveField("shown", "OnShown")
    ShowSection()
    LoadPopular()
end sub

' What About says
function AboutText() as string
    info = CreateObject("roAppInfo")
    breaks = Chr(10) + Chr(10)
    text = "Tabs Lite " + info.GetVersion() + breaks
    text = text + "Guitar, bass and ukulele tabs and chords, free and without ads. Favorites are kept on this device." + breaks
    text = text + "While a tab is open: up and down scroll, play/pause starts and stops autoscroll, left and right change its speed, and * opens the options, where you can transpose the tab." + breaks
    return text + "Questions or problems: support@tabslite.com" + Chr(10) + "Privacy policy: tabslite.com/privacy"
end function

' Loads the Popular list
sub LoadPopular()
    m.songs.message = "Loading..."
    m.task = CreateObject("roSGNode", "ApiTask")
    m.task.path = PopularPath()
    m.task.shape = "songs"
    m.task.ObserveField("result", "OnPopular")
    m.task.control = "RUN"
end sub

' Shows the Popular list, or says it couldn't be loaded
sub OnPopular()
    result = m.task.result
    m.popularFailed = result.status <> "ok"
    if not m.popularFailed then m.popular = result.data
    if m.section = "Popular" then ShowSection()
    m.top.ready = true
end sub

' Shows the highlighted section's list on the right
sub ShowSection()
    m.heading.text = m.section
    isAbout = m.section = "About"
    m.about.visible = isAbout
    m.songs.visible = not isAbout
    m.shownSongs = []
    if m.section = "Popular"
        if m.popular <> invalid then m.shownSongs = m.popular
        if m.popularFailed = true and m.popular = invalid then m.songs.message = "Couldn't load the popular songs. Check the internet connection, then press OK to try again."
        ShowSongs()
    else if m.section = "Favorites"
        for each favorite in LoadFavorites()
            m.shownSongs.Push({ title: favorite.title, artist: favorite.artist, favorite: favorite })
        end for
        m.songs.message = "No favorites yet. Press * while a tab is open to add it."
        ShowSongs()
    else if m.section = "Search"
        m.songs.message = "Press OK to search for a song or artist."
        ShowSongs()
    end if
end sub

' Lists shownSongs
sub ShowSongs()
    items = []
    for each song in m.shownSongs
        items.Push({ title: song.title, subtitle: song.artist })
    end for
    m.songs.items = items
end sub

' Another menu entry was highlighted
sub OnMenuFocused()
    section = m.sections[m.menu.itemFocused]
    if section = m.section then return
    m.section = section
    ShowSection()
end sub

' OK on a menu entry: opens Search, tries Popular again if it failed, or moves to the list
sub OnMenuSelected()
    if m.section = "Search"
        m.top.navigate = { screen: "SearchScreen", args: {} }
    else if m.section = "Popular" and m.popular = invalid
        if m.popularFailed = true
            m.popularFailed = false
            LoadPopular()
        end if
    else
        FocusList()
    end if
end sub

' Moves to the list if it has anything; whether it did
function FocusList() as boolean
    if m.section = "About" or m.shownSongs.Count() = 0 then return false
    m.listFocused = true
    m.songs.takeFocus = true
    return true
end function

' Opens the song picked
sub OnPicked()
    song = m.shownSongs[m.songs.picked]
    if song = invalid then return
    if song.favorite <> invalid
        m.top.navigate = { screen: "TabScreen", args: { tabId: song.favorite.id } }
    else
        m.top.navigate = SongRoute(song)
    end if
end sub

' The screen came to the front, perhaps after a favorite was added or removed
sub OnShown()
    if m.section = "Favorites" then ShowSection()
    if m.listFocused and FocusList() then return
    m.listFocused = false
    m.menu.SetFocus(true)
end sub

' Right moves from the menu to the list; left and Back move from the list to the menu
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "right" and not m.listFocused then return FocusList()
    if (key = "left" or key = "back") and m.listFocused
        m.listFocused = false
        m.menu.SetFocus(true)
        return true
    end if
    return false
end function
