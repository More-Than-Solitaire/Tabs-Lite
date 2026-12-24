' The messages the phone app and this one send each other while casting: the app's CastMessages.kt and CastProtocol.kt, as
' web/src/model/cast.ts has them too. Keep them in step. Each is a line of JSON, with letters outside ASCII escaped, so a
' message cut between two packets is never cut inside a letter.

' The port the phone connects to, also in the phone app's LanCastTransport
function CastPort() as integer
    return 8791
end function

' The version every message says it is; one that's newer is ignored
function CastVersion() as integer
    return 1
end function

' What the phone asked for in a line, {type, ...} with the fields of the app's CastCommand; invalid if this app doesn't know it
function ReadCastCommand(line as string) as object
    envelope = ReadJson(line)
    if GetInterface(envelope, "ifAssociativeArray") = invalid or GetInterface(envelope.message, "ifAssociativeArray") = invalid then return invalid
    if IsNumber(envelope.v) and envelope.v > CastVersion() then return invalid
    command = envelope.message
    prefix = "com.gbros.tabslite.data.cast.CastCommand."
    kind = TextOr(command.type, "")
    if Left(kind, Len(prefix)) <> prefix then return invalid
    command.type = Mid(kind, Len(prefix) + 1)
    if (command.type = "OpenTab" or command.type = "ContentFallback") and not IsTabId(command.tabId) then return invalid
    for each known in ["OpenTab", "Transpose", "Simplify", "UseFlats", "Autoscroll", "ScrollBy", "SeekTo", "Zoom", "PinChords", "Stop", "ContentFallback"]
        if command.type = known then return command
    end for
    return invalid
end function

' The line that tells the phone what the TV shows. state has the fields of the app's CastTvMessage.State, with tabId invalid for none.
function CastStateLine(state as object) as string
    message = {
        "type": "com.gbros.tabslite.data.cast.CastTvMessage.State",
        "tabId": state.tabId,
        "title": state.title,
        "transpose": state.transpose,
        "simplify": state.simplify,
        "autoscroll": state.autoscroll,
        "progress": state.progress,
        "fontSizeSp": state.fontSizeSp,
        "autoscrollSpeed": state.autoscrollSpeed,
        "useFlats": state.useFlats,
        "chords": state.chords,
        "simplifyLevel": state.simplifyLevel,
        "position": state.position
    }
    return FormatJson({ "v": CastVersion(), "message": message })
end function

' What the TV says while it shows no tab
function EmptyCastState() as object
    return { tabId: invalid, title: invalid, transpose: 0, simplify: false, autoscroll: false, progress: 0, fontSizeSp: 0, autoscrollSpeed: invalid, useFlats: invalid, chords: invalid, simplifyLevel: invalid, position: invalid }
end function

' The line that tells a phone another one took over, so it doesn't connect again and take the TV back
function CastReplacedLine() as string
    return FormatJson({ "v": CastVersion(), "message": { "type": "com.gbros.tabslite.data.cast.CastTvMessage.Replaced" } })
end function

' The line that asks the phone for a tab the TV can't load itself, as a private one
function CastNeedsContentLine(tabId as string) as string
    return FormatJson({ "v": CastVersion(), "message": { "type": "com.gbros.tabslite.data.cast.CastTvMessage.NeedsContent", "tabId": tabId } })
end function
