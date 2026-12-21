' Sets up the screen, empty until args is set
sub Init()
    m.title = m.top.FindNode("title")
    m.artist = m.top.FindNode("artist")
    m.versions = m.top.FindNode("versions")
    m.title.color = Theme().accent
    m.artist.color = Theme().text
    m.versions.ObserveField("picked", "OnPicked")
    m.top.ObserveField("args", "ShowSong")
    m.top.ObserveField("shown", "OnShown")
end sub

' Lists the song's versions
sub ShowSong()
    m.title.text = m.top.args.title
    m.artist.text = m.top.args.artist
    items = []
    for each version in m.top.args.versions
        items.Push({ title: version.label, subtitle: "" })
    end for
    m.versions.items = items
end sub

' Opens the version picked
sub OnPicked()
    version = m.top.args.versions[m.versions.picked]
    if version <> invalid then m.top.navigate = { screen: "TabScreen", args: { tabId: version.id } }
end sub

' The screen came to the front
sub OnShown()
    m.versions.takeFocus = true
end sub
