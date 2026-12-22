' Sets up the keyboard and an empty list
sub Init()
    m.keyboard = m.top.FindNode("keyboard")
    m.songs = m.top.FindNode("songs")
    m.hint = m.top.FindNode("hint")
    m.pause = m.top.FindNode("pause")
    m.top.FindNode("heading").color = Theme().text
    m.hint.color = Theme().muted
    m.kind = 0
    m.listFocused = false
    ShowKind()
    m.songs.CallFunc("Clear", StartMessage())
    m.keyboard.ObserveField("text", "OnText")
    m.pause.ObserveField("fire", "Search")
    m.songs.ObserveField("picked", "OnPicked")
    m.songs.ObserveField("songs", "OnSongs")
    m.top.ObserveField("shown", "OnShown")
end sub

' What the empty list says before anything is typed
function StartMessage() as string
    return "Type or say a song, an artist, or a line of the lyrics."
end function

' Says which kind of tab is searched for
sub ShowKind()
    m.hint.text = "*: kind of tab   " + KindFilters()[m.kind].label
end sub

' Searches once typing pauses, since every search is a request
sub OnText()
    m.pause.control = "stop"
    m.pause.control = "start"
end sub

' Searches for what's typed
sub Search()
    query = m.keyboard.text.Trim()
    if Len(query) < 2
        m.songs.CallFunc("Clear", StartMessage())
    else
        m.songs.query = { text: query, artist: "", kinds: KindFilters()[m.kind].kinds, empty: "Nothing found." }
    end if
end sub

' The songs found changed: with none, there's nothing in the list to stay on
sub OnSongs()
    if m.songs.songs.Count() = 0 and m.listFocused then FocusKeyboard()
end sub

' Moves to the keyboard
sub FocusKeyboard()
    m.listFocused = false
    m.keyboard.SetFocus(true)
end sub

' Opens the song picked
sub OnPicked()
    song = m.songs.songs[m.songs.picked]
    if song <> invalid then m.top.navigate = SongRoute(song)
end sub

' The screen came to the front
sub OnShown()
    if m.listFocused
        m.songs.takeFocus = true
    else
        FocusKeyboard()
    end if
end sub

' Right moves from the keyboard's edge to the songs; left and Back move back to it; * searches for another kind of tab
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "right" and not m.listFocused and m.songs.songs.Count() > 0
        m.listFocused = true
        m.songs.takeFocus = true
        return true
    end if
    if key = "options"
        m.kind = (m.kind + 1) mod KindFilters().Count()
        ShowKind()
        Search()
        return true
    end if
    if (key = "left" or key = "back") and m.listFocused
        FocusKeyboard()
        return true
    end if
    return false
end function
