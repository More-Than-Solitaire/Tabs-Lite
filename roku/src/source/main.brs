' Starts the app and passes on what the system sends it: deep links, low memory warnings and closing

' The entry point; args has contentId and mediaType if the app was opened with a deep link to a tab
sub Main(args as dynamic)
    port = CreateObject("roMessagePort")
    screen = CreateObject("roSGScreen")
    screen.SetMessagePort(port)
    input = CreateObject("roInput")
    input.SetMessagePort(port)
    memory = CreateObject("roAppMemoryMonitor")
    if memory <> invalid
        memory.SetMessagePort(port)
        memory.EnableMemoryWarningEvent(true)
    end if

    scene = screen.CreateScene("MainScene")
    screen.Show()
    scene.ObserveField("exitApp", port)
    scene.start = { tabId: DeepLinkTab(args), hasMicrophone: HasMicrophone() }

    while true
        message = Wait(0, port)
        kind = Type(message)
        if kind = "roSGScreenEvent"
            if message.IsScreenClosed() then return
        else if kind = "roSGNodeEvent"
            if message.GetField() = "exitApp" and message.GetData() then return
        else if kind = "roInputEvent"
            tabId = DeepLinkTab(message.GetInfo())
            if tabId <> "" then scene.openTab = tabId
        else if kind = "roAppMemoryNotificationEvent"
            scene.lowMemory = true
        end if
    end while
end sub

' Whether the remote has a microphone that apps can use
function HasMicrophone() as boolean
    microphone = CreateObject("roMicrophone")
    if microphone = invalid then return false
    return microphone.CanRecord()
end function

' The tab a deep link asks for, or "" if it isn't one of ours. Every mediaType opens the tab, the only kind of content there is.
function DeepLinkTab(params as dynamic) as string
    if GetInterface(params, "ifAssociativeArray") = invalid then return ""
    if params.contentId = invalid or params.mediaType = invalid then return ""
    if not IsTabId(params.contentId) then return ""
    return params.contentId
end function
