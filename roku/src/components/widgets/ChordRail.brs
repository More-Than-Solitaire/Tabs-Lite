' The most diagrams shown: more would be too small to read from a couch
function MaxDiagrams() as integer
    return 16
end function

' Draws the diagrams, in the order the tab uses the chords
sub ShowChords()
    m.top.RemoveChildrenIndex(m.top.GetChildCount(), 0)
    count = m.top.chords.Count()
    if count > MaxDiagrams() then count = MaxDiagrams()
    if count = 0 then return
    rows = (count + 1) \ 2
    if rows < 4 then rows = 4
    cellHeight = m.top.height / rows
    for i = 0 to count - 1
        cell = m.top.CreateChild("Group")
        cell.translation = [(i mod 2) * m.top.width / 2, (i \ 2) * cellHeight]
        DrawChord(cell, m.top.chords[i], m.top.width / 2 - 20, cellHeight - 14)
    end for
end sub

' Draws a chord's name and shape in cell
sub DrawChord(cell as object, chord as object, width as float, height as float)
    nameHeight = height * 0.2
    name = AddLabel(cell, chord.name, 0, 0, width, nameHeight, Theme().accent)
    name.width = width
    if chord.note <> "" then name.text = chord.name + " " + chord.note

    diagram = chord.diagram
    markSize = height * 0.1
    top = nameHeight + markSize + 4
    rowHeight = (height - top) / diagram.fretCount
    left = 26
    gap = (width - left - 10) / (diagram.strings - 1)
    ' however few strings, their dots stay round and apart
    if gap > rowHeight then gap = rowHeight
    right = left + gap * (diagram.strings - 1)

    for fret = 0 to diagram.fretCount
        thickness = 2
        if fret = 0 and diagram.firstFret = 1 then thickness = 6
        AddLine(cell, left, top + fret * rowHeight - thickness / 2, right - left, thickness)
    end for
    for i = 0 to diagram.strings - 1
        AddLine(cell, left + i * gap - 1, top, 2, rowHeight * diagram.fretCount)
    end for
    if diagram.firstFret > 1 then AddLabel(cell, diagram.firstFret.ToStr(), 0, top + rowHeight / 2 - markSize * 0.7, left - 8, markSize, Theme().muted)

    for each position in diagram.open
        AddLabel(cell, "o", left + position * gap - gap / 2, nameHeight, gap, markSize, Theme().muted)
    end for
    for each position in diagram.muted
        AddLabel(cell, "x", left + position * gap - gap / 2, nameHeight, gap, markSize, Theme().muted)
    end for

    size = gap * 0.8
    if size > rowHeight * 0.85 then size = rowHeight * 0.85
    for each barre in diagram.barres
        y = top + (barre.fret - diagram.firstFret + 0.5) * rowHeight - size / 2
        AddDot(cell, left + barre.from * gap - size / 2, y, size)
        AddDot(cell, left + barre.to * gap - size / 2, y, size)
        bar = AddLine(cell, left + barre.from * gap, y, (barre.to - barre.from) * gap, size)
        bar.color = Theme().text
    end for
    for each dot in diagram.dots
        AddDot(cell, left + dot.string * gap - size / 2, top + (dot.fret - diagram.firstFret + 0.5) * rowHeight - size / 2, size)
    end for
end sub

' Adds text centered in a box as high as its text
function AddLabel(cell as object, text as string, x as float, y as float, width as float, size as float, color as string) as object
    label = cell.CreateChild("Label")
    label.font = MonoFont(size * 0.8, true)
    label.color = color
    label.horizAlign = "center"
    label.width = width
    label.translation = [x, y]
    label.text = text
    return label
end function

' Adds a filled rectangle
function AddLine(cell as object, x as float, y as float, width as float, height as float) as object
    line = cell.CreateChild("Rectangle")
    line.color = Theme().muted
    line.translation = [x, y]
    line.width = width
    line.height = height
    return line
end function

' Adds a fretted note
sub AddDot(cell as object, x as float, y as float, size as float)
    dot = cell.CreateChild("Poster")
    dot.uri = "pkg:/images/dot.png"
    dot.blendColor = Theme().text
    dot.width = size
    dot.height = size
    dot.translation = [x, y]
end sub
