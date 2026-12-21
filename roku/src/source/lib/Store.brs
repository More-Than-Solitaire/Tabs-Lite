' What the app keeps on the Roku: settings, the account's session, and favorites and playlists that aren't in an account.
' An app's registry holds 16 KB in all.

' The most characters of favorites and playlists kept, which leaves room for the rest and the registry's own bookkeeping
function MaxLibraryLength() as integer
    return 13000
end function

' The favorites and playlists kept on this Roku; an empty library if there are none or they can't be read
function LoadLocalLibrary() as object
    library = EmptyLibrary()
    section = CreateObject("roRegistrySection", "library")
    if not section.Exists("library") then return library
    saved = ReadJson(section.Read("library"))
    if saved = invalid or saved.favorites = invalid or GetInterface(saved.playlists, "ifArray") = invalid then return library
    return saved
end function

' Keeps library on this Roku; false if it's too long or couldn't be saved, and then the old one stays
function SaveLocalLibrary(library as object) as boolean
    json = FormatJson(library)
    if Len(json) > MaxLibraryLength() then return false
    section = CreateObject("roRegistrySection", "library")
    return section.Write("library", json) and section.Flush()
end function

' The account signed in, {uid, email, refreshToken}, or invalid
function LoadSession() as object
    section = CreateObject("roRegistrySection", "account")
    if not section.Exists("session") then return invalid
    session = ReadJson(section.Read("session"))
    if session = invalid or TextOr(session.uid, "") = "" or TextOr(session.refreshToken, "") = "" then return invalid
    return session
end function

' Remembers the account signed in, or forgets it if session is invalid
sub SaveSession(session as object)
    section = CreateObject("roRegistrySection", "account")
    if session = invalid
        section.Delete("session")
    else
        section.Write("session", FormatJson(session))
    end if
    section.Flush()
end sub
