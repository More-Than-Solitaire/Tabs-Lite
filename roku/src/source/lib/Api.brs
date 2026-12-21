' Requests to and answers from the public API at tabslite.com (the backend's publicApi), which needs no account

' The API's address, without a slash at the end
function ApiUrl() as string
    return "https://tabslite.com/api/v1"
end function

' The kinds of tab searched for, by the API's names
function ApiKinds() as string
    return "Chords,Tabs,Ukulele,Bass"
end function

' The path of the Popular list
function PopularPath() as string
    return "/top?kinds=" + ApiKinds().EncodeUriComponent()
end function

' The path of the first page of search results for query
function SearchPath(query as string) as string
    ' longer queries are refused
    return "/search?page=1&kinds=" + ApiKinds().EncodeUriComponent() + "&q=" + Left(query.Trim(), 200).EncodeUriComponent()
end function

' The path of the tab with that ID
function TabPath(tabId as string) as string
    return "/tabs?ids=" + tabId.EncodeUriComponent()
end function

' Whether id has the shape of a tab ID. A deep link can hold anything, and commas would ask for several tabs.
function IsTabId(id as dynamic) as boolean
    if GetInterface(id, "ifString") = invalid then return false
    return CreateObject("roRegex", "^[A-Za-z0-9_-]{1,128}$", "").IsMatch(id)
end function

' The songs in a search or Popular answer as {title, artist, versions: [{id, label}]}, versions as the API orders them
function ReadSongs(json as dynamic) as object
    songs = []
    if json = invalid or GetInterface(json.songs, "ifArray") = invalid then return songs
    for each item in json.songs
        versions = []
        if GetInterface(item.versions, "ifArray") <> invalid
            for each version in item.versions
                if IsTabId(version.id) then versions.Push({ id: version.id, label: VersionLabel(version) })
            end for
        end if
        if versions.Count() > 0
            songs.Push({ title: TextOr(item.song_name, "Untitled"), artist: TextOr(item.artist_name, ""), versions: versions })
        end if
    end for
    return songs
end function

' How a version is listed, e.g. "Chords, version 2 (rated 4.8 by 5,857)"
function VersionLabel(version as object) as string
    label = TextOr(version.type, "Tab")
    if IsNumber(version.version) then label = label + ", version " + Int(version.version).ToStr()
    if TextOr(version.part, "") <> "" then label = label + ", " + version.part
    if IsNumber(version.votes) and IsNumber(version.rating) and version.votes > 0
        tenths = Int(version.rating * 10 + 0.5)
        label = label + " (rated " + (tenths \ 10).ToStr() + "." + (tenths mod 10).ToStr() + " by " + GroupDigits(Int(version.votes)) + ")"
    end if
    return label
end function

' The tab in a /tabs answer as {id, title, artist, type, info, content}, or invalid if it isn't there (taken down or private)
function ReadTab(json as dynamic) as object
    if json = invalid or GetInterface(json.tabs, "ifArray") = invalid or json.tabs.Count() = 0 then return invalid
    found = json.tabs[0]
    if not IsTabId(found.id) or TextOr(found.content, "") = "" then return invalid
    info = []
    info.Push(TextOr(found.type, "Tab"))
    if IsNumber(found.capo) and found.capo > 0 then info.Push("Capo " + Int(found.capo).ToStr())
    if TextOr(found.tuning, "") <> "" then info.Push("Tuning " + found.tuning)
    if TextOr(found.tonality_name, "") <> "" then info.Push("Key " + found.tonality_name)
    return {
        id: found.id,
        title: TextOr(found.song_name, "Untitled"),
        artist: TextOr(found.artist_name, ""),
        type: TextOr(found.type, "Tab"),
        info: info.Join("   "),
        content: found.content
    }
end function

' value if it's text that isn't blank, or else fallback
function TextOr(value as dynamic, fallback as string) as string
    if GetInterface(value, "ifString") = invalid then return fallback
    if value.Trim() = "" then return fallback
    return value
end function

' Whether value is a number of any type
function IsNumber(value as dynamic) as boolean
    return GetInterface(value, "ifInt") <> invalid or GetInterface(value, "ifFloat") <> invalid or GetInterface(value, "ifDouble") <> invalid or GetInterface(value, "ifLongInt") <> invalid
end function

' A whole number with commas between thousands
function GroupDigits(value as integer) as string
    text = value.ToStr()
    grouped = ""
    while Len(text) > 3
        grouped = "," + Right(text, 3) + grouped
        text = Left(text, Len(text) - 3)
    end while
    return text + grouped
end function

' Where a song from ReadSongs leads: to its only version, or to the list of them
function SongRoute(song as object) as object
    if song.versions.Count() = 1 then return { screen: "TabScreen", args: { tabId: song.versions[0].id } }
    return { screen: "VersionsScreen", args: song }
end function
