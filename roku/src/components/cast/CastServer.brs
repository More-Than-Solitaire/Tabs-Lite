' Names the function the task runs. Lines to send are listened for before it starts, or an early one would be missed.
sub Init()
    m.port = CreateObject("roMessagePort")
    m.top.ObserveField("outgoing", m.port)
    m.top.ObserveField("shows", m.port)
    m.top.functionName = "RunServer"
end sub

' The longest line read, in characters: longer than any the phone sends (64 KB before its letters are escaped)
function MaxCastLine() as integer
    return 400000
end function

' Takes phones and passes lines both ways until the app closes
sub RunServer()
    ' what the functions below share. The sockets aren't kept in m, where the simulator closes them at once.
    link = { phone: invalid, incoming: "", unsent: "" }
    link.sockets = CreateObject("roMessagePort")
    link.listener = CreateObject("roStreamSocket")
    link.listener.SetMessagePort(link.sockets)
    address = CreateObject("roSocketAddress")
    address.SetPort(CastPort())
    link.listener.SetAddress(address)
    link.listener.NotifyReadable(true)
    ' the port may still be taken for a moment by the app's last run
    while not link.listener.Listen(4)
        Sleep(2000)
        link.listener.SetAddress(address)
    end while
    link.quiet = CreateObject("roTimespan")
    while true
        ' short enough that what the TV shows reaches the phone without a noticeable delay
        message = Wait(50, link.sockets)
        if Type(message) = "roSocketEvent"
            if message.GetSocketID() = link.listener.GetID()
                AcceptPhone(link)
            else if link.phone <> invalid and message.GetSocketID() = link.phone.GetID()
                Receive(link)
            end if
        end if
        message = m.port.GetMessage()
        state = ""
        while message <> invalid
            if message.GetField() = "shows"
                state = message.GetData()
            else
                Send(link, message.GetData() + Chr(10))
            end if
            message = m.port.GetMessage()
        end while
        if state <> "" then Send(link, state + Chr(10))
        if link.unsent <> "" then Send(link, "")
        ' an empty line now and then tells the phone the TV is still there
        if link.phone <> invalid and link.quiet.TotalMilliseconds() > 3000 then Send(link, Chr(10))
    end while
end sub

' Takes a phone that connects, in place of any there was, which is told so it doesn't connect again
sub AcceptPhone(link as object)
    phone = link.listener.Accept()
    if phone = invalid then return
    if link.phone <> invalid then Send(link, CastReplacedLine() + Chr(10))
    ' unless sending found that it had already gone
    if link.phone <> invalid then link.phone.Close()
    phone.SetMessagePort(link.sockets)
    phone.NotifyReadable(true)
    link.phone = phone
    link.incoming = ""
    link.unsent = ""
    m.top.connected = true
end sub

' Reads what the phone sent and passes on the lines that are complete
sub Receive(link as object)
    text = link.phone.ReceiveStr(65536)
    if text = ""
        ' nothing to read after all, or the phone closed the connection
        if not (link.phone.eAgain() or link.phone.eWouldBlock()) or not link.phone.IsConnected() then DropPhone(link)
        return
    end if
    link.incoming = link.incoming + text
    finish = Instr(1, link.incoming, Chr(10))
    while finish > 0
        line = Left(link.incoming, finish - 1).Trim()
        link.incoming = Mid(link.incoming, finish + 1)
        if line <> "" then m.top.received = line
        finish = Instr(1, link.incoming, Chr(10))
    end while
    if Len(link.incoming) > MaxCastLine() then DropPhone(link)
end sub

' Sends text, or as much as the network takes now and the rest later
sub Send(link as object, text as string)
    if link.phone = invalid then return
    link.quiet.Mark()
    link.unsent = link.unsent + text
    while link.unsent <> ""
        sent = link.phone.SendStr(link.unsent)
        if sent <= 0
            if not (link.phone.eAgain() or link.phone.eWouldBlock()) then DropPhone(link)
            return
        end if
        link.unsent = Mid(link.unsent, sent + 1)
    end while
end sub

' Closes the connection to the phone
sub DropPhone(link as object)
    link.phone.Close()
    link.phone = invalid
    link.incoming = ""
    link.unsent = ""
    m.top.connected = false
end sub
