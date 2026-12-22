' Favorites and playlists: a library is {favorites, playlists}, favorites being a playlist and playlists an array of them.
' A playlist is {id, title, description, dateCreated, entries}, with shared (see SharedAs) if it's in an account, and an entry {tabId, transpose, dateAdded, song, artist}.
' Dates are epoch milliseconds as text, since they're too long for this language's usual numbers.

' The ID of Favorites here, whatever its ID in an account
function FavoritesId() as string
    return "favorites"
end function

' A library with nothing in it
function EmptyLibrary() as object
    return { favorites: { id: FavoritesId(), title: "Favorites", description: "", dateCreated: "0", entries: [] }, playlists: [] }
end function

' Now, as the library keeps dates
function NowMillis() as string
    return CreateObject("roDateTime").AsSeconds().ToStr() + "000"
end function

' A new playlist ID: 32 random hex characters, the only shape accounts accept
function NewPlaylistId() as string
    return LCase(CreateObject("roDeviceInfo").GetRandomUuid().Replace("-", ""))
end function

' An entry for a tab from ReadTab
function NewEntry(song as object, transpose as integer) as object
    return { tabId: song.id, transpose: transpose, dateAdded: NowMillis(), song: song.title, artist: song.artist }
end function

' The playlist with that ID, or invalid
function FindPlaylist(library as object, id as string) as object
    if id = FavoritesId() then return library.favorites
    for each playlist in library.playlists
        if playlist.id = id then return playlist
    end for
    return invalid
end function

' The position of a tab's first entry, or -1
function FindEntry(playlist as object, tabId as string) as integer
    for i = 0 to playlist.entries.Count() - 1
        if playlist.entries[i].tabId = tabId then return i
    end for
    return -1
end function

' Makes a change in playlist; false if it no longer applies, as when the playlist was changed on another device. A change is
' one of {op: "add", entry}, {op: "remove", tabId, index}, {op: "move", tabId, index, by}, {op: "transpose", tabId, index,
' value}, {op: "rename", title} and {op: "describe", description}; index is where the entry was, in case the tab is there twice.
function ChangePlaylist(playlist as object, change as object) as boolean
    if change.op = "add"
        playlist.entries.Push(change.entry)
        return true
    else if change.op = "rename"
        playlist.title = change.title
        return true
    else if change.op = "describe"
        playlist.description = change.description
        return true
    end if

    index = change.index
    entry = playlist.entries[index]
    if entry = invalid or entry.tabId <> change.tabId then index = FindEntry(playlist, change.tabId)
    if index < 0 then return false
    if change.op = "remove"
        playlist.entries.Delete(index)
        return true
    else if change.op = "transpose"
        playlist.entries[index].transpose = change.value
        return true
    end if
    other = index + change.by
    if other < 0 or other >= playlist.entries.Count() then return false
    entry = playlist.entries[index]
    playlist.entries[index] = playlist.entries[other]
    playlist.entries[other] = entry
    return true
end function

' What an entry is listed as; its name may still be on its way
function EntryTitle(entry as object) as string
    if entry.song = "" then return "Tab " + entry.tabId
    return entry.song
end function

' How many songs a playlist has and how it's shared, as text
function SongCount(playlist as object) as string
    count = playlist.entries.Count().ToStr() + " songs"
    if playlist.entries.Count() = 1 then count = "1 song"
    if playlist.shared = "link" then return count + ", shared with a link"
    if playlist.shared = "people" then return count + ", shared with people"
    return count
end function

' The names Home can order the popular songs by
function PopularSortNames() as object
    return ["Popularity", "Title", "Artist"]
end function

' The popular songs in the order to list them; by popularity is how they come
function SortedSongs(songs as object, sortBy as string) as object
    if sortBy = "Popularity" then return songs
    rows = []
    for each song in songs
        key = LCase(song.title) + " " + LCase(song.artist)
        if sortBy = "Artist" then key = LCase(song.artist) + " " + LCase(song.title)
        rows.Push({ song: song, key: key })
    end for
    rows.SortBy("key")
    sorted = []
    for each row in rows
        sorted.Push(row.song)
    end for
    return sorted
end function

' The names Home can order playlists by
function PlaylistSortNames() as object
    return ["Title", "Date added"]
end function

' Playlists by title, or newest first
function SortedPlaylists(playlists as object, sortBy as string) as object
    rows = []
    for each playlist in playlists
        key = LCase(playlist.title)
        if sortBy = "Date added" then key = Right(String(20, "0") + playlist.dateCreated, 20)
        rows.Push({ playlist: playlist, key: key })
    end for
    if sortBy = "Date added"
        rows.SortBy("key", "r")
    else
        rows.SortBy("key")
    end if
    sorted = []
    for each row in rows
        sorted.Push(row.playlist)
    end for
    return sorted
end function

' The names Home can order favorites by
function SortNames() as object
    return ["Date added", "Title", "Artist"]
end function

' The positions of a playlist's entries in the order to list them: newest first, or by title or artist
function SortedIndexes(entries as object, sortBy as string) as object
    rows = []
    for i = 0 to entries.Count() - 1
        key = LCase(entries[i].song) + " " + LCase(entries[i].artist)
        if sortBy = "Artist" then key = LCase(entries[i].artist) + " " + LCase(entries[i].song)
        ' an entry added in the same second as another was added after it
        if sortBy = "Date added" then key = Right(String(20, "0") + entries[i].dateAdded, 20) + Right("0000" + i.ToStr(), 5)
        rows.Push({ index: i, key: key })
    end for
    if sortBy = "Date added"
        rows.SortBy("key", "r")
    else
        rows.SortBy("key")
    end if
    indexes = []
    for each row in rows
        indexes.Push(row.index)
    end for
    return indexes
end function

' The fields to write for a playlist, in Firestore's JSON; the account owning it is ownerUid. Keys are quoted here and wherever
' JSON is sent, since a Roku writes unquoted ones in lower case.
function PlaylistFields(playlist as object, ownerUid as string) as object
    values = []
    for each entry in playlist.entries
        values.Push({ "mapValue": { "fields": {
            "tabId": { "stringValue": entry.tabId },
            "transpose": { "integerValue": entry.transpose.ToStr() },
            "dateAdded": { "integerValue": entry.dateAdded },
            "songName": { "stringValue": entry.song },
            "artistName": { "stringValue": entry.artist }
        } } })
    end for
    title = playlist.title
    ' the text is fixed, and differs between versions of the app, so it isn't kept in the account
    if playlist.id = FavoritesId() then title = ""
    return {
        "ownerUid": { "stringValue": ownerUid },
        "title": { "stringValue": title },
        "description": { "stringValue": playlist.description },
        "dateCreated": { "integerValue": playlist.dateCreated },
        "deleted": { "booleanValue": false },
        "entries": { "arrayValue": { "values": values } }
    }
end function

' The playlist in a Firestore document's fields, under the ID id
function ReadPlaylist(id as string, fields as object) as object
    playlist = {
        id: id,
        title: FieldText(fields.title),
        description: FieldText(fields.description),
        dateCreated: FieldInteger(fields.dateCreated),
        shared: SharedAs(fields),
        entries: []
    }
    if id = FavoritesId() then playlist.title = "Favorites"
    if playlist.title = "" then playlist.title = "Untitled playlist"
    if fields.entries = invalid or fields.entries.arrayValue = invalid or fields.entries.arrayValue.values = invalid then return playlist
    for each value in fields.entries.arrayValue.values
        if value.mapValue <> invalid and value.mapValue.fields <> invalid
            entry = value.mapValue.fields
            if FieldText(entry.tabId) <> ""
                playlist.entries.Push({
                    tabId: FieldText(entry.tabId),
                    transpose: Val(FieldInteger(entry.transpose), 10),
                    dateAdded: FieldInteger(entry.dateAdded),
                    song: FieldText(entry.songName),
                    artist: FieldText(entry.artistName)
                })
            end if
        end if
    end for
    return playlist
end function

' How the playlist in a Firestore document's fields is shared: "link", "people" (someone has joined it) or ""
function SharedAs(fields as object) as string
    if FieldText(fields.visibility) = "link" then return "link"
    if FieldValues(fields.members).Count() > 0 then return "people"
    return ""
end function

' The Firestore values in an array value; none if it isn't one
function FieldValues(value as dynamic) as object
    if value = invalid or value.arrayValue = invalid or value.arrayValue.values = invalid then return []
    return value.arrayValue.values
end function

' The text in a Firestore value, or "" if it holds none
function FieldText(value as dynamic) as string
    if value = invalid or value.stringValue = invalid then return ""
    return value.stringValue
end function

' The whole number in a Firestore value as text, "0" if it holds none
function FieldInteger(value as dynamic) as string
    if value = invalid then return "0"
    if value.integerValue <> invalid then return value.integerValue
    ' some clients store dates as decimals
    if IsNumber(value.doubleValue)
        whole& = value.doubleValue
        return whole&.ToStr()
    end if
    return "0"
end function
