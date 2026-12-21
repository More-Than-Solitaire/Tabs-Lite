' The settings for showing tabs, which Home and an open tab change with the same rows

' What each setting is until it's changed
function DefaultSettings() as object
    return {
        fontSize: 32,
        speed: 5,
        useFlats: false,
        simplify: OriginalLevel(),
        showChords: true,
        instrument: "guitar",
        tuning: "",
        notation: "english",
        sortFavorites: "Date added",
        sortPlaylists: "Title"
    }
end function

' The settings, with the defaults for any that aren't saved or make no sense
function LoadSettings() as object
    settings = DefaultSettings()
    section = CreateObject("roRegistrySection", "settings")
    if not section.Exists("settings") then return settings
    saved = ReadJson(section.Read("settings"))
    if saved = invalid then return settings
    for each key in settings
        if Type(saved[key]) <> "<uninitialized>" and saved[key] <> invalid
            if GetInterface(settings[key], "ifInt") <> invalid
                if IsNumber(saved[key]) then settings[key] = Int(saved[key])
            else if GetInterface(settings[key], "ifString") <> invalid
                if GetInterface(saved[key], "ifString") <> invalid then settings[key] = saved[key]
            else if GetInterface(saved[key], "ifBoolean") <> invalid
                settings[key] = saved[key]
            end if
        end if
    end for
    if settings.fontSize < MinFontSize() or settings.fontSize > MaxFontSize() then settings.fontSize = DefaultSettings().fontSize
    if settings.speed < 1 or settings.speed > 9 then settings.speed = DefaultSettings().speed
    if settings.simplify < 0 or settings.simplify > OriginalLevel() then settings.simplify = OriginalLevel()
    return settings
end function

' Saves settings as LoadSettings returns them
sub SaveSettings(settings as object)
    section = CreateObject("roRegistrySection", "settings")
    section.Write("settings", FormatJson(settings))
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

' The rows of an OptionsPanel that change settings; pro is whether the account has Tabs Lite Pro
function SettingRows(settings as object, pro as boolean) as object
    choice = ChordChoice(settings.instrument, settings.tuning, pro)
    spelling = "Sharps, or as written"
    if settings.useFlats then spelling = "Flats"
    shown = "Hidden"
    if settings.showChords then shown = "Shown"
    notation = Notations()[0].label
    for each other in Notations()
        if other.id = settings.notation then notation = other.label
    end for
    rows = [
        { id: "simplify", label: "Simplify chords", value: LevelNames()[settings.simplify] },
        { id: "useFlats", label: "Sharps or flats", value: spelling },
        { id: "notation", label: "Chord names", value: notation },
        { id: "showChords", label: "Chord diagrams", value: shown },
        { id: "instrument", label: "Instrument", value: choice.instrument.label }
    ]
    ' the other tunings need Pro, so without it there's nothing to choose
    if pro and choice.instrument.tunings.Count() > 1 then rows.Push({ id: "tuning", label: "Chord tuning", value: choice.tuning.name })
    rows.Push({ id: "fontSize", label: "Text size", value: settings.fontSize.ToStr() })
    rows.Push({ id: "speed", label: "Autoscroll speed", value: settings.speed.ToStr() })
    return rows
end function

' Changes the setting of a row by a step of -1 or 1; false if id isn't a setting's, or it's at its limit
function StepSetting(settings as object, id as string, stepBy as integer, pro as boolean) as boolean
    if id = "useFlats" or id = "showChords"
        settings[id] = not settings[id]
    else if id = "simplify"
        level = settings.simplify + stepBy
        if level < 0 or level > OriginalLevel() then return false
        settings.simplify = level
    else if id = "notation"
        settings.notation = StepThrough(Notations(), "id", settings.notation, stepBy, pro).id
    else if id = "instrument"
        settings.instrument = StepThrough(Instruments(), "id", ChordChoice(settings.instrument, "", pro).instrument.id, stepBy, pro).id
        settings.tuning = ""
    else if id = "tuning"
        choice = ChordChoice(settings.instrument, settings.tuning, pro)
        settings.tuning = StepThrough(choice.instrument.tunings, "notes", choice.tuning.notes, stepBy, pro).notes
    else if id = "fontSize"
        size = settings.fontSize + stepBy * 4
        if size < MinFontSize() or size > MaxFontSize() then return false
        settings.fontSize = size
    else if id = "speed"
        speed = settings.speed + stepBy
        if speed < 1 or speed > 9 then return false
        settings.speed = speed
    else
        return false
    end if
    return true
end function

' How fast autoscroll moves at a speed from 1 to 9, in 1080p pixels a second: the Android TV app's curve (AutoscrollSpeed.kt), whose middle is 5
function AutoscrollPixelsPerSecond(speed as integer) as float
    exponent = Log(73 / 14) / Log(2)
    delayMs = 1 + 73 * ((1 - speed / 10) ^ exponent)
    return 1000 / delayMs * 2 / 2.75
end function
