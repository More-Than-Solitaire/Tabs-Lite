' Colors the window, and gives every screen the account
sub Init()
    m.screens = m.top.FindNode("screens")
    m.top.FindNode("background").color = Theme().background
    m.launched = false
    m.global.AddFields({ account: m.top.FindNode("account") })
end sub

' Opens Home, and over it the tab of a deep link
sub OnStart()
    PushScreen("HomeScreen", {})
    if m.top.start.tabId <> "" then PushScreen("TabScreen", { tabId: m.top.start.tabId })
    m.global.account.CallFunc("Start", invalid)
end sub

' Opens a tab over what's showing, in place of a tab already open
sub OnOpenTab()
    if TopScreen().SubType() = "TabScreen" then RemoveTop()
    PushScreen("TabScreen", { tabId: m.top.openTab })
end sub

' Closes the screens between Home and the one showing, which only Back would need
sub OnLowMemory()
    while m.screens.GetChildCount() > 2
        m.screens.RemoveChildIndex(1)
    end while
end sub

' The screen showing, or invalid before there is one
function TopScreen() as object
    return m.screens.GetChild(m.screens.GetChildCount() - 1)
end function

' Opens a new screen over the one showing
sub PushScreen(name as string, args as object)
    if m.screens.GetChildCount() > 0 then TopScreen().visible = false
    screen = CreateObject("roSGNode", name)
    screen.ObserveField("navigate", "OnNavigate")
    screen.ObserveField("ready", "OnReady")
    screen.ObserveField("finished", "GoBack")
    screen.args = args
    m.screens.AppendChild(screen)
    screen.shown = true
    if screen.ready then OnReady()
end sub

' Takes away the screen showing, leaving the one under it hidden
sub RemoveTop()
    screen = TopScreen()
    screen.UnobserveField("navigate")
    screen.UnobserveField("ready")
    screen.UnobserveField("finished")
    m.screens.RemoveChild(screen)
end sub

' A screen asked to open another, over itself or in its place
sub OnNavigate(event as object)
    route = event.GetData()
    if route.replace = true then RemoveTop()
    PushScreen(route.screen, route.args)
end sub

' Closes the screen showing and goes back to the one under it
sub GoBack()
    RemoveTop()
    TopScreen().visible = true
    TopScreen().shown = true
end sub

' Tells Roku the app has launched once the first screen has something to show; it measures the launch time by this
sub OnReady()
    if m.launched then return
    m.launched = true
    m.top.SignalBeacon("AppLaunchComplete")
end sub

' Back closes the screen showing, and on Home the app
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press or key <> "back" then return false
    if m.screens.GetChildCount() > 1
        GoBack()
    else
        m.top.exitApp = true
    end if
    return true
end function
