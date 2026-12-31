' The settings for showing tabs and the tuner, which Home and an open tab change with the same rows

' What each setting is until it's changed
function DefaultSettings() as object
    return {
        fontSize: 32,
        speed: 5.0,
        useFlats: false,
        simplify: OriginalLevel(),
        simplifyAdded: [],
        simplifyRemoved: [],
        simplifyBass: "",
        simplifyRepeats: "",
        showChords: true,
        instrument: "guitar",
        tuning: "",
        notation: "english",
        tunerTuning: "guitar_standard",
        tunerChromatic: false,
        tunerA4: 440,
        sortPopular: "Popularity",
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
            else if GetInterface(settings[key], "ifFloat") <> invalid
                if IsNumber(saved[key]) then settings[key] = saved[key]
            else if GetInterface(settings[key], "ifString") <> invalid
                if GetInterface(saved[key], "ifString") <> invalid then settings[key] = saved[key]
            else if GetInterface(settings[key], "ifArray") <> invalid
                if GetInterface(saved[key], "ifArray") <> invalid then settings[key] = saved[key]
            else if GetInterface(saved[key], "ifBoolean") <> invalid
                settings[key] = saved[key]
            end if
        end if
    end for
    if settings.fontSize < MinFontSize() or settings.fontSize > MaxFontSize() then settings.fontSize = DefaultSettings().fontSize
    if settings.speed < 0 or settings.speed > 10 then settings.speed = DefaultSettings().speed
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
    ' the longest level names leave no room after them
    simplifyLabel = "Simplify chords"
    if pro and IsCustomized(Customization(settings)) then simplifyLabel = simplifyLabel + " (custom)"
    customize = "Customize..."
    if not pro then customize = "Needs Tabs Lite Pro"
    rows = [
        { id: "simplify", label: simplifyLabel, value: LevelNames()[settings.simplify] },
        { id: "useFlats", label: "Sharps or flats", value: spelling },
        { id: "notation", label: "Chord names", value: notation },
        { id: "showChords", label: "Chord diagrams", value: shown },
        { id: "instrument", label: "Instrument", value: choice.instrument.label }
    ]
    ' a build without accounts has no way to get Pro
    if pro or HasAccounts()
        rows.Push({ id: "customize", label: "Chords to keep", value: customize })
    end if
    ' the other tunings need Pro, so without it there's nothing to choose
    if pro and choice.instrument.tunings.Count() > 1 then rows.Push({ id: "tuning", label: "Chord tuning", value: choice.tuning.name })
    rows.Push({ id: "fontSize", label: "Text size", value: settings.fontSize.ToStr() })
    rows.Push({ id: "speed", label: "Autoscroll speed", value: SpeedText(settings.speed) })
    return rows
end function

' Where "Chords to keep" leads: to picking them, or to getting Pro, which that needs
function CustomizeRoute(pro as boolean) as object
    if pro then return { screen: "SimplifyScreen", args: {} }
    return { screen: "AccountScreen", args: {} }
end function

' The changes made to what the simplify level does, for CustomProfile
function Customization(settings as object) as object
    return { added: settings.simplifyAdded, removed: settings.simplifyRemoved, bass: settings.simplifyBass, repeats: settings.simplifyRepeats }
end function

' How to simplify chords as settings say, a profile for LayoutTask, or invalid to leave them as written. Changes to a level need Pro.
function SimplifyProfile(settings as object, pro as boolean) as object
    if pro and IsCustomized(Customization(settings)) then return CustomProfile(settings.simplify, Customization(settings))
    if settings.simplify >= OriginalLevel() then return invalid
    return ProfileForLevel(settings.simplify)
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
        speed = SpeedStep(settings.speed, stepBy)
        if speed = settings.speed then return false
        settings.speed = speed
    else
        return false
    end if
    return true
end function

' The autoscroll speed a step of -1 or 1 from speed, on multiples of 0.2 from 0 to 10: the apps' steps (AutoscrollSpeed.kt)
function SpeedStep(speed as float, stepBy as integer) as float
    steps = Int(speed * 5 + 0.5) + stepBy
    if steps < 0 then steps = 0
    if steps > 50 then steps = 50
    return steps / 5
end function

' An autoscroll speed as it's shown, to one decimal
function SpeedText(speed as float) as string
    return (Int(speed * 10 + 0.5) / 10).ToStr()
end function

' How fast autoscroll moves at a speed from 0, stopped, to 10, in 1080p pixels a second: the Android TV app's curve (AutoscrollSpeed.kt), whose middle is 5
function AutoscrollPixelsPerSecond(speed as float) as float
    if speed <= 0 then return 0
    exponent = Log(76.7 / 15.4) / Log(2)
    delayMs = 1.8 + 76.7 * ((1 - speed / 10) ^ exponent)
    return 1000 / delayMs * 2 / 2.75
end function
