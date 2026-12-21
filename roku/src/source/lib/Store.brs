' What the app keeps on the TV: favorites and settings. An app's registry holds 16 KB in all.

' The most characters of favorites kept, which leaves room for the settings and the registry's own bookkeeping
function MaxFavoritesLength() as integer
    return 14000
end function

' The favorites, newest first, each {id, title, artist, type, transpose}; empty if there are none or they can't be read
function LoadFavorites() as object
    section = CreateObject("roRegistrySection", "favorites")
    if not section.Exists("list") then return []
    list = ParseJson(section.Read("list"))
    if GetInterface(list, "ifArray") = invalid then return []
    return list
end function

' Saves list as the favorites; false if it's too long or the TV couldn't save it, and then the old ones stay
function SaveFavorites(list as object) as boolean
    json = FormatJson(list)
    if Len(json) > MaxFavoritesLength() then return false
    section = CreateObject("roRegistrySection", "favorites")
    return section.Write("list", json) and section.Flush()
end function

' The position of the tab with that ID in list, or -1
function FindFavorite(list as object, tabId as string) as integer
    for i = 0 to list.Count() - 1
        if list[i].id = tabId then return i
    end for
    return -1
end function

' The settings for showing tabs, with the defaults for any that aren't saved or make no sense
function LoadSettings() as object
    section = CreateObject("roRegistrySection", "settings")
    settings = { fontSize: 32, speed: 5, useFlats: false }
    if section.Exists("fontSize")
        size = Val(section.Read("fontSize"), 10)
        if size >= MinFontSize() and size <= MaxFontSize() then settings.fontSize = size
    end if
    if section.Exists("speed")
        speed = Val(section.Read("speed"), 10)
        if speed >= 1 and speed <= 9 then settings.speed = speed
    end if
    if section.Exists("useFlats") then settings.useFlats = section.Read("useFlats") = "1"
    return settings
end function

' Saves settings as LoadSettings returns them
sub SaveSettings(settings as object)
    section = CreateObject("roRegistrySection", "settings")
    section.Write("fontSize", settings.fontSize.ToStr())
    section.Write("speed", settings.speed.ToStr())
    flats = "0"
    if settings.useFlats then flats = "1"
    section.Write("useFlats", flats)
    section.Flush()
end sub

' The smallest tab text, in 1080p pixels
function MinFontSize() as integer
    return 20
end function

' The largest tab text, in 1080p pixels
function MaxFontSize() as integer
    return 72
end function

' How fast autoscroll moves at a speed from 1 to 9, in 1080p pixels a second: the Android TV app's curve (AutoscrollSpeed.kt), whose middle is 5
function AutoscrollPixelsPerSecond(speed as integer) as float
    exponent = Log(73 / 14) / Log(2)
    delayMs = 1 + 73 * ((1 - speed / 10) ^ exponent)
    return 1000 / delayMs * 2 / 2.75
end function
