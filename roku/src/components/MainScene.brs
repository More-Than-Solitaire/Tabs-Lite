' Colors the window, and gives every screen the account and the phone casting here
sub Init()
    m.screens = m.top.FindNode("screens")
    ApplyTheme()
    m.launched = false
    m.cast = m.top.FindNode("cast")
    m.cast.ObserveField("command", "OnCastCommand")
    m.global.AddFields({ account: m.top.FindNode("account"), cast: m.cast })
end sub

' Colors the window and Roku's own keyboards
sub ApplyTheme()
    m.top.FindNode("background").color = Theme().background
    m.top.palette = ThemePalette()
end sub

' The phone casting here asked for a tab, or to stop; the tab's screen does the rest
sub OnCastCommand(event as object)
    command = event.GetData()
    if command.type <> "OpenTab" and command.type <> "Stop" then return
    if m.top.dialog <> invalid then m.top.dialog.close = true
    if command.type = "OpenTab"
        ' a screen that shows the tab already takes the phone's settings itself
        if TopScreen().SubType() = "TabScreen" and TopScreen().args.tabId = command.tabId then return
        RemoveAllButHome()
        PushScreen("TabScreen", { tabId: command.tabId })
    else if m.screens.GetChildCount() > 1
        RemoveAllButHome()
        TopScreen().visible = true
        TopScreen().shown = true
        SayIfNoTab()
    end if
end sub

' Closes every screen over Home, which stays hidden
sub RemoveAllButHome()
    while m.screens.GetChildCount() > 1
        RemoveTop()
    end while
end sub

' Tells the phone if there's no tab open any more; one under another screen still is
sub SayIfNoTab()
    for i = 0 to m.screens.GetChildCount() - 1
        if m.screens.GetChild(i).SubType() = "TabScreen" then return
    end for
    m.cast.CallFunc("ShowNothing", invalid)
end sub

' The theme was changed in the settings: opens Home again in its colors, where it was
sub OnThemeChanged()
    m.themeColors = invalid
    ApplyTheme()
    while m.screens.GetChildCount() > 0
        RemoveTop()
    end while
    PushScreen("HomeScreen", { section: "Settings" })
end sub

' Opens Home, and over it the tab of a deep link
sub OnStart()
    m.global.AddFields({ hasMicrophone: m.top.start.hasMicrophone })
    PushScreen("HomeScreen", {})
    if m.top.start.tabId <> "" then PushScreen("TabScreen", { tabId: m.top.start.tabId })
    m.global.account.CallFunc("Start", invalid)
    m.cast.CallFunc("Start", invalid)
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
    SayIfNoTab()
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
