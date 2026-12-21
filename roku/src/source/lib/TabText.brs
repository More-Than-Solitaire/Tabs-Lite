' Parses stored tab content into blocks of lines, as web/src/model/tabContent.ts and the app's TabContent.kt do.
' `[tab]...[/tab]` wraps lines whose `{ch:X}` chords are drawn above them; elsewhere chords are drawn in place.

' The blocks of tab content, as an array of {tabbed, spaceBefore, lines}.
' A line of a tab block is {text, chords: [{column, chord}]}; any other line is an array of {text} or {chord} parts.
function ParseTabContent(content as string) as object
    state = { blocks: [], blankBefore: false }
    rest = NormalizeLineBreaks(content)
    while true
        start = Instr(1, rest, "[tab]")
        finish = 0
        if start > 0 then finish = Instr(start + 5, rest, "[/tab]")
        if finish = 0 then exit while

        AddOutsideText(state, Left(rest, start - 1))
        raw = Mid(rest, start + 5, finish - start - 5)
        inside = TrimTabBlock(raw)
        if inside <> ""
            AddBlock(state, true, ParseTabLines(inside))
            state.blankBefore = false
        else if HasBlankLine(raw)
            state.blankBefore = true
        end if
        rest = Mid(rest, finish + 6)
    end while
    AddOutsideText(state, rest)
    return state.blocks
end function

' The text with only \n between lines, and spaces for tab characters, which the TV's font draws with no fixed width
function NormalizeLineBreaks(text as string) as string
    text = text.Replace(Chr(13) + Chr(10), Chr(10)).Replace(Chr(13), Chr(10))
    return text.Replace(Chr(9), "    ")
end function

' Adds the lines between two [tab] blocks to state, or only remembers a blank line if there's nothing else there
sub AddOutsideText(state as object, raw as string)
    text = raw.Trim()
    if text = ""
        if HasBlankLine(raw) then state.blankBefore = true
        return
    end if
    start = Instr(1, raw, text)
    if HasBlankLine(Left(raw, start - 1)) then state.blankBefore = true
    lines = []
    for each line in text.Split(Chr(10))
        lines.Push(ParseInlineLine(line))
    end for
    AddBlock(state, false, lines)
    state.blankBefore = HasBlankLine(Mid(raw, start + Len(text)))
end sub

' Adds a block to state; the first one never has space before it
sub AddBlock(state as object, tabbed as boolean, lines as object)
    state.blocks.Push({ tabbed: tabbed, spaceBefore: state.blankBefore and state.blocks.Count() > 0, lines: lines })
end sub

' Whether text has two line breaks with only spaces between them
function HasBlankLine(text as string) as boolean
    return CreateObject("roRegex", "\n[ ]*\n", "").IsMatch(text)
end function

' A [tab] block's content without blank lines around it. The first of several lines keeps the spaces it
' starts with, or it would no longer line up with the others.
function TrimTabBlock(raw as string) as string
    text = raw.Trim()
    if Instr(1, text, Chr(10)) = 0 then return text
    start = Instr(1, raw, text)
    while start > 1 and Mid(raw, start - 1, 1) <> Chr(10)
        start = start - 1
    end while
    return CreateObject("roRegex", "\s+$", "").Replace(Mid(raw, start), "")
end function

' The lines of a [tab] block, each chord attached to the character after its tag
function ParseTabLines(content as string) as object
    lines = []
    for each line in content.Split(Chr(10))
        text = ""
        chords = []
        position = 1
        found = NextChord(line, position)
        while found <> invalid
            text = text + Mid(line, position, found.start - position)
            position = found.finish
            chords.Push({ column: Len(text), chord: found.chord })
            following = Mid(line, position, 1)
            if following = "" or following = "{"
                text = text + " "
            else
                text = text + following
                position = position + 1
            end if
            found = NextChord(line, position)
        end while
        lines.Push({ text: text + Mid(line, position), chords: chords })
    end for
    return lines
end function

' A line outside [tab] blocks as {text} and {chord} parts, in order
function ParseInlineLine(line as string) as object
    parts = []
    position = 1
    found = NextChord(line, position)
    while found <> invalid
        if found.start > position then parts.Push({ text: Mid(line, position, found.start - position) })
        parts.Push({ chord: found.chord })
        position = found.finish
        found = NextChord(line, position)
    end while
    if position <= Len(line) then parts.Push({ text: Mid(line, position) })
    return parts
end function

' The next closed `{ch:X}` tag at or after position, as {start, finish, chord} with finish just past it; invalid if there's none
function NextChord(line as string, position as integer) as object
    start = Instr(position, line, "{ch:")
    if start = 0 then return invalid
    close = Instr(start + 4, line, "}")
    if close = 0 then return invalid
    return { start: start, finish: close + 1, chord: Mid(line, start + 4, close - start - 4) }
end function
