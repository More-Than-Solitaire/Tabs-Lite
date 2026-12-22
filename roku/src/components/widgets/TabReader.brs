' Sets up an empty reader
sub Init()
    m.content = m.top.FindNode("content")
    m.scroll = m.top.FindNode("scroll")
    m.path = m.top.FindNode("path")
    m.refresh = m.top.FindNode("refresh")
    m.glide = m.top.FindNode("glide")
    m.glidePath = m.top.FindNode("glidePath")
    m.scroll.ObserveField("state", "OnScrollState")
    m.refresh.ObserveField("fire", "DrawVisibleRows")
    m.drawn = {}
    m.tops = []
    m.contentHeight = 0
    m.running = false
end sub

' How many characters fit across, at the current text size
function Columns() as integer
    return Int(m.top.width / CharacterWidth())
end function

' The width of a character, measured since fonts don't scale exactly with their size
function CharacterWidth() as float
    if m.measuredSize <> m.top.fontSize
        label = CreateObject("roSGNode", "Label")
        label.font = MonoFont(m.top.fontSize)
        label.text = String(50, "M")
        m.measuredWidth = label.BoundingRect().width / 50
        if m.measuredWidth <= 0 then m.measuredWidth = m.top.fontSize * 0.6
        m.measuredSize = m.top.fontSize
    end if
    return m.measuredWidth
end function

' Lays the rows out from the top, at the same share of the way through the tab as before
sub ShowRows()
    share = 0
    if m.contentHeight > 0 then share = CurrentPosition() / m.contentHeight
    wasRunning = m.running
    StopScroll()
    m.top.clippingRect = [0, 0, m.top.width, m.top.height]
    m.content.RemoveChildrenIndex(m.content.GetChildCount(), 0)
    m.drawn = {}
    m.font = MonoFont(m.top.fontSize)
    m.chordFont = MonoFont(m.top.fontSize, true)
    m.lineHeight = Int(m.top.fontSize * 1.4)
    m.tops = []
    y = 0
    for each row in m.top.rows
        if row.gap then y = y + m.lineHeight * 0.7
        m.tops.Push(y)
        y = y + m.lineHeight
        if row.above.Count() > 0 then y = y + m.lineHeight
    end for
    m.contentHeight = y
    MoveTo(share * y)
    if wasRunning then StartScroll()
end sub

' How far down the tab the top of the reader is, in pixels
function CurrentPosition() as float
    return -m.content.translation[1]
end function

' The furthest down the reader goes: the last lines are then in its upper half, where they're easy to read
function LastPosition() as float
    last = m.contentHeight - m.top.height / 2
    if m.contentHeight <= m.top.height or last < 0 then return 0
    return last
end function

' Jumps to a position in pixels, or the nearest there is
sub MoveTo(position as float)
    if position > LastPosition() then position = LastPosition()
    if position < 0 then position = 0
    m.glide.control = "stop"
    m.content.translation = [0, -position]
    DrawVisibleRows()
end sub

' Makes the rows on and near the screen and drops the others: a TV can't hold every label of a long tab
sub DrawVisibleRows()
    if m.tops.Count() = 0 then return
    from = CurrentPosition() - m.top.height
    upTo = CurrentPosition() + m.top.height * 2
    for each key in m.drawn.Keys()
        y = m.tops[Val(key, 10)]
        if y < from or y > upTo
            m.content.RemoveChild(m.drawn[key])
            m.drawn.Delete(key)
        end if
    end for
    for i = FirstRowAfter(from) to m.tops.Count() - 1
        if m.tops[i] > upTo then exit for
        key = i.ToStr()
        if not m.drawn.DoesExist(key) then m.drawn[key] = DrawRow(m.top.rows[i], m.tops[i])
    end for
end sub

' The index of the first row at y or below, or the last row's
function FirstRowAfter(y as float) as integer
    low = 0
    high = m.tops.Count() - 1
    while low < high
        middle = (low + high) \ 2
        if m.tops[middle] < y
            low = middle + 1
        else
            high = middle
        end if
    end while
    return low
end function

' Adds a row at y; the group it's in
function DrawRow(row as object, y as float) as object
    group = m.content.CreateChild("Group")
    group.translation = [0, y]
    textTop = 0
    if row.above.Count() > 0 then textTop = m.lineHeight
    for each chord in row.above
        DrawText(group, chord.chord, chord.column, 0, m.chordFont, Theme().accent)
    end for
    if row.text.Trim() <> "" then DrawText(group, row.text, 0, textTop, m.font, Theme().text)
    for each chord in row.inline
        DrawText(group, chord.chord, chord.column, textTop, m.chordFont, Theme().accent)
    end for
    return group
end function

' Adds text to group, starting at a column of characters
sub DrawText(group as object, text as string, column as integer, y as float, font as object, color as string)
    label = group.CreateChild("Label")
    label.font = font
    label.color = color
    label.text = text
    label.translation = [column * CharacterWidth(), y]
end sub

' Scrolls by a number of lines; negative scrolls up
sub ScrollLines(count as integer)
    ScrollBy(count * m.top.fontSize * 1.4)
end sub

' Scrolls by a number of screens, less a little so the last lines read stay in view; negative scrolls up
sub ScrollPages(count as integer)
    ScrollBy(count * m.top.height * 0.85)
end sub

' Scrolls by a share of the screen, as the phone says it; negative scrolls up
sub ScrollScreens(share as float)
    ScrollBy(share * m.top.height)
end sub

' Goes back to the start of the tab
sub ScrollToTop()
    ScrollBy(-m.contentHeight)
end sub

' Scrolls by a distance in pixels; autoscroll goes on from there
sub ScrollBy(distance as float)
    wasRunning = m.running
    StopScroll()
    MoveTo(CurrentPosition() + distance)
    if wasRunning then StartScroll()
end sub

' Where the reader is
function WhereNow(_nothing = invalid as dynamic) as object
    place = { progress: 0.0, position: 0.0 }
    if m.tops.Count() = 0 then return place
    if LastPosition() > 0 then place.progress = CurrentPosition() / LastPosition()
    if place.progress > 1 then place.progress = 1.0
    blocks = m.top.blockRows
    for i = 0 to blocks.Count() - 1
        top = BlockTop(i)
        bottom = BlockTop(i + 1)
        if CurrentPosition() >= top and CurrentPosition() < bottom then place.position = i + (CurrentPosition() - top) / (bottom - top)
    end for
    return place
end function

' How far down a content block starts, in pixels; past the last one, the end of the tab
function BlockTop(index as integer) as float
    if index <= 0 then return 0
    if index >= m.top.blockRows.Count() then return m.contentHeight
    row = m.top.blockRows[index]
    if row >= m.tops.Count() then return m.contentHeight
    return m.tops[row]
end function

' Goes to a place the phone asks for. It asks often while its user drags or plays, so short ways are moved smoothly.
sub SeekTo(place as object)
    if m.tops.Count() = 0 then return
    if IsNumber(place.position)
        block = Int(place.position)
        target = BlockTop(block) + (place.position - block) * (BlockTop(block + 1) - BlockTop(block))
    else
        target = place.percent * LastPosition()
    end if
    if target > LastPosition() then target = LastPosition()
    if target < 0 then target = 0
    wasRunning = m.running
    StopScroll()
    if wasRunning or Abs(target - CurrentPosition()) > m.top.height
        MoveTo(target)
    else
        m.glidePath.keyValue = [m.content.translation, [0, -target]]
        m.glide.control = "start"
        ' the rows drawn reach a screen further, so there's time for the ones it uncovers
        m.refresh.control = "start"
    end if
    if wasRunning then StartScroll()
end sub

' Starts autoscroll, changes its speed, or stops it
sub OnAutoscroll()
    StopScroll()
    if m.top.autoscroll > 0 then StartScroll()
end sub

' Scrolls to the end at the autoscroll speed. One animation does it, as the TV draws those smoothly by itself.
sub StartScroll()
    distance = LastPosition() - CurrentPosition()
    if distance < 1
        m.top.atEnd = true
        return
    end if
    m.running = true
    m.path.keyValue = [m.content.translation, [0, -LastPosition()]]
    m.scroll.duration = distance / m.top.autoscroll
    m.scroll.control = "start"
    m.refresh.control = "start"
end sub

' Stops where it is, without saying autoscroll ended
sub StopScroll()
    m.running = false
    m.scroll.control = "stop"
    m.glide.control = "stop"
    m.refresh.control = "stop"
end sub

' The animation ended by itself: the end of the tab
sub OnScrollState()
    if m.scroll.state <> "stopped" or not m.running then return
    StopScroll()
    DrawVisibleRows()
    m.top.atEnd = true
end sub
