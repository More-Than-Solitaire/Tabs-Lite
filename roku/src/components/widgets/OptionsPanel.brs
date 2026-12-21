' Colors the panel
sub Init()
    m.rows = m.top.FindNode("rows")
    m.focus = m.top.FindNode("focus")
    m.top.FindNode("panel").color = Theme().surface
    m.top.FindNode("heading").color = Theme().text
    m.focus.color = Theme().focused
    m.index = 0
    PlaceFocus()
end sub

' Shows the options and their values, keeping the highlighted one
sub ShowOptions()
    count = m.top.options.Count()
    while m.rows.GetChildCount() < count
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
        value.width = 524
    end while
    for i = 0 to count - 1
        row = m.rows.GetChild(i)
        row.GetChild(0).text = m.top.options[i].label
        row.GetChild(1).text = m.top.options[i].value
    end for
end sub

' Moves the highlight to the current option
sub PlaceFocus()
    m.focus.translation = [24, 170 + m.index * 108]
end sub

' Up and down move the highlight; left, right and OK ask for a change
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    if key = "up" or key = "down"
        moved = m.index + 1
        if key = "up" then moved = m.index - 1
        if moved >= 0 and moved < m.top.options.Count() then m.index = moved
        PlaceFocus()
        return true
    end if
    if key = "left" or key = "right" or key = "OK"
        change = { id: m.top.options[m.index].id, step: 1 }
        if key = "left" then change.step = -1
        m.top.change = change
        return true
    end if
    return false
end function
