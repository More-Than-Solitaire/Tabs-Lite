' Shows the tuning, waiting for OK
sub Init()
    m.note = m.top.FindNode("note")
    m.advice = m.top.FindNode("advice")
    m.needle = m.top.FindNode("needle")
    m.strings = m.top.FindNode("strings")
    m.hint = m.top.FindNode("hint")
    m.options = m.top.FindNode("options")
    colors = Theme()
    m.top.FindNode("heading").color = colors.accent
    m.top.FindNode("tuning").color = colors.text
    m.top.FindNode("track").color = colors.focused
    m.top.FindNode("middle").color = colors.muted
    m.note.color = colors.accent
    m.note.font = MonoFont(180, true)
    m.advice.color = colors.text
    m.needle.color = colors.accent
    m.hint.color = colors.muted
    m.settings = LoadSettings()
    m.account = m.global.account
    m.listening = false
    m.tracker = {}
    m.top.focusable = true
    m.options.ObserveField("change", "OnChange")
    m.top.ObserveField("shown", "OnShown")
    ShowTuning()
end sub

' Shows the tuning's strings
sub ShowTuning()
    m.choice = TunerChoice(m.settings.tunerTuning, m.account.state.pro)
    chromatic = m.settings.tunerChromatic
    title = m.choice.instrument.label + ", " + m.choice.tuning.name
    if chromatic then title = "Any note"
    if TunerA4() <> 440 then title = title + "   A4 = " + TunerA4().ToStr() + " Hz"
    m.top.FindNode("tuning").text = title
    m.strings.RemoveChildrenIndex(m.strings.GetChildCount(), 0)
    if not chromatic
        count = m.choice.tuning.strings.Count()
        for i = 0 to count - 1
            label = m.strings.CreateChild("Label")
            label.width = 130
            label.horizAlign = "center"
            label.font = MonoFont(48, true)
            label.translation = [960 - count * 65 + i * 130, 0]
            label.text = NoteWithOctave(m.choice.tuning.strings[i], m.settings.useFlats, m.settings.notation)
        end for
    end if
    ShowReading(invalid)
end sub

' The pitch of A4 to tune to, in Hz; changing it needs Pro
function TunerA4() as integer
    if m.account.state.pro then return m.settings.tunerA4
    return 440
end function

' Shows how far the string is off, or what to do if nothing is heard
sub ShowReading(reading as object)
    m.needle.visible = reading <> invalid
    for i = 0 to m.strings.GetChildCount() - 1
        m.strings.GetChild(i).color = Theme().muted
        if reading <> invalid and reading.string = i then m.strings.GetChild(i).color = Theme().accent
    end for
    if reading = invalid
        m.note.text = ""
        m.advice.text = "Hold OK on the remote and pluck one string"
        if m.listening then m.advice.text = "Listening..."
        m.hint.text = "Hold the remote close to the instrument. It listens only while you hold OK.   *: instrument and tuning"
        return
    end if
    m.note.text = NoteWithOctave(reading.target, m.settings.useFlats, m.settings.notation)
    cents = reading.cents
    if cents > 50 then cents = 50
    if cents < -50 then cents = -50
    m.needle.translation = [950 + cents * 10, 560]
    if reading.inTune
        m.advice.text = "In tune"
    else if reading.cents < 0
        m.advice.text = "Too low: tighten the string"
    else
        m.advice.text = "Too high: loosen the string"
    end if
end sub

' Listens for as long as OK is held
sub StartListening()
    if m.listening then return
    m.listening = true
    m.tracker = {}
    ShowReading(invalid)
    m.task = CreateObject("roSGNode", "TunerTask")
    m.task.ObserveField("heard", "OnHeard")
    m.task.ObserveField("done", "OnDone")
    m.task.control = "RUN"
end sub

' Shows what was heard; a moment without a clear note keeps the last one
sub OnHeard()
    strings = m.choice.tuning.strings
    if m.settings.tunerChromatic then strings = []
    reading = TrackPitch(m.tracker, m.task.heard.pitch, strings, TunerA4())
    if reading <> invalid then ShowReading(reading)
end sub

' OK was let go; the last reading stays
sub OnDone()
    m.listening = false
    if m.task.opened then return
    ShowReading(invalid)
    m.advice.text = "The remote's microphone isn't available"
    m.hint.text = "You need a Roku remote with a microphone, and to let Tabs Lite use it: Settings, Privacy, Microphone."
end sub

' Shows the options with their current values
sub ShowOptions()
    listenFor = "The tuning's strings"
    if m.settings.tunerChromatic then listenFor = "Any note"
    rows = [
        { id: "instrument", label: "Instrument", value: m.choice.instrument.label },
        { id: "tuning", label: "Tuning", value: m.choice.tuning.name },
        { id: "listenFor", label: "Listen for", value: listenFor }
    ]
    if m.account.state.pro then rows.Push({ id: "a4", label: "Pitch of A4", value: TunerA4().ToStr() + " Hz" })
    m.options.options = rows
end sub

' Changes the option the panel asks to
sub OnChange()
    change = m.options.change
    pro = m.account.state.pro
    if change.id = "instrument"
        m.settings.tunerTuning = StepThrough(TunerInstruments(), "id", m.choice.instrument.id, change.step, pro).tunings[0].id
    else if change.id = "tuning"
        m.settings.tunerTuning = StepThrough(m.choice.instrument.tunings, "id", m.choice.tuning.id, change.step, pro).id
    else if change.id = "listenFor"
        m.settings.tunerChromatic = not m.settings.tunerChromatic
    else if change.id = "a4"
        a4 = m.settings.tunerA4 + change.step
        ' as far as the phone app goes
        if a4 >= 415 and a4 <= 466 then m.settings.tunerA4 = a4
    end if
    SaveSettings(m.settings)
    m.tracker = {}
    ShowTuning()
    ShowOptions()
end sub

' The screen came to the front
sub OnShown()
    m.top.SetFocus(true)
end sub

' OK listens; * opens the options, and closes them as Back does
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if m.options.visible
        if key <> "options" and key <> "back" then return false
        m.options.visible = false
        m.top.SetFocus(true)
        return true
    end if
    if key = "OK"
        StartListening()
    else if key = "options"
        m.options.CallFunc("Reset", invalid)
        ShowOptions()
        m.options.visible = true
        m.options.SetFocus(true)
    else
        return false
    end if
    return true
end function
