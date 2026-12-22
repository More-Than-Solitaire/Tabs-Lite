' Shows nothing yet
sub Init()
    m.server = m.top.FindNode("server")
    m.wait = m.top.FindNode("wait")
    m.latest = EmptyCastState()
    m.sentLine = ""
    m.sentStill = ""
    m.waiting = false
    m.server.ObserveField("received", "OnReceived")
    m.server.ObserveField("connected", "OnConnected")
    m.wait.ObserveField("fire", "OnWaited")
end sub

' Starts taking phones
sub Start(_nothing = invalid as dynamic)
    m.server.control = "RUN"
end sub

' A phone came or went. One that comes is told what the TV shows, so it needn't wait to find out.
sub OnConnected()
    m.top.casting = m.server.connected
    if m.server.connected then SendState()
end sub

' The phone asked for something
sub OnReceived(event as object)
    command = ReadCastCommand(event.GetData())
    if command = invalid then return
    if command.type = "OpenTab"
        m.top.pendingOpen = command
        m.top.casting = true
    else if command.type = "Stop"
        m.top.pendingOpen = {}
        m.top.casting = false
    end if
    m.top.command = command
    ' a tab that's shown already changes nothing, so say so: the phone may have missed it
    if command.type = "OpenTab" and m.latest.tabId = command.tabId then SendState()
end sub

' Says what the TV shows, soon if only the scrolling changed, or the phone would be flooded while a tab moves
sub Publish(state as object)
    m.latest = state
    if m.waiting or not m.server.connected or CastStateLine(state) = m.sentLine then return
    if StillPart(state) = m.sentStill
        m.waiting = true
        m.wait.control = "start"
    else
        SendState()
    end if
end sub

' The wait for a change that was only scrolling is over
sub OnWaited()
    m.waiting = false
    if CastStateLine(m.latest) <> m.sentLine then SendState()
end sub

' Sends the latest state
sub SendState()
    m.sentLine = CastStateLine(m.latest)
    m.sentStill = StillPart(m.latest)
    m.server.shows = m.sentLine
end sub

' A state without how far the tab is scrolled, as text to compare
function StillPart(state as object) as string
    still = {}
    still.Append(state)
    still.progress = 0
    still.position = invalid
    return CastStateLine(still)
end function

' Says the TV shows no tab
sub ShowNothing(_nothing = invalid as dynamic)
    Publish(EmptyCastState())
end sub

' Asks for a tab's content
sub AskForContent(tabId as string)
    m.server.outgoing = CastNeedsContentLine(tabId)
end sub
