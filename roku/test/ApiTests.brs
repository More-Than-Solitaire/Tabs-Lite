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
    playlist = { id: "p", title: "Set", description: "d", dateCreated: "1700000000000", shared: "", entries: [TestEntry("7567-1", "Song", "Artist", "1700000000123")] }
    fields = PlaylistFields(playlist, "uid")
    Check(ReadPlaylist("p", ReadJson(FormatJson(fields))), playlist)
    fields.visibility = { stringValue: "link" }
    Check(SongCount(ReadPlaylist("p", fields)), "1 song, shared with a link")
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
    settings.speed = 5.2
    SaveSettings(settings)
    ' setting a value changes the case of its name, which doesn't matter
    Check(LCase(FormatJson(LoadSettings())), LCase(FormatJson(settings)))
    ' values out of range, or of the wrong type, are as if they weren't saved
    settings.fontSize = 4000
    settings.speed = "fast"
    SaveSettings(settings)
    Check([LoadSettings().fontSize, LoadSettings().speed, LoadSettings().useFlats], [32, 5, true])
    ' versions before the smaller steps saved whole numbers
    settings.speed = 7
    SaveSettings(settings)
    Check(SpeedText(LoadSettings().speed), "7")
end sub

sub TestAutoscrollSpeed()
    ' the Android TV app's default speed: 17.2 ms per 1/2.75 dp, at 2 pixels per dp
    Check(Int(AutoscrollPixelsPerSecond(5) * 10 + 0.5), 423)
    Check(AutoscrollPixelsPerSecond(1) < AutoscrollPixelsPerSecond(9), true)
    ' the steps of the apps' AutoscrollDelayTest, on a scale to 10
    Check([SpeedText(SpeedStep(5.23, 1)), SpeedText(SpeedStep(5, -1)), SpeedText(SpeedStep(9.9, 1)), SpeedText(SpeedStep(0, -1))], ["5.4", "4.8", "10", "0"])
    settings = DefaultSettings()
    Check([StepSetting(settings, "speed", 1, false), SpeedText(settings.speed)], [true, "5.2"])
    settings.speed = 10
    Check(StepSetting(settings, "speed", 1, false), false)
end sub

sub TestSortedSongs()
    songs = [{ title: "b", artist: "x" }, { title: "a", artist: "y" }]
    Check([SortedSongs(songs, "Title")[0].title, SortedSongs(songs, "Artist")[0].title, SortedSongs(songs, "Popularity")[0].title], ["a", "b", "b"])
end sub

sub TestCastCommands()
    prefix = "{""v"":1,""message"":{""type"":""com.gbros.tabslite.data.cast.CastCommand."
    open = ReadCastCommand(prefix + "OpenTab"",""tabId"":""7567-1"",""transpose"":2,""useFlats"":null}}")
    Check([open.type, open.tabId, open.transpose], ["OpenTab", "7567-1", 2])
    Check(ReadCastCommand(prefix + "OpenTab"",""tabId"":""a,b""}}"), invalid)
    Check(ReadCastCommand(prefix + "FromTheFuture""}}"), invalid)
    Check(ReadCastCommand(prefix.Replace(":1,", ":2,") + "Stop""}}"), invalid)
    Check(ReadCastCommand("nonsense"), invalid)
    Check(ReadCastCommand("[1]"), invalid)
end sub

sub TestCastState()
    state = EmptyCastState()
    state.tabId = "7567-1"
    state.title = "D" + Chr(233) + "j" + Chr(224) + " vu"
    line = CastStateLine(state)
    ' names in their case, and nothing outside ASCII, which could be cut in half on its way
    Check([Instr(1, line, """fontSizeSp""") > 0, Instr(1, line, """type"":""com.gbros.tabslite.data.cast.CastTvMessage.State""") > 0, Instr(1, line, Chr(233))], [true, true, 0])
    Check(ReadJson(line).message.title, state.title)
    Check(ReadJson(CastReplacedLine()).message.type, "com.gbros.tabslite.data.cast.CastTvMessage.Replaced")
end sub

sub TestQr()
    Check(QrMatrix(String(135, "a")), invalid)
    ' the codewords of the standard's worked example of version 1 and 7 bytes of correction, as other encoders make them
    grid = QrMatrix("https://tabslite.com")
    Check([grid.Count(), grid[0][0], grid[7][7], grid[6][8], grid[grid.Count() - 8][8]], [25, 1, 0, 1, 1])
    Check(QrMatrix(String(113, "a")).Count(), 41)
end sub

' A string's sound: a tone with overtones that dies away, as 16-bit samples 16000 a second
function PluckedString(hz as float, overtone as float) as object
    bytes = CreateObject("roByteArray")
    for i = 0 to 3199
        angle = 2 * 3.14159265 * hz * i / 16000
        value = Int(9000 * (Sin(angle) + overtone * Sin(2 * angle) + 0.4 * Sin(3 * angle)) * Exp(-i / 6000))
        if value < 0 then value = value + 65536
        bytes.Push(value mod 256)
        bytes.Push(value \ 256)
    end for
    return bytes
end function

sub TestFindPitch()
    for each hz in [30.87, 41.2, 82.41, 110, 146.83, 196, 246.94, 329.63, 440, 659.26]
        ' low strings often sound stronger an octave up
        samples = []
        AddSamples(samples, PluckedString(hz, 1.2), 4)
        pitch = FindPitch(samples, 4000)
        cents = 1200 * Log(pitch.hz / hz) / Log(2)
        if Abs(cents) > 3 then Check(hz.ToStr() + " Hz heard as " + pitch.hz.ToStr(), "within 3 cents")
    end for
    silence = []
    noise = []
    for i = 1 to 800
        silence.Push(0.0001)
        noise.Push(Rnd(0) - 0.5)
    end for
    Check(FindPitch(silence, 4000), invalid)
    heard = FindPitch(noise, 4000)
    Check(heard = invalid or heard.clarity < 0.85, true)
end sub

sub TestTrackPitch()
    tracker = {}
    strings = TunerChoice("guitar_standard", false).tuning.strings
    reading = TrackPitch(tracker, { hz: 80, clarity: 0.99 }, strings, 440)
    Check([reading.target, reading.string, reading.cents < -40, reading.inTune], [40, 0, true, false])
    for i = 1 to 8
        reading = TrackPitch(tracker, { hz: 82.41, clarity: 0.99 }, strings, 440)
    end for
    Check([reading.string, reading.inTune], [0, true])
    Check(TrackPitch(tracker, { hz: 82.41, clarity: 0.3 }, strings, 440), invalid)
    Check(TrackPitch({}, { hz: 440, clarity: 1 }, [], 440).target, 69)
    Check([NoteWithOctave(40, false, "english"), NoteWithOctave(58, true, "english"), NoteWithOctave(40, false, "solfege")], ["E2", "Bb3", "Mi2"])
end sub

sub TestTunerChoice()
    Check(TunerChoice("guitar_open_g", true).tuning.name, "Open G")
    Check(TunerChoice("guitar_open_g", false).tuning.name, "Standard")
    Check(TunerChoice("bass_drop_c", false).instrument.id, "Bass")
    Check(TunerChoice("violin_standard", false).instrument.id, "Guitar")
    Check(TunerChoice("gone", true).tuning.id, "guitar_standard")
end sub
