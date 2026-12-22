' Shows what's kept now
sub Init()
    m.panel = m.top.FindNode("options")
    m.text = m.top.FindNode("text")
    m.text.color = Theme().text
    m.settings = LoadSettings()
    m.panel.ObserveField("change", "OnChange")
    m.top.ObserveField("shown", "OnShown")
    ShowKept()
end sub

' The kinds of chord to pick from, in the phone app's order, each {id, name}. Major chords are always kept.
function QualityNames() as object
    return [
        { id: "minor", name: "Minor (Cm)" },
        { id: "dom7", name: "Seventh (C7)" },
        { id: "min7", name: "Minor seventh (Cm7)" },
        { id: "maj7", name: "Major seventh (Cmaj7)" },
        { id: "sus4", name: "Suspended fourth (Csus4)" },
        { id: "sus2", name: "Suspended second (Csus2)" },
        { id: "dim", name: "Diminished (Cdim)" },
        { id: "aug", name: "Augmented (Caug)" },
        { id: "power", name: "Power chord (C5)" },
        { id: "six", name: "Sixth (C6)" },
        { id: "minorSix", name: "Minor sixth (Cm6)" },
        { id: "add9", name: "Added ninth (Cadd9)" },
        { id: "sevenSus4", name: "Seventh suspended (C7sus4)" },
        { id: "minMaj7", name: "Minor major seventh (Cm(maj7))" },
        { id: "dim7", name: "Diminished seventh (Cdim7)" },
        { id: "halfDim", name: "Half diminished (Cm7b5)" }
    ]
end function

' "Kept" or not
function KeptText(kept as boolean) as string
    if kept then return "Kept"
    return "Simplified"
end function

' Lists the kinds of chord and what becomes of them
sub ShowKept()
    custom = Customization(m.settings)
    m.profile = CustomProfile(m.settings.simplify, custom)
    rows = []
    for each quality in QualityNames()
        rows.Push({ id: quality.id, label: quality.name, value: KeptText(m.profile.kept.DoesExist(quality.id)) })
    end for
    rows.Push({ id: "bass", label: "Bass notes (D/F#)", value: KeptText(m.profile.keepBass) })
    rows.Push({ id: "repeats", label: "Repeated chords", value: KeptText(not m.profile.removeRepeats) })
    rows.Push({ id: "reset", label: "Undo these changes", value: "Go back to the level's own" })
    m.panel.options = rows
    changed = "Nothing is changed from that level."
    if IsCustomized(custom) then changed = "You've changed which chords it keeps."
    m.text.text = "Starting from: " + LevelNames()[m.settings.simplify] + Chr(10) + Chr(10) + changed + Chr(10) + Chr(10) + "Chords that aren't kept become the closest simpler chord: without sevenths, Am7 becomes Am."
end sub

' Keeps or simplifies the kind of chord picked, or undoes all changes
sub OnChange()
    id = m.panel.change.id
    custom = Customization(m.settings)
    if id = "reset"
        custom = NoCustomization()
    else if id = "bass"
        custom.bass = "keep"
        if m.profile.keepBass then custom.bass = "drop"
    else if id = "repeats"
        custom.repeats = "drop"
        if m.profile.removeRepeats then custom.repeats = "keep"
    else
        custom = WithQuality(custom, id, not m.profile.kept.DoesExist(id))
    end if
    m.settings.simplifyAdded = custom.added
    m.settings.simplifyRemoved = custom.removed
    m.settings.simplifyBass = custom.bass
    m.settings.simplifyRepeats = custom.repeats
    SaveSettings(m.settings)
    ShowKept()
end sub

' The screen came to the front
sub OnShown()
    m.panel.SetFocus(true)
end sub
