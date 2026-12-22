' Sets up the screen, empty until args is set
sub Init()
    m.songs = m.top.FindNode("songs")
    m.top.FindNode("artist").color = Theme().accent
    m.top.focusable = true
    m.songs.ObserveField("picked", "OnPicked")
    m.songs.ObserveField("items", "OnShown")
    m.top.ObserveField("args", "ShowArtist")
    m.top.ObserveField("shown", "OnShown")
end sub

' Lists the artist's songs
sub ShowArtist()
    m.top.FindNode("artist").text = m.top.args.artist
    m.songs.query = { text: "", artist: m.top.args.artist, kinds: KindFilters()[0].kinds, empty: "Nothing found." }
end sub

' Opens the song picked
sub OnPicked()
    song = m.songs.songs[m.songs.picked]
    if song <> invalid then m.top.navigate = SongRoute(song)
end sub

' The screen came to the front, or its songs arrived
sub OnShown()
    if not m.top.visible then return
    if m.songs.songs.Count() > 0
        if not m.songs.IsInFocusChain() then m.songs.takeFocus = true
    else
        m.top.SetFocus(true)
    end if
end sub
