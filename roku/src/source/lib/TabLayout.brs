' Lays out parsed tab content (TabText.brs) in rows of a fixed-width font. Positions are in characters from 0.

' The rows of blocks on a screen `columns` characters wide, as an array of {text, above, inline, gap}: above has the chords
' over the text and inline those in it, each {column, chord}; gap is whether there's space above the row. Adds the index of each block's first row to blockRows.
function LayoutTab(blocks as object, columns as integer, blockRows = [] as object) as object
    rows = []
    for each block in blocks
        first = rows.Count()
        blockRows.Push(first)
        if block.tabbed and block.lines.Count() > 1
            LayoutAlignedLines(rows, block.lines, columns)
        else
            for each line in block.lines
                if block.tabbed
                    LayoutUnits(rows, LyricUnits(line), columns)
                else
                    LayoutUnits(rows, InlineUnits(line), columns)
                end if
            end for
        end if
        if block.spaceBefore and rows.Count() > first then rows[first].gap = true
    end for
    return rows
end function

' A row with nothing in it
function EmptyRow() as object
    return { text: "", above: [], inline: [], gap: false }
end function

' A lyric line as units a row may break between: words and runs of spaces, each {text, above: [{column, chord}], inline: []}.
' A unit is as wide as its chords need, so the room for them goes between words and never inside one.
function LyricUnits(line as object) as object
    text = line.text
    chordAt = {}
    for each chord in line.chords
        chordAt[chord.column.ToStr()] = true
    end for

    units = []
    start = 0
    nextIndex = 0
    for i = 1 to Len(text)
        ends = i = Len(text)
        if not ends
            space = Mid(text, i + 1, 1) = " "
            ends = space <> (Mid(text, i, 1) = " ") or (space and chordAt.DoesExist(i.ToStr()))
        end if
        if ends
            unit = { text: Mid(text, start + 1, i - start), above: [], inline: [] }
            taken = 0
            while nextIndex < line.chords.Count() and line.chords[nextIndex].column < i
                chord = line.chords[nextIndex]
                column = chord.column - start
                if column < taken then column = taken
                unit.above.Push({ column: column, chord: chord.chord })
                taken = column + Len(chord.chord) + 1
                nextIndex = nextIndex + 1
            end while
            if taken > Len(unit.text) then unit.text = unit.text + String(taken - Len(unit.text), " ")
            units.Push(unit)
            start = i
        end if
    end for
    return units
end function

' A line with chords in place as units like LyricUnits', each chord a unit of its own
function InlineUnits(parts as object) as object
    units = []
    for each part in parts
        if part.chord <> invalid
            units.Push({ text: String(Len(part.chord), " "), above: [], inline: [{ column: 0, chord: part.chord }] })
        else
            units.Append(LyricUnits({ text: part.text, chords: [] }))
        end if
    end for
    return units
end function

' Adds units to rows, starting a new row where the next unit doesn't fit. Always adds at least one row.
sub LayoutUnits(rows as object, units as object, columns as integer)
    row = EmptyRow()
    wrapped = false
    for each unit in units
        if Len(row.text) > 0 and Len(row.text) + Len(CreateObject("roRegex", "\s+$", "").Replace(unit.text, "")) > columns
            rows.Push(row)
            row = EmptyRow()
            wrapped = true
        end if
        blank = unit.text.Trim() = "" and unit.above.Count() = 0 and unit.inline.Count() = 0
        ' the space a row broke at would indent the next one
        if not (blank and wrapped and Len(row.text) = 0)
            unitText = unit.text
            offset = Len(row.text)
            for each chord in unit.above
                row.above.Push({ column: offset + chord.column, chord: chord.chord })
            end for
            for each chord in unit.inline
                row.inline.Push({ column: offset + chord.column, chord: chord.chord })
            end for
            ' a word longer than the screen has nowhere to break, so it's cut
            while Len(unitText) > columns and unit.above.Count() = 0 and unit.inline.Count() = 0 and offset = 0
                rows.Push({ text: Left(unitText, columns), above: [], inline: [], gap: false })
                unitText = Mid(unitText, columns + 1)
            end while
            row.text = row.text + unitText
        end if
    end for
    rows.Push(row)
end sub

' Adds lines that have to stay lined up (tablature) to rows, all broken at the same columns where they don't fit
sub LayoutAlignedLines(rows as object, lines as object, columns as integer)
    longest = 0
    for each line in lines
        if Len(line.text) > longest then longest = Len(line.text)
    end for
    start = 0
    while true
        finish = longest
        if longest - start > columns then finish = AlignedBreak(lines, start, columns)
        for each line in lines
            row = EmptyRow()
            row.text = Mid(line.text, start + 1, finish - start)
            taken = 0
            for each chord in line.chords
                if chord.column >= start and chord.column < finish
                    column = chord.column - start
                    if column < taken then column = taken
                    row.above.Push({ column: column, chord: chord.chord })
                    taken = column + Len(chord.chord) + 1
                end if
            end for
            rows.Push(row)
        end for
        start = finish
        if start >= longest then exit while
        ' or the strings of one system would run into the next
        rows.Push(EmptyRow())
    end while
end sub

' The column after start to break lines at: the last within `columns` where every line has a space or bar, or a full row
function AlignedBreak(lines as object, start as integer, columns as integer) as integer
    for column = start + columns to start + columns * 2 \ 3 step -1
        clean = true
        for each line in lines
            char = Mid(line.text, column, 1)
            if char <> "" and char <> " " and char <> "|"
                clean = false
                exit for
            end if
        end for
        if clean then return column
    end for
    return start + columns
end function
