' Lists the playlists there are
sub Init()
    m.list = m.top.FindNode("playlists")
    m.top.FindNode("heading").color = Theme().accent
    m.top.FindNode("song").color = Theme().text
    m.account = m.global.account
    m.list.ObserveField("picked", "OnPicked")
    m.account.ObserveField("library", "ShowPlaylists")
    m.top.ObserveField("args", "ShowSong")
    m.top.ObserveField("shown", "OnShown")
    ShowPlaylists()
end sub

' Says which song is added
sub ShowSong()
    m.top.FindNode("song").text = EntryTitle(m.top.args.entry)
end sub

' Lists a new playlist, then the ones there are by title
sub ShowPlaylists()
    m.playlists = SortedPlaylists(m.account.library.playlists, "Title")
    items = [{ title: "New playlist", subtitle: "" }]
    for each playlist in m.playlists
        items.Push({ title: playlist.title, subtitle: SongCount(playlist) })
    end for
    m.list.items = items
end sub

' Adds the song to the playlist picked, or asks what to call a new one
sub OnPicked()
    if m.list.picked = 0
        AskForText("New playlist", [], "generic", "", "Create", "OnNewPlaylist")
        return
    end if
    playlist = m.playlists[m.list.picked - 1]
    if playlist <> invalid then Finish(m.account.CallFunc("Edit", { playlistId: playlist.id, change: { op: "add", entry: m.top.args.entry } }))
end sub

' Makes a playlist of the song
sub OnNewPlaylist()
    title = DialogText().Trim()
    if DialogButton() = 0 and title <> "" then Finish(m.account.CallFunc("Create", { title: title, entry: m.top.args.entry }))
end sub

' Goes back to the tab, or says why the song couldn't be added
sub Finish(problem as string)
    if problem = ""
        m.top.finished = true
    else
        ShowMessage("Add to playlist", [problem], ["OK"])
    end if
end sub

' The screen came to the front
sub OnShown()
    m.list.takeFocus = true
end sub
