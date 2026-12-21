' Watches for the end of the list coming near
sub Init()
    m.top.songs = []
    m.hasMore = false
    m.page = 0
    m.top.ObserveField("focused", "OnFocused")
end sub

' Stops the request that's under way: its answer mustn't show up later
sub StopRequest()
    if m.task = invalid then return
    m.task.UnobserveField("result")
    m.task.control = "STOP"
    m.task = invalid
end sub

' Shows message and no songs
sub Clear(message as string)
    StopRequest()
    m.hasMore = false
    m.top.songs = []
    m.top.message = message
    m.top.items = []
end sub

' Searches from the first page
sub Search()
    Clear("Searching...")
    m.page = 0
    LoadPage()
end sub

' Loads the next page
sub LoadPage()
    query = m.top.query
    m.task = CreateObject("roSGNode", "ApiTask")
    m.task.path = SearchPath(query.text, query.artist, query.kinds, m.page + 1)
    m.task.shape = "songs"
    m.task.ObserveField("result", "OnPage")
    m.task.control = "RUN"
end sub

' Adds the page's songs
sub OnPage()
    result = m.task.result
    m.task = invalid
    if result.status <> "ok"
        ' with songs listed, reaching the end again tries again
        if m.page = 0 then m.top.message = "Couldn't search. Check the internet connection, then try again."
        return
    end if
    m.page = m.page + 1
    m.hasMore = result.data.hasMore
    songs = m.top.songs
    songs.Append(result.data.songs)
    m.top.songs = songs
    m.top.message = m.top.query.empty
    items = []
    for each song in songs
        items.Push({ title: song.title, subtitle: song.artist })
    end for
    m.top.items = items
end sub

' Loads more once the highlight is near the end
sub OnFocused()
    if m.hasMore and m.task = invalid and m.top.focused >= m.top.songs.Count() - 6 then LoadPage()
end sub
