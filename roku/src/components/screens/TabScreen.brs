' Sets up the screen, empty until args is set
sub Init()
    m.title = m.top.FindNode("title")
    m.info = m.top.FindNode("info")
    m.message = m.top.FindNode("message")
    m.reader = m.top.FindNode("reader")
    m.hint = m.top.FindNode("hint")
    m.options = m.top.FindNode("options")
    m.title.color = Theme().accent
    m.info.color = Theme().text
    m.message.color = Theme().muted
    m.hint.color = Theme().muted

    m.settings = LoadSettings()
    m.transpose = 0
    m.playing = false
    m.reader.fontSize = m.settings.fontSize
    m.top.focusable = true
    m.top.ObserveField("args", "LoadTab")
    m.top.ObserveField("shown", "OnShown")
    m.reader.ObserveField("atEnd", "OnEnd")
    m.options.ObserveField("change", "OnChange")
end sub

' Downloads the tab
sub LoadTab()
    m.failed = false
    m.message.text = "Loading..."
    m.task = CreateObject("roSGNode", "ApiTask")
    m.task.path = TabPath(m.top.args.tabId)
    m.task.shape = "tab"
    m.task.ObserveField("result", "OnTab")
    m.task.control = "RUN"
end sub

' Shows the tab, transposed as it's saved in the favorites, or says why it can't be shown
sub OnTab()
    result = m.task.result
    m.top.ready = true
    if result.status = "missing"
        m.message.text = "This tab isn't available any more."
        return
    else if result.status <> "ok"
        m.failed = true
        m.message.text = "Couldn't load the tab. Check the internet connection, then press OK to try again."
        return
    end if
    m.song = result.data
    favorites = LoadFavorites()
    index = FindFavorite(favorites, m.song.id)
    if index >= 0 and IsNumber(favorites[index].transpose) then m.transpose = favorites[index].transpose
    m.title.text = m.song.title
    if m.song.artist <> "" then m.title.text = m.song.title + " by " + m.song.artist
    LayOut()
end sub

' Lays the tab out for the current transposition and text size
sub LayOut()
    m.info.text = m.song.info
    if m.transpose <> 0 then m.info.text = m.song.info + "   Transposed " + SignedNumber(m.transpose)
    if m.layout <> invalid
        m.layout.UnobserveField("result")
        m.layout.control = "STOP"
    end if
    m.reader.fontSize = m.settings.fontSize
    m.layout = CreateObject("roSGNode", "LayoutTask")
    m.layout.content = m.song.content
    m.layout.transpose = m.transpose
    m.layout.useFlats = m.settings.useFlats
    m.layout.columns = m.reader.CallFunc("Columns")
    m.layout.ObserveField("result", "OnLayout")
    m.layout.control = "RUN"
end sub

' Shows the laid out tab
sub OnLayout()
    m.message.text = ""
    m.reader.rows = m.layout.result.rows
    ShowHint()
end sub

' A number with its sign, as in +2
function SignedNumber(value as integer) as string
    if value > 0 then return "+" + value.ToStr()
    return value.ToStr()
end function

' Says what the remote does now
sub ShowHint()
    if m.song = invalid then return
    speed = "speed " + m.settings.speed.ToStr()
    if m.playing
        m.hint.text = "Autoscroll on, " + speed + "   Left/Right: speed   Play/Pause: stop   *: options"
    else
        m.hint.text = "Up/Down: scroll   Play/Pause: autoscroll, " + speed + "   *: options"
    end if
end sub

' Starts or stops autoscroll
sub SetPlaying(playing as boolean)
    m.playing = playing
    if playing
        m.reader.autoscroll = AutoscrollPixelsPerSecond(m.settings.speed)
    else
        m.reader.autoscroll = 0
    end if
    ShowHint()
end sub

' Autoscroll reached the end of the tab
sub OnEnd()
    SetPlaying(false)
end sub

' Changes the autoscroll speed by a step, between 1 and 9
sub ChangeSpeed(stepBy as integer)
    speed = m.settings.speed + stepBy
    if speed < 1 or speed > 9 then return
    m.settings.speed = speed
    SaveSettings(m.settings)
    if m.playing then m.reader.autoscroll = AutoscrollPixelsPerSecond(speed)
    ShowHint()
end sub

' Shows the options with their current values
sub ShowOptions()
    spelling = "Sharps, or as written"
    if m.settings.useFlats then spelling = "Flats"
    favorite = "No"
    if FindFavorite(LoadFavorites(), m.song.id) >= 0 then favorite = "Yes"
    if m.favoritesFull = true then favorite = "No, favorites are full"
    m.options.options = [
        { id: "favorite", label: "Favorite", value: favorite },
        { id: "transpose", label: "Transpose", value: SignedNumber(m.transpose) },
        { id: "flats", label: "Chord names", value: spelling },
        { id: "size", label: "Text size", value: m.settings.fontSize.ToStr() },
        { id: "speed", label: "Autoscroll speed", value: m.settings.speed.ToStr() }
    ]
end sub

' Changes the option the panel asks to
sub OnChange()
    change = m.options.change
    m.favoritesFull = false
    if change.id = "favorite"
        ToggleFavorite()
    else if change.id = "transpose"
        ' as in the apps: past an octave it starts again
        m.transpose = (m.transpose + change.step) mod 12
        UpdateFavorite()
        LayOut()
    else if change.id = "flats"
        m.settings.useFlats = not m.settings.useFlats
        SaveSettings(m.settings)
        LayOut()
    else if change.id = "size"
        size = m.settings.fontSize + change.step * 4
        if size >= MinFontSize() and size <= MaxFontSize()
            m.settings.fontSize = size
            SaveSettings(m.settings)
            LayOut()
        end if
    else if change.id = "speed"
        ChangeSpeed(change.step)
    end if
    ShowOptions()
end sub

' Adds the tab to the favorites, or takes it out
sub ToggleFavorite()
    list = LoadFavorites()
    index = FindFavorite(list, m.song.id)
    if index >= 0
        list.Delete(index)
    else
        list.Unshift({ id: m.song.id, title: m.song.title, artist: m.song.artist, type: m.song.type, transpose: m.transpose })
    end if
    m.favoritesFull = not SaveFavorites(list)
end sub

' Remembers the transposition if the tab is a favorite
sub UpdateFavorite()
    list = LoadFavorites()
    index = FindFavorite(list, m.song.id)
    if index < 0 then return
    list[index].transpose = m.transpose
    SaveFavorites(list)
end sub

' The screen came to the front
sub OnShown()
    m.top.SetFocus(true)
end sub

' The remote while the options are closed; Back, or * again, closes them
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if m.song = invalid
        if key = "OK" and m.failed = true
            LoadTab()
            return true
        end if
        return false
    end if
    if m.options.visible
        if key = "back" or key = "options"
            m.options.visible = false
            m.top.SetFocus(true)
            return true
        end if
        if key <> "play" then return false
    end if

    if key = "play" or key = "OK"
        SetPlaying(not m.playing)
    else if key = "options"
        ShowOptions()
        m.options.visible = true
        m.options.SetFocus(true)
    else if key = "up"
        m.reader.CallFunc("ScrollLines", -3)
    else if key = "down"
        m.reader.CallFunc("ScrollLines", 3)
    else if key = "rewind"
        m.reader.CallFunc("ScrollPages", -1)
    else if key = "fastforward"
        m.reader.CallFunc("ScrollPages", 1)
    else if key = "replay"
        m.reader.CallFunc("ScrollToTop")
    else if key = "left"
        ChangeSpeed(-1)
    else if key = "right"
        ChangeSpeed(1)
    else
        return false
    end if
    return true
end function
