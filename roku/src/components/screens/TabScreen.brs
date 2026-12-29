' Sets up the screen, empty until args is set
sub Init()
    m.title = m.top.FindNode("title")
    m.info = m.top.FindNode("info")
    m.message = m.top.FindNode("message")
    m.reader = m.top.FindNode("reader")
    m.hint = m.top.FindNode("hint")
    m.options = m.top.FindNode("options")
    m.rail = m.top.FindNode("chords")
    m.title.color = Theme().accent
    m.info.color = Theme().text
    m.message.color = Theme().muted
    m.hint.color = Theme().muted

    m.tell = m.top.FindNode("tell")
    m.hold = m.top.FindNode("hold")
    m.account = m.global.account
    m.cast = m.global.cast
    m.settings = LoadSettings()
    ' settings the phone casting here chose, by the names of the settings they replace; for this tab only
    m.phone = {}
    m.chords = []
    m.wantsContent = false
    m.transpose = 0
    ' the account's rating of the tab: -1 until it's known, 0 for none, and the stars picked but not saved yet
    m.myStars = -1
    m.pickedStars = 0
    m.shownChords = ""
    m.playing = false
    m.reader.fontSize = m.settings.fontSize
    m.top.focusable = true
    m.top.ObserveField("args", "LoadTab")
    m.top.ObserveField("shown", "OnShown")
    m.reader.ObserveField("atEnd", "OnEnd")
    m.options.ObserveField("change", "OnChange")
    m.account.ObserveField("answer", "OnAccountAnswer")
    m.cast.ObserveField("command", "OnCastCommand")
    m.cast.ObserveField("casting", "OnCasting")
    m.tell.ObserveField("fire", "TellPhone")
    m.hold.ObserveField("fire", "OnHold")
    OnCasting()
end sub

' The settings to show the tab with: the TV's, with the phone's in their place
function View() as object
    merged = {}
    merged.Append(m.settings)
    merged.Append(m.phone)
    return merged
end function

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

' The public tab arrived, or didn't
sub OnTab()
    result = m.task.result
    if result.status = "missing"
        if m.account.state.signedIn
            ' it may be a private tab of the account's
            m.account.CallFunc("Ask", { action: "tab", tabId: m.top.args.tabId })
        else
            TabMissing()
        end if
    else if result.status <> "ok"
        ShowFailure("Couldn't load the tab. Check the internet connection, then press OK to try again.", true)
    else
        ShowTab(result.data)
        CountView()
    end if
end sub

' The tab can't be read here; a phone casting it may have it
sub TabMissing()
    if m.cast.casting
        m.wantsContent = true
        m.message.text = "Getting the tab from your phone..."
        m.cast.CallFunc("AskForContent", m.top.args.tabId)
    else
        ShowFailure("This tab isn't available any more, or it's private.", false)
    end if
end sub

' Says why the tab can't be shown, and whether OK tries again
sub ShowFailure(message as string, canRetry as boolean)
    m.top.ready = true
    m.failed = canRetry
    m.message.text = message
end sub

' Counts a view of the song for the Popular list, without saying whose
sub CountView()
    if m.song.songId = "" then return
    m.view = CreateObject("roSGNode", "ApiTask")
    m.view.path = "/views"
    m.view.shape = "none"
    m.view.body = FormatJson({ "songIds": [m.song.songId] })
    m.view.control = "RUN"
end sub

' Shows the tab, transposed as it's saved in its playlist or the favorites
sub ShowTab(song as object)
    m.top.ready = true
    m.song = song
    place = SavedPlace()
    if place <> invalid then m.transpose = place.entry.transpose
    m.title.text = m.song.title
    if m.song.artist <> "" then m.title.text = m.song.title + " by " + m.song.artist
    TakePendingOpen()
    if InPlaylist() <> invalid then m.title.text = m.title.text + "   (" + (m.top.args.index + 1).ToStr() + " of " + InPlaylist().entries.Count().ToStr() + ")"
    LayOut()
end sub

' The playlist the tab was opened from, or invalid
function InPlaylist() as object
    if m.top.args.playlistId = invalid then return invalid
    return FindPlaylist(m.account.library, m.top.args.playlistId)
end function

' Where the tab's transposition is saved, {playlistId, index, entry}: its place in the playlist it was opened from, or else in
' the favorites. Invalid if it's in neither.
function SavedPlace() as object
    playlist = InPlaylist()
    index = -1
    if playlist <> invalid
        index = m.top.args.index
        entry = playlist.entries[index]
        if entry = invalid or entry.tabId <> m.song.id then index = FindEntry(playlist, m.song.id)
    end if
    if index < 0
        playlist = m.account.library.favorites
        index = FindEntry(playlist, m.song.id)
    end if
    if index < 0 then return invalid
    return { playlistId: playlist.id, index: index, entry: playlist.entries[index] }
end function

' Lays the tab out for the current transposition and text size
sub LayOut()
    settings = View()
    m.info.text = m.song.info
    if m.transpose <> 0 then m.info.text = m.song.info + "   Transposed " + SignedNumber(m.transpose)
    if m.layout <> invalid
        m.layout.UnobserveField("result")
        m.layout.control = "STOP"
    end if
    m.reader.fontSize = settings.fontSize
    m.reader.width = 1728
    if settings.showChords and m.hasChords <> false then m.reader.width = 1308
    m.layout = CreateObject("roSGNode", "LayoutTask")
    m.layout.content = m.song.content
    m.layout.transpose = m.transpose
    m.layout.useFlats = settings.useFlats
    ' the phone's own Pro lets it customize; without it, it doesn't send any
    m.layout.profile = SimplifyProfile(settings, m.account.state.pro or m.phone.DoesExist("simplify"))
    m.layout.notation = settings.notation
    m.layout.columns = m.reader.CallFunc("Columns")
    m.layout.ObserveField("result", "OnLayout")
    m.layout.control = "RUN"
end sub

' Shows the laid out tab
sub OnLayout()
    result = m.layout.result
    hadChords = m.hasChords
    m.hasChords = result.chords.Count() > 0
    if not m.hasChords and hadChords = invalid and View().showChords
        ' there's nothing to show beside it, so it can have the whole width
        LayOut()
        return
    end if
    m.message.text = ""
    m.reader.blockRows = result.blockRows
    m.reader.rows = result.rows
    m.chords = result.chords
    ShowChords(result.chords)
    ShowHint()
    TellPhone()
end sub

' Shows how to play the chords beside the tab, unless that's off
sub ShowChords(chords as object)
    settings = View()
    m.rail.visible = settings.showChords and chords.Count() > 0
    if not m.rail.visible then return
    choice = ChordChoice(settings.instrument, settings.tuning, m.account.state.pro or m.phone.DoesExist("instrument"))
    ' as each lookup is a request, only look up what isn't shown already
    wanted = choice.instrument.id + "|" + choice.tuning.notes + "|" + m.settings.notation + "|" + chords.Join("|")
    if wanted = m.shownChords then return
    m.shownChords = wanted
    if m.chordsTask <> invalid
        m.chordsTask.UnobserveField("result")
        m.chordsTask.control = "STOP"
    end if
    m.chordsTask = CreateObject("roSGNode", "ChordsTask")
    m.chordsTask.chords = chords
    m.chordsTask.instrument = choice.instrument.id
    m.chordsTask.tuning = choice.tuning.notes
    m.chordsTask.notation = m.settings.notation
    m.chordsTask.ObserveField("result", "OnChords")
    m.chordsTask.control = "RUN"
end sub

' Draws the chords found
sub OnChords()
    m.rail.chords = m.chordsTask.result
end sub

' A number with its sign, as in +2
function SignedNumber(value as integer) as string
    if value > 0 then return "+" + value.ToStr()
    return value.ToStr()
end function

' Says what the remote does now
sub ShowHint()
    if m.song = invalid then return
    speed = "speed " + SpeedText(View().speed)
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
        m.reader.autoscroll = AutoscrollPixelsPerSecond(View().speed)
    else
        m.reader.autoscroll = 0
    end if
    ShowHint()
    TellPhone()
end sub

' Autoscroll reached the end of the tab
sub OnEnd()
    SetPlaying(false)
end sub

' Changes the autoscroll speed by a step of -1 or 1
sub ChangeSpeed(stepBy as integer)
    TakeOver("speed")
    speed = SpeedStep(m.settings.speed, stepBy)
    if speed = m.settings.speed then return
    m.settings.speed = speed
    SaveSettings(m.settings)
    if m.playing then m.reader.autoscroll = AutoscrollPixelsPerSecond(speed)
    ShowHint()
    TellPhone()
end sub

' Changes the speed by a step, and on while the button is held
sub HoldSpeed(stepBy as integer)
    ChangeSpeed(stepBy)
    m.heldStep = stepBy
    m.heldTicks = 0
    m.hold.control = "start"
end sub

' The button is still held; a press must be able to end before it counts as that, and its release goes elsewhere if the focus moved
sub OnHold()
    m.heldTicks = m.heldTicks + 1
    if not m.top.HasFocus()
        m.hold.control = "stop"
    else if m.heldTicks >= 4
        ChangeSpeed(m.heldStep)
    end if
end sub

' Makes the phone's value of a setting this TV's own, for its remote to go on from
sub TakeOver(id as string)
    keys = [id]
    if id = "simplify" or id = "customize" then keys = ["simplify", "simplifyAdded", "simplifyRemoved", "simplifyBass", "simplifyRepeats"]
    if id = "instrument" or id = "tuning" then keys = ["instrument", "tuning"]
    for each key in keys
        if m.phone.DoesExist(key)
            m.settings[key] = m.phone[key]
            m.phone.Delete(key)
        end if
    end for
end sub

' Shows the options with their current values
sub ShowOptions()
    pro = m.account.state.pro
    favorite = "No"
    if FindEntry(m.account.library.favorites, m.song.id) >= 0 then favorite = "Yes"
    rows = [
        { id: "favorite", label: "Favorite", value: favorite },
        { id: "playlist", label: "Playlists", value: "Add to playlist..." }
    ]
    playlist = InPlaylist()
    if playlist <> invalid
        if playlist.entries[m.top.args.index + 1] <> invalid then rows.Push({ id: "next", label: "Next in playlist", value: EntryTitle(playlist.entries[m.top.args.index + 1]) })
        if m.top.args.index > 0 and playlist.entries[m.top.args.index - 1] <> invalid then rows.Push({ id: "previous", label: "Previous in playlist", value: EntryTitle(playlist.entries[m.top.args.index - 1]) })
    end if
    rows.Push({ id: "transpose", label: "Transpose", value: SignedNumber(m.transpose) })
    settings = View()
    rows.Append(SettingRows(settings, pro))
    ' while casting, rating is on the phone
    if HasAccounts() and not m.cast.casting then rows.Push({ id: "rate", label: "Your rating", value: RatingText() })
    if m.song.artist <> "" and m.song.songId <> "" then rows.Push({ id: "versions", label: "Other versions", value: "Show..." })
    if m.song.artist <> "" then rows.Push({ id: "artist", label: "More by", value: m.song.artist })
    m.options.options = rows
end sub

' What the rating option says
function RatingText() as string
    if not m.account.state.signedIn then return "Sign in to rate"
    if m.pickedStars > 0 then return StarsText(m.pickedStars) + ", OK to save"
    if m.myStars > 0 then return StarsText(m.myStars)
    return "Not rated"
end function

' A number of stars as text
function StarsText(stars as integer) as string
    if stars = 1 then return "1 star"
    return stars.ToStr() + " stars"
end function

' Changes the option the panel asks to, or opens what it leads to
sub OnChange()
    change = m.options.change
    problem = ""
    if change.id = "favorite"
        problem = ToggleFavorite()
    else if change.id = "transpose"
        ' as in the apps: past an octave it starts again
        m.transpose = (m.transpose + change.step) mod 12
        place = SavedPlace()
        if place <> invalid then problem = m.account.CallFunc("Edit", { playlistId: place.playlistId, change: { op: "transpose", tabId: m.song.id, index: place.index, value: m.transpose } })
        LayOut()
    else if change.id = "rate"
        ChangeRating(change)
    else if change.id = "playlist" or change.id = "next" or change.id = "previous" or change.id = "versions" or change.id = "artist" or change.id = "customize"
        ' left and right are for values, and would open these by accident
        if change.ok then OpenOption(change.id)
        return
    else if change.id = "speed"
        ChangeSpeed(change.step)
    else
        TakeOver(change.id)
        if StepSetting(m.settings, change.id, change.step, m.account.state.pro) then SaveSettings(m.settings)
        LayOut()
    end if
    ShowOptions()
    if problem <> "" then ShowMessage("Tabs Lite", [problem], ["OK"])
end sub

' Opens what an option leads to
sub OpenOption(id as string)
    CloseOptions()
    SetPlaying(false)
    if id = "playlist"
        m.top.navigate = { screen: "PickPlaylistScreen", args: { entry: NewEntry(m.song, m.transpose) } }
    else if id = "versions"
        m.top.navigate = { screen: "VersionsScreen", args: { id: m.song.songId, title: m.song.title, artist: m.song.artist } }
    else if id = "customize"
        TakeOver(id)
        SaveSettings(m.settings)
        m.top.navigate = CustomizeRoute(m.account.state.pro)
    else if id = "artist"
        m.top.navigate = { screen: "ArtistScreen", args: { artist: m.song.artist } }
    else
        index = m.top.args.index + 1
        if id = "previous" then index = m.top.args.index - 1
        entry = InPlaylist().entries[index]
        if entry <> invalid then m.top.navigate = { screen: "TabScreen", replace: true, args: { tabId: entry.tabId, playlistId: m.top.args.playlistId, index: index } }
    end if
end sub

' Closes the options
sub CloseOptions()
    m.options.visible = false
    m.top.SetFocus(true)
end sub

' The phone came or went: while it's there, it's told what the TV shows
sub OnCasting()
    m.tell.control = "stop"
    if m.cast.casting then m.tell.control = "start"
    TellPhone()
end sub

' Tells the phone what the TV shows, if this is the screen in front
sub TellPhone()
    if not m.cast.casting or m.song = invalid or not m.top.visible or m.layout = invalid or m.layout.result = invalid then return
    settings = View()
    place = m.reader.CallFunc("WhereNow", invalid)
    simplified = m.layout.profile <> invalid
    level = invalid
    if simplified then level = settings.simplify
    m.cast.CallFunc("Publish", {
        tabId: m.song.id,
        title: m.song.title,
        transpose: PositiveMod(m.transpose, 12),
        simplify: simplified,
        autoscroll: m.playing,
        progress: place.progress,
        ' the phone's text sizes are for a TV 540 units high
        fontSizeSp: settings.fontSize / 2,
        autoscrollSpeed: settings.speed / 10,
        useFlats: settings.useFlats,
        chords: m.chords,
        simplifyLevel: level,
        position: place.position
    })
end sub

' Takes over the settings the phone opened this tab with, if it did and they haven't been yet
sub TakePendingOpen()
    open = m.cast.pendingOpen
    if open = invalid or open.tabId <> m.top.args.tabId then return
    m.cast.pendingOpen = {}
    if IsNumber(open.transpose) then m.transpose = Int(open.transpose)
    if GetInterface(open.useFlats, "ifBoolean") <> invalid then m.phone.useFlats = open.useFlats
    if TextOr(open.instrument, "") <> ""
        m.phone.instrument = open.instrument
        m.phone.tuning = TextOr(open.tuning, "")
    end if
    SimplifyAsPhone(open.simplify = true, open.simplifyLevel, open.simplifyCustomization)
end sub

' Simplifies chords as the phone asks; a level it doesn't say is the one simplifying starts at
sub SimplifyAsPhone(enabled as boolean, level as dynamic, changes as dynamic)
    m.phone.simplify = OriginalLevel()
    custom = NoCustomization()
    if enabled
        m.phone.simplify = 1
        if IsNumber(level) then m.phone.simplify = Int(level)
        if m.phone.simplify < 0 then m.phone.simplify = 0
        if m.phone.simplify > OriginalLevel() then m.phone.simplify = OriginalLevel()
        custom = ReadPhoneCustomization(changes)
    end if
    m.phone.simplifyAdded = custom.added
    m.phone.simplifyRemoved = custom.removed
    m.phone.simplifyBass = custom.bass
    m.phone.simplifyRepeats = custom.repeats
end sub

' Does what the phone casting here asks
sub OnCastCommand(event as object)
    if not m.top.visible then return
    command = event.GetData()
    kind = command.type
    if kind = "ContentFallback"
        if m.wantsContent and command.tabId = m.top.args.tabId and TextOr(command.markup, "") <> ""
            m.wantsContent = false
            ShowTab(TabFromPhone(command))
        end if
        return
    end if
    if m.song = invalid then return
    if kind = "OpenTab"
        if command.tabId <> m.song.id then return
        TakePendingOpen()
        LayOut()
    else if kind = "Transpose" and IsNumber(command.steps)
        ' for this showing only, as on Android TV: the phone saves its own
        m.transpose = Int(command.steps)
        LayOut()
    else if kind = "Simplify"
        SimplifyAsPhone(command.enabled = true, command.level, command.customization)
        LayOut()
    else if kind = "UseFlats"
        m.phone.useFlats = command.enabled = true
        LayOut()
    else if kind = "PinChords"
        m.phone.showChords = GetInterface(command.chords, "ifArray") <> invalid and command.chords.Count() > 0
        LayOut()
    else if kind = "Zoom" and IsNumber(command.fontSizeSp)
        size = Int(command.fontSizeSp * 2 + 0.5)
        if size < MinFontSize() then size = MinFontSize()
        if size > MaxFontSize() then size = MaxFontSize()
        m.phone.fontSize = size
        LayOut()
    else if kind = "Autoscroll"
        if IsNumber(command.speed)
            m.phone.speed = command.speed * 10
            if m.phone.speed < 0 then m.phone.speed = 0
            if m.phone.speed > 10 then m.phone.speed = 10
        end if
        playing = m.playing
        if GetInterface(command.running, "ifBoolean") <> invalid then playing = command.running
        if IsNumber(command.speed) or playing <> m.playing then SetPlaying(playing)
    else if kind = "ScrollBy"
        if IsNumber(command.pages) and command.pages <> 0 then m.reader.CallFunc("ScrollScreens", command.pages)
        if IsNumber(command.lines) and command.lines <> 0 then m.reader.CallFunc("ScrollLines", Int(command.lines))
    else if kind = "SeekTo" and IsNumber(command.percent)
        m.reader.CallFunc("SeekTo", { percent: command.percent, position: command.position })
    end if
    TellPhone()
end sub

' The tab in a ContentFallback, as from ReadTab
function TabFromPhone(command as object) as object
    found = ReadTab({ tabs: [{ id: command.tabId, content: command.markup, song_name: command.songName, artist_name: command.artistName, type: command.tabType, tuning: command.tuning, capo: command.capo }] })
    return found
end function

' Adds the tab to the favorites, or takes it out; "" or why it couldn't
function ToggleFavorite() as string
    index = FindEntry(m.account.library.favorites, m.song.id)
    change = { op: "add", entry: NewEntry(m.song, m.transpose) }
    if index >= 0 then change = { op: "remove", tabId: m.song.id, index: index }
    return m.account.CallFunc("Edit", { playlistId: FavoritesId(), change: change })
end function

' Left and right pick from 1 to 5 stars and OK saves them
sub ChangeRating(change as object)
    if not m.account.state.signedIn
        if change.ok
            CloseOptions()
            m.top.navigate = { screen: "AccountScreen", args: {} }
        end if
    else if not change.ok
        stars = m.pickedStars
        if stars = 0 and m.myStars > 0 then stars = m.myStars
        stars = stars + change.step
        if stars < 1 then stars = 1
        if stars > 5 then stars = 5
        m.pickedStars = stars
    else if m.pickedStars > 0
        m.account.CallFunc("Ask", { action: "rate", tabId: m.song.id, stars: m.pickedStars })
    end if
end sub

' Something asked of the account came back
sub OnAccountAnswer()
    answer = m.account.answer
    isThisTab = answer.data <> invalid and answer.data.tabId = m.top.args.tabId
    if answer.action = "tab" and isThisTab
        if answer.data.song <> invalid
            ShowTab(answer.data.song)
        else if answer.status = "ok"
            TabMissing()
        else
            ShowFailure("Couldn't load the tab. Check the internet connection, then press OK to try again.", true)
        end if
    else if (answer.action = "myRating" or answer.action = "rate") and isThisTab and answer.status = "ok"
        m.myStars = answer.data.stars
        if answer.action = "rate" then m.pickedStars = 0
        if m.options.visible then ShowOptions()
    else if (answer.action = "rate" or answer.action = "saved" or answer.action = "signedOut") and answer.message <> "" and m.top.visible
        ShowMessage("Tabs Lite", [answer.message], ["OK"])
    end if
end sub

' The screen came to the front
sub OnShown()
    ' the same settings can be changed from a tab opened over this one
    before = FormatJson(m.settings)
    m.settings = LoadSettings()
    if m.song <> invalid and FormatJson(m.settings) <> before then LayOut()
    m.top.SetFocus(true)
end sub

' The remote while the options are closed; Back, or * again, closes them
function OnKeyEvent(key as string, press as boolean) as boolean
    m.hold.control = "stop"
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
            CloseOptions()
            return true
        end if
        if key <> "play" then return false
    end if

    if key = "play" or key = "OK"
        SetPlaying(not m.playing)
    else if key = "options"
        m.options.CallFunc("Reset", invalid)
        ShowOptions()
        if m.account.state.signedIn and m.myStars < 0 then m.account.CallFunc("Ask", { action: "myRating", tabId: m.song.id })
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
        HoldSpeed(-1)
    else if key = "right"
        HoldSpeed(1)
    else
        return false
    end if
    return true
end function
