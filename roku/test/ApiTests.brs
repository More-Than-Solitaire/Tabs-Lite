' Tests of reading the API's answers, the library, accounts and settings

sub TestReadSongs()
    json = ReadJson("{""songs"":[{""song_name"":""Hallelujah"",""artist_name"":""Jeff Buckley"",""versions"":[{""id"":""7567-27336"",""type"":""Chords"",""version"":1,""votes"":5857,""rating"":4.84841,""part"":""""}]},{""song_name"":""Empty"",""versions"":[]}]}")
    songs = ReadSongs(json)
    Check(songs.Count(), 1)
    Check(songs[0].title, "Hallelujah")
    Check(songs[0].versions, [{ id: "7567-27336", label: "Chords, version 1 (rated 4.8 by 5,857)" }])
    Check(SongRoute(songs[0]).screen, "TabScreen")
    Check(ReadSongs(invalid), [])
    Check(ReadSongs({ error: "down" }), [])
end sub

sub TestReadTab()
    song = ReadTab(ReadJson("{""tabs"":[{""id"":""7567-1"",""song_name"":""Wonderwall"",""artist_name"":""Oasis"",""type"":""Chords"",""capo"":2,""tuning"":""E A D G B E"",""tonality_name"":""F#m"",""content"":""x""}]}"))
    Check(song.info, "Chords   Capo 2   Tuning E A D G B E   Key F#m")
    Check(ReadTab({ tabs: [] }), invalid)
    Check(ReadTab({ tabs: [{ id: "7567-1", content: "" }] }), invalid)
end sub

sub TestTabIds()
    Check(IsTabId("7567-39144"), true)
    Check(IsTabId("a,b"), false)
    Check(IsTabId("../songs/1"), false)
    Check(IsTabId(""), false)
    Check(IsTabId(invalid), false)
end sub

sub TestSearchPath()
    Check(SearchPath(" rock & roll ", "", "Chords,Tabs", 2), "/search?page=2&kinds=Chords%2CTabs&q=rock%20%26%20roll")
    Check(SearchPath("", "AC/DC", "Bass", 1), "/search?page=1&kinds=Bass&q=&artist=AC%2FDC")
end sub

' An entry for a tab, added at a time in milliseconds
function TestEntry(tabId as string, song = "" as string, artist = "" as string, dateAdded = "1000" as string) as object
    return { tabId: tabId, transpose: 0, dateAdded: dateAdded, song: song, artist: artist }
end function

' The IDs of a playlist's tabs in order, as text
function TabIds(playlist as object) as string
    ids = []
    for each entry in playlist.entries
        ids.Push(entry.tabId)
    end for
    return ids.Join(" ")
end function

sub TestChangePlaylist()
    playlist = { id: "p", title: "Set", entries: [TestEntry("a"), TestEntry("b"), TestEntry("a")] }
    Check(ChangePlaylist(playlist, { op: "add", entry: TestEntry("c") }), true)
    Check(ChangePlaylist(playlist, { op: "move", tabId: "a", index: 2, by: -1 }), true)
    Check(TabIds(playlist), "a a b c")
    Check(ChangePlaylist(playlist, { op: "remove", tabId: "a", index: 1 }), true)
    Check(TabIds(playlist), "a b c")
    ' the playlist was changed on another device meanwhile: it's the tab that counts, not the place
    Check(ChangePlaylist(playlist, { op: "transpose", tabId: "c", index: 0, value: 3 }), true)
    Check(playlist.entries[2].transpose, 3)
    Check(ChangePlaylist(playlist, { op: "remove", tabId: "gone", index: 0 }), false)
    Check(ChangePlaylist(playlist, { op: "move", tabId: "c", index: 2, by: 1 }), false)
    Check(ChangePlaylist(playlist, { op: "rename", title: "Gig" }), true)
    Check([playlist.title, TabIds(playlist)], ["Gig", "a b c"])
end sub

sub TestSorting()
    entries = [TestEntry("1", "Yesterday", "Beatles", "900"), TestEntry("2", "alone", "Heart", "1000"), TestEntry("3", "Zombie", "Cranberries", "1000")]
    Check(SortedIndexes(entries, "Date added"), [2, 1, 0])
    Check(SortedIndexes(entries, "Title"), [1, 0, 2])
    Check(SortedIndexes(entries, "Artist"), [0, 2, 1])
    Check(SortedPlaylists([{ title: "b", dateCreated: "2" }, { title: "A", dateCreated: "1" }], "Title")[0].title, "A")
end sub

sub TestPlaylistDocument()
    playlist = { id: "p", title: "Set", description: "d", dateCreated: "1700000000000", entries: [TestEntry("7567-1", "Song", "Artist", "1700000000123")] }
    fields = PlaylistFields(playlist, "uid")
    Check(ReadPlaylist("p", ReadJson(FormatJson(fields))), playlist)
    ' the names other devices look for, in their case
    json = FormatJson(fields)
    for each name in ["ownerUid", "dateCreated", "tabId", "dateAdded", "songName", "artistName", "integerValue", "arrayValue", "mapValue"]
        Check(Instr(1, json, Chr(34) + name + Chr(34)) > 0, true)
    end for
    ' dates stored as decimals, as some clients do
    Check(FieldInteger({ doubleValue: 1700000000123 }), "1700000000123")
    Check(PlaylistFields(EmptyLibrary().favorites, "uid").title.stringValue, "")
end sub

sub TestLocalLibrary()
    Check(LoadLocalLibrary(), EmptyLibrary())
    library = EmptyLibrary()
    library.favorites.entries.Push(TestEntry("7567-1"))
    Check(SaveLocalLibrary(library), true)
    Check(TabIds(LoadLocalLibrary().favorites), "7567-1")
    ' too many to fit are refused, and the ones saved stay
    for i = 1 to 300
        library.favorites.entries.Push(TestEntry("7567-" + i.ToStr(), "A song with a rather long title", "Somebody"))
    end for
    Check(SaveLocalLibrary(library), false)
    Check(LoadLocalLibrary().favorites.entries.Count(), 1)
end sub

sub TestEntitlement()
    now = "2026-12-21T12:00:00Z"
    fields = ReadJson("{""active"":{""booleanValue"":true},""expiresAt"":{""timestampValue"":""2027-06-30T01:02:03.5Z""},""sources"":{""mapValue"":{""fields"":{""roku"":{}}}}}")
    found = ReadEntitlement(fields, now)
    Check([found.pro, found.until, found.onRoku], [true, "2027-06-30", true])
    fields.expiresAt.timestampValue = "2026-12-21T11:59:59Z"
    Check(ReadEntitlement(fields, now).pro, false)
    ' given for good
    fields.expiresAt.timestampValue = "9999-12-31T00:00:00Z"
    found = ReadEntitlement(fields, now)
    Check([found.pro, found.until], [true, ""])
    fields.active.booleanValue = false
    Check(ReadEntitlement(fields, now).pro, false)
    Check(ReadEntitlement({}, now).pro, false)
end sub

sub TestAuthErrors()
    Check(Instr(1, AuthErrorText({ code: 0 }), "internet") > 0, true)
    Check(Instr(1, AuthErrorText({ code: 400, json: { error: { message: "WEAK_PASSWORD : Password should be longer" } } }), "longer") > 0, true)
    Check(AuthErrorText({ code: 500, json: invalid }), "Something went wrong. Try again later.")
end sub

sub TestPrivateTab()
    doc = ReadJson("{""name"":""projects/p/databases/(default)/documents/tabs/abc"",""fields"":{""song_name"":{""stringValue"":""Mine""},""content"":{""stringValue"":""x""},""capo"":{""integerValue"":""2""},""readers"":{""arrayValue"":{}}}}")
    song = ReadTab(AsApiTab(doc))
    Check([song.id, song.title, song.info], ["abc", "Mine", "Tab   Capo 2"])
end sub

sub TestSettings()
    Check(LoadSettings(), DefaultSettings())
    settings = DefaultSettings()
    settings.fontSize = 40
    settings.useFlats = true
    settings.notation = "german"
    SaveSettings(settings)
    ' setting a value changes the case of its name, which doesn't matter
    Check(LCase(FormatJson(LoadSettings())), LCase(FormatJson(settings)))
    ' values out of range, or of the wrong type, are as if they weren't saved
    settings.fontSize = 4000
    settings.speed = "fast"
    SaveSettings(settings)
    Check([LoadSettings().fontSize, LoadSettings().speed, LoadSettings().useFlats], [32, 5, true])
end sub

sub TestAutoscrollSpeed()
    ' the Android TV app's default speed: 15 ms per 1/2.75 dp, at 2 pixels per dp
    Check(Int(AutoscrollPixelsPerSecond(5) * 10 + 0.5), 485)
    Check(AutoscrollPixelsPerSecond(1) < AutoscrollPixelsPerSecond(9), true)
end sub
