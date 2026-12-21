' Tests of reading the API's answers, favorites and settings

sub TestReadSongs()
    json = ParseJson("{""songs"":[{""song_name"":""Hallelujah"",""artist_name"":""Jeff Buckley"",""versions"":[{""id"":""7567-27336"",""type"":""Chords"",""version"":1,""votes"":5857,""rating"":4.84841,""part"":""""}]},{""song_name"":""Empty"",""versions"":[]}]}")
    songs = ReadSongs(json)
    Check(songs.Count(), 1)
    Check(songs[0].title, "Hallelujah")
    Check(songs[0].versions, [{ id: "7567-27336", label: "Chords, version 1 (rated 4.8 by 5,857)" }])
    Check(SongRoute(songs[0]).screen, "TabScreen")
    Check(ReadSongs(invalid), [])
    Check(ReadSongs({ error: "down" }), [])
end sub

sub TestReadTab()
    song = ReadTab(ParseJson("{""tabs"":[{""id"":""7567-1"",""song_name"":""Wonderwall"",""artist_name"":""Oasis"",""type"":""Chords"",""capo"":2,""tuning"":""E A D G B E"",""tonality_name"":""F#m"",""content"":""x""}]}"))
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
    Check(SearchPath(" rock & roll "), "/search?page=1&kinds=Chords%2CTabs%2CUkulele%2CBass&q=rock%20%26%20roll")
end sub

sub TestFavorites()
    Check(LoadFavorites(), [])
    Check(SaveFavorites([{ id: "7567-1", title: "A", artist: "B", type: "Chords", transpose: 2 }]), true)
    Check(LoadFavorites()[0].transpose, 2)
    Check(FindFavorite(LoadFavorites(), "7567-1"), 0)
    Check(FindFavorite(LoadFavorites(), "7567-2"), -1)

    ' too many to fit are refused, and the ones saved stay
    many = []
    for i = 1 to 300
        many.Push({ id: "7567-" + i.ToStr(), title: "A song with a rather long title", artist: "Somebody", type: "Chords", transpose: 0 })
    end for
    Check(SaveFavorites(many), false)
    Check(LoadFavorites().Count(), 1)
end sub

sub TestSettings()
    Check(LoadSettings().fontSize, 32)
    SaveSettings({ fontSize: 40, speed: 7, useFlats: true })
    settings = LoadSettings()
    Check([settings.fontSize, settings.speed, settings.useFlats], [40, 7, true])
    SaveSettings({ fontSize: 4000, speed: 70, useFlats: false })
    settings = LoadSettings()
    Check([settings.fontSize, settings.speed, settings.useFlats], [32, 5, false])
end sub

sub TestAutoscrollSpeed()
    ' the Android TV app's default speed: 15 ms per 1/2.75 dp, at 2 pixels per dp
    Check(Int(AutoscrollPixelsPerSecond(5) * 10 + 0.5), 485)
    Check(AutoscrollPixelsPerSecond(1) < AutoscrollPixelsPerSecond(9), true)
end sub
