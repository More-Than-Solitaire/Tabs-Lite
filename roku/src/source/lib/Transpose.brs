' Transposes tab content: chord names as web/src/model/chord.ts does, and tablature as web/src/model/tablature.ts
' does (the app's Chord and TablatureTranspose). Keep them in step.

' content moved by halfSteps, with every chord written with flats or with sharps
function TransposeContent(content as string, halfSteps as integer, useFlats as boolean) as string
    rest = TransposeTablature(NormalizeLineBreaks(content), halfSteps)
    pieces = []
    found = NextChord(rest, 1)
    while found <> invalid
        pieces.Push(Left(rest, found.start - 1))
        pieces.Push("{ch:" + TransposeChord(found.chord, halfSteps, useFlats) + "}")
        rest = Mid(rest, found.finish)
        found = NextChord(rest, 1)
    end while
    pieces.Push(rest)
    return pieces.Join("")
end function

' chord moved by halfSteps, both sides of a slash; a part that isn't a chord, like N.C., stays as it is
function TransposeChord(chord as string, halfSteps as integer, useFlats as boolean) as string
    if useFlats
        names = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]
    else
        names = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    end if
    result = ""
    rest = chord
    while true
        slash = Instr(1, rest, "/")
        part = rest
        if slash > 0 then part = Left(rest, slash - 1)
        root = SplitRoot(part)
        if root = invalid
            result = result + part
        else
            result = result + names[PositiveMod(root.semitone + halfSteps, 12)] + root.rest
        end if
        if slash = 0 then exit while
        result = result + "/"
        rest = Mid(rest, slash + 1)
    end while
    return result
end function

' A chord part as {semitone, rest} ("F#m7" is 6 and "m7"), or invalid if it doesn't start with a note. A German H is a B.
function SplitRoot(part as string) as object
    letter = UCase(Left(part, 1))
    index = 0
    if letter <> "" and letter <> " " then index = Instr(1, "C D EF G A B", letter)
    if Left(part, 1) = "H" then index = 12
    if index = 0 then return invalid
    accidental = Mid(part, 2, 1)
    ' lowercase b only: a capital B after the root would be a different chord
    if accidental = "#" or accidental = Chr(9839) then return { semitone: index mod 12, rest: Mid(part, 3) }
    if accidental = "b" or accidental = Chr(9837) then return { semitone: (index + 10) mod 12, rest: Mid(part, 3) }
    return { semitone: index - 1, rest: Mid(part, 2) }
end function

' value modulo size, never negative
function PositiveMod(value as integer, size as integer) as integer
    return ((value mod size) + size) mod size
end function

' content with the frets in every stave of tablature moved by one shift, so the melody keeps its shape
function TransposeTablature(content as string, halfSteps as integer) as string
    semitones = PositiveMod(halfSteps, 12)
    if semitones = 0 then return content

    patterns = TablaturePatterns()
    lines = content.Split(Chr(10))
    parsed = []
    lowest = invalid
    for each line in lines
        tabLine = ParseTablatureLine(line, patterns)
        parsed.Push(tabLine)
        if tabLine <> invalid
            for each fret in tabLine.frets
                if lowest = invalid or fret.value < lowest then lowest = fret.value
            end for
        end if
    end for
    if lowest = invalid then return content

    shift = semitones
    if semitones > 6 and lowest >= 12 - semitones then shift = semitones - 12

    result = []
    i = 0
    while i < lines.Count()
        if parsed[i] = invalid
            result.Push(lines[i])
            i = i + 1
        else
            stave = []
            while i < lines.Count() and parsed[i] <> invalid
                stave.Push(parsed[i])
                i = i + 1
            end while
            result.Append(TransposeStave(stave, shift))
        end if
    end while
    return result.Join(Chr(10))
end function

' The patterns that tell a string of a stave from other text, made once per tab since each line needs them
function TablaturePatterns() as object
    return {
        name: CreateObject("roRegex", "^\s*[A-Ga-g][#b]?(?=[\s|:])", ""),
        body: CreateObject("roRegex", "^[-0-9|:hpbrstvxX\/\\~()<>\[\].*=^PHBRST ]*$", ""),
        repeatCount: CreateObject("roRegex", "\|\s*\(?\s*(?:[xX]\s*\d+|\d+\s*[xX])\s*\)?\s*$", ""),
        dashes: CreateObject("roRegex", "-.*-", "")
    }
end function

' One string of a stave as {lead, text, trail, frets: [{start, finish, value}], chords: [{at, tag}]}, or invalid if line isn't one.
' Positions count from 0 in text, which has no chord tags, since that's what has to stay lined up.
function ParseTablatureLine(line as string, patterns as object) as object
    text = line
    lead = ""
    trail = ""
    if Right(text, 6) = "[/tab]"
        text = Left(text, Len(text) - 6)
        trail = "[/tab]"
    end if
    if Left(text, 5) = "[tab]"
        text = Mid(text, 6)
        lead = "[tab]"
    end if

    chords = []
    plain = ""
    found = NextChord(text, 1)
    while found <> invalid
        plain = plain + Left(text, found.start - 1)
        chords.Push({ at: Len(plain), tag: Mid(text, found.start, found.finish - found.start) })
        text = Mid(text, found.finish)
        found = NextChord(text, 1)
    end while
    text = plain + text

    first = 0
    name = patterns.name.Match(text)
    if name.Count() > 0 then first = Len(name[0])
    body = Mid(text, first + 1)
    repeatCount = patterns.repeatCount.Match(body)
    if repeatCount.Count() > 0 then body = Left(body, Len(body) - Len(repeatCount[0]) + 1)
    if not patterns.dashes.IsMatch(body) or not patterns.body.IsMatch(body) then return invalid

    return { lead: lead, text: text, trail: trail, frets: FindFrets(body, first), chords: chords }
end function

' The fret numbers in body, which starts at position first of its line. Longer runs of digits aren't one fret, so they're left out.
function FindFrets(body as string, first as integer) as object
    frets = []
    numbers = CreateObject("roRegex", "\d+", "")
    finish = 0
    for each match in numbers.MatchAll(body)
        digits = match[0]
        start = Instr(finish + 1, body, digits) - 1
        finish = start + Len(digits)
        if Len(digits) <= 2 then frets.Push({ start: first + start, finish: first + finish, value: Val(digits, 10) })
    end for
    return frets
end function

' The strings of a stave with their frets moved by shift, with the columns still lined up
function TransposeStave(stave as object, shift as integer) as object
    states = []
    for each line in stave
        states.Push({ out: "", position: 0, added: 0, moves: [] })
    end for

    for each column in FretColumns(stave)
        segments = []
        width = column.finish - column.start
        for each line in stave
            segment = invalid
            if Len(line.text) > column.start
                segment = TransposeSegment(line, column.start, SmallerOf(column.finish, Len(line.text)), shift)
                if Len(segment) > width then width = Len(segment)
            end if
            segments.Push(segment)
        end for
        for i = 0 to stave.Count() - 1
            segment = segments[i]
            if segment <> invalid
                line = stave[i]
                state = states[i]
                padding = 0
                if Len(line.text) > column.finish then padding = width - Len(segment)
                state.out = state.out + Mid(line.text, state.position + 1, column.start - state.position) + segment
                state.out = state.out + String(padding, ColumnFiller(line.text, column))
                state.position = SmallerOf(column.finish, Len(line.text))
                state.added = state.added + Len(segment) + padding - (state.position - column.start)
                state.moves.Push({ column: column.finish, added: state.added })
            end if
        end for
    end for

    result = []
    for i = 0 to stave.Count() - 1
        line = stave[i]
        text = states[i].out + Mid(line.text, states[i].position + 1)
        ' last first, so the tags before one keep their positions
        for c = line.chords.Count() - 1 to 0 step -1
            at = line.chords[c].at
            moved = at
            for each move in states[i].moves
                if move.column <= at then moved = at + move.added
            end for
            text = Left(text, moved) + line.chords[c].tag + Mid(text, moved + 1)
        end for
        result.Push(line.lead + text + line.trail)
    end for
    return result
end function

' The columns with a fret on any string, as {start, finish} from left to right, merged where they overlap
function FretColumns(stave as object) as object
    frets = []
    for each line in stave
        for each fret in line.frets
            frets.Push({ start: fret.start, finish: fret.finish })
        end for
    end for
    frets.SortBy("start")
    columns = []
    for each fret in frets
        previous = columns.Peek()
        if previous <> invalid and fret.start < previous.finish
            if fret.finish > previous.finish then previous.finish = fret.finish
        else
            columns.Push(fret)
        end if
    end for
    return columns
end function

' The part of line from start to finish with its frets moved by shift
function TransposeSegment(line as object, start as integer, finish as integer, shift as integer) as string
    segment = ""
    position = start
    for each fret in line.frets
        if fret.start >= start and fret.finish <= finish
            segment = segment + Mid(line.text, position + 1, fret.start - position) + (fret.value + shift).ToStr()
            position = fret.finish
        end if
    end for
    return segment + Mid(line.text, position + 1, finish - position)
end function

' What to widen a column with: the dash or space next to it, or a dash
function ColumnFiller(text as string, column as object) as string
    after = Mid(text, column.finish + 1, 1)
    if after = "-" or after = " " then return after
    if column.start > 0
        before = Mid(text, column.start, 1)
        if before = "-" or before = " " then return before
    end if
    return "-"
end function

' The smaller of two integers
function SmallerOf(a as integer, b as integer) as integer
    if a < b then return a
    return b
end function
