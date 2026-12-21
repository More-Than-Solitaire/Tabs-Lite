' Sets up the screen, empty until args is set
sub Init()
    m.title = m.top.FindNode("title")
    m.artist = m.top.FindNode("artist")
    m.versions = m.top.FindNode("versions")
    m.title.color = Theme().accent
    m.artist.color = Theme().text
    m.song = invalid
    m.top.focusable = true
    m.versions.ObserveField("picked", "OnPicked")
    m.top.ObserveField("args", "OnArgs")
    m.top.ObserveField("shown", "OnShown")
end sub

' Shows the song, looking its versions up if they weren't passed
sub OnArgs()
    m.title.text = m.top.args.title
    m.artist.text = m.top.args.artist
    if m.top.args.versions <> invalid
        ShowSong(m.top.args)
        return
    end if
    m.versions.message = "Loading..."
    m.task = CreateObject("roSGNode", "ApiTask")
    m.task.path = SearchPath(m.top.args.title, m.top.args.artist, KindFilters()[0].kinds, 1)
    m.task.shape = "songs"
    m.task.ObserveField("result", "OnFound")
    m.task.control = "RUN"
end sub

' Picks the song out of the ones found
sub OnFound()
    result = m.task.result
    m.versions.message = "Couldn't load the versions. Check the internet connection, then go back and try again."
    if result.status <> "ok" then return
    m.versions.message = "There are no other versions."
    for each song in result.data.songs
        if song.id = m.top.args.id then ShowSong(song)
    end for
    if m.top.visible then OnShown()
end sub

' Lists a song's versions
sub ShowSong(song as object)
    m.song = song
    items = []
    for each version in song.versions
        items.Push({ title: version.label, subtitle: "" })
    end for
    m.versions.items = items
end sub

' Opens the version picked
sub OnPicked()
    version = m.song.versions[m.versions.picked]
    if version <> invalid then m.top.navigate = { screen: "TabScreen", args: { tabId: version.id } }
end sub

' The screen came to the front
sub OnShown()
    if m.song <> invalid
        m.versions.takeFocus = true
    else
        m.top.SetFocus(true)
    end if
end sub
