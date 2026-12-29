' Colors the panel
sub Init()
    m.rows = m.top.FindNode("rows")
    m.focus = m.top.FindNode("focus")
    m.heading = m.top.FindNode("heading")
    m.top.FindNode("panel").color = Theme().surface
    m.heading.color = Theme().text
    m.focus.color = Theme().focused
    m.index = 0
    m.first = 0
    m.hold = m.top.FindNode("hold")
    m.hold.ObserveField("fire", "OnHold")
    ShowTitle()
    PlaceFocus()
end sub

' Shows the heading
sub ShowTitle()
    m.heading.text = m.top.title
end sub

' Highlights the first option
sub Reset(_nothing = invalid as dynamic)
    m.index = 0
    m.first = 0
    if m.top.options <> invalid then ShowOptions()
end sub

' Shows the options that fit, and their values
sub ShowOptions()
    count = m.top.options.Count()
    if m.index >= count then m.index = 0
    if m.index < m.first then m.first = m.index
    if m.index >= m.first + m.top.visibleRows then m.first = m.index - m.top.visibleRows + 1
    while m.rows.GetChildCount() < m.top.visibleRows
        row = m.rows.CreateChild("Group")
        row.translation = [0, (m.rows.GetChildCount() - 1) * 108]
        label = row.CreateChild("Label")
        label.font = "font:SmallSystemFont"
        label.color = Theme().muted
        label.translation = [0, 10]
        value = row.CreateChild("Label")
        value.font = "font:MediumBoldSystemFont"
        value.color = Theme().text
        value.translation = [0, 44]
        value.width = 564
    end while
    for i = 0 to m.top.visibleRows - 1
        row = m.rows.GetChild(i)
        option = m.top.options[m.first + i]
        row.visible = option <> invalid
        if option <> invalid
            row.GetChild(0).text = option.label
            row.GetChild(1).text = option.value
        end if
    end for
    PlaceFocus()
end sub

' Moves the highlight to the current option
sub PlaceFocus()
    m.focus.visible = m.top.active
    m.focus.translation = [24, 160 + (m.index - m.first) * 108]
end sub

' Up and down move the highlight; left, right and OK ask for a change
function OnKeyEvent(key as string, press as boolean) as boolean
    m.hold.control = "stop"
    if not press then return false
    if key = "up" or key = "down"
        moved = m.index + 1
        if key = "up" then moved = m.index - 1
        if moved >= 0 and moved < m.top.options.Count() then m.index = moved
        ShowOptions()
        return true
    end if
    if key = "left" or key = "right" or key = "OK"
        change = { id: m.top.options[m.index].id, step: 1, ok: key = "OK" }
        if key = "left" then change.step = -1
        m.top.change = change
        ' the speed's steps are small, so holding the button keeps going
        if change.id = "speed"
            m.heldChange = change
            m.heldTicks = 0
            m.hold.control = "start"
        end if
        return true
    end if
    return false
end function

' The button is still held; a press must be able to end before it counts as that, and its release goes elsewhere if the focus moved
sub OnHold()
    m.heldTicks = m.heldTicks + 1
    if not m.top.HasFocus()
        m.hold.control = "stop"
    else if m.heldTicks >= 4
        m.top.change = m.heldChange
    end if
end sub
