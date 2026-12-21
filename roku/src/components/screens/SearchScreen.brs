' Sets up the keyboard and an empty list
sub Init()
    m.keyboard = m.top.FindNode("keyboard")
    m.songs = m.top.FindNode("songs")
    m.pause = m.top.FindNode("pause")
    m.top.FindNode("heading").color = Theme().text
    m.found = []
    m.listFocused = false
    m.songs.message = StartMessage()
    m.keyboard.ObserveField("text", "OnText")
    m.pause.ObserveField("fire", "Search")
    m.songs.ObserveField("picked", "OnPicked")
    m.top.ObserveField("shown", "OnShown")
end sub

' What the empty list says before anything is typed
function StartMessage() as string
    return "Type or say a song, an artist, or a line of the lyrics."
end function

' Searches once typing pauses, since every search is a request
sub OnText()
    m.pause.control = "stop"
    m.pause.control = "start"
end sub

' Searches for what's typed
sub Search()
    query = m.keyboard.text.Trim()
    if m.task <> invalid
        ' an answer to what was typed before mustn't replace this one's
        m.task.UnobserveField("result")
        m.task.control = "STOP"
        m.task = invalid
    end if
    if Len(query) < 2
        ShowSongs([], StartMessage())
        return
    end if
    ShowSongs([], "Searching...")
    m.task = CreateObject("roSGNode", "ApiTask")
    m.task.path = SearchPath(query)
    m.task.shape = "songs"
    m.task.ObserveField("result", "OnResult")
    m.task.control = "RUN"
end sub

' Shows the songs found
sub OnResult()
    result = m.task.result
    if result.status = "ok"
        ShowSongs(result.data, "Nothing found.")
    else
        ShowSongs([], "Couldn't search. Check the internet connection, then change the search to try again.")
    end if
end sub

' Lists songs, or message if there are none
sub ShowSongs(songs as object, message as string)
    m.found = songs
    items = []
    for each song in songs
        items.Push({ title: song.title, subtitle: song.artist })
    end for
    m.songs.message = message
    m.songs.items = items
    if items.Count() = 0 and m.listFocused then FocusKeyboard()
end sub

' Moves to the keyboard
sub FocusKeyboard()
    m.listFocused = false
    m.keyboard.SetFocus(true)
end sub

' Opens the song picked
sub OnPicked()
    song = m.found[m.songs.picked]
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

' Right moves from the keyboard's edge to the songs; left and Back move back to it
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "right" and not m.listFocused and m.found.Count() > 0
        m.listFocused = true
        m.songs.takeFocus = true
        return true
    end if
    if (key = "left" or key = "back") and m.listFocused
        FocusKeyboard()
        return true
    end if
    return false
end function
