' Chord names as shown, and chord shapes from the public API, as web/src/model/chordInstruments.ts, chordDiagram.ts and chord.ts have them

' The instruments chords can be shown for, each {id, label, pro, tunings: [{notes, name}]}: id and notes are the API's names,
' pro says it needs Tabs Lite Pro, and so does every tuning but an instrument's first
function Instruments() as object
    return [
        {
            id: "guitar", label: "Guitar", pro: false, tunings: [
                { notes: "E A D G B E", name: "Standard" },
                { notes: "D A D G B E", name: "Drop D" },
                { notes: "Eb Ab Db Gb Bb Eb", name: "Half step down" },
                { notes: "D A D G A D", name: "DADGAD" },
                { notes: "D A D F# A D", name: "Open D" },
                { notes: "D G D G B D", name: "Open G" },
                { notes: "E B E G# B E", name: "Open E" },
                { notes: "C G C F A D", name: "Drop C" },
                { notes: "C# F# B E G# C#", name: "C# Standard" },
                { notes: "C F Bb Eb G C", name: "C Standard" },
                { notes: "B E A D F# B", name: "B Standard" },
                { notes: "B F# B E G# C#", name: "Drop B" },
                { notes: "Bb F Bb Eb G C", name: "Drop Bb" },
                { notes: "D A D G B D", name: "Double Drop D" },
                { notes: "C G C G C E", name: "Open C" }
            ]
        },
        {
            id: "bass", label: "Bass", pro: false, tunings: [
                { notes: "E A D G", name: "Standard" },
                { notes: "D A D G", name: "Drop D" },
                { notes: "Eb Ab Db Gb", name: "Half step down" },
                { notes: "C G C F", name: "Drop C" }
            ]
        },
        { id: "ukulele", label: "Ukulele", pro: false, tunings: [{ notes: "G C E A", name: "Standard" }, { notes: "D G B E", name: "Baritone" }] },
        {
            id: "banjo", label: "Banjo", pro: false, tunings: [
                { notes: "G D G B D", name: "Open G" },
                { notes: "G C G C D", name: "Double C" },
                { notes: "G C G B D", name: "Drop C" },
                { notes: "G D G C D", name: "Sawmill" },
                { notes: "F# D F# A D", name: "Open D" },
                { notes: "A D A D E", name: "Double D" }
            ]
        },
        { id: "tenor banjo", label: "Tenor banjo", pro: true, tunings: [{ notes: "C G D A", name: "Standard" }, { notes: "G D A E", name: "Irish" }] }
    ]
end function

' The instrument and tuning to show chords in, {instrument, tuning}: the ones chosen, or guitar and the standard tuning
' where the choice needs Pro and pro is false
function ChordChoice(instrumentId as string, tuningNotes as string, pro as boolean) as object
    choice = invalid
    for each instrument in Instruments()
        if choice = invalid or (instrument.id = instrumentId and (pro or not instrument.pro)) then choice = instrument
    end for
    tuning = choice.tunings[0]
    for each other in choice.tunings
        if pro and other.notes = tuningNotes then tuning = other
    end for
    return { instrument: choice, tuning: tuning }
end function

' The item of list step places from the one whose field is value, going around at the ends, skipping those with pro set unless allowed
function StepThrough(list as object, field as string, value as string, stepBy as integer, pro as boolean) as object
    index = 0
    for i = 0 to list.Count() - 1
        if list[i][field] = value then index = i
    end for
    for i = 1 to list.Count()
        index = PositiveMod(index + stepBy, list.Count())
        if pro or list[index].pro <> true then exit for
    end for
    return list[index]
end function

' The chords in tab content, each once, in the order they come
function ChordsIn(content as string) as object
    chords = []
    seen = {}
    ' or Am and AM would count as the same chord
    seen.SetModeCaseSensitive()
    found = NextChord(content, 1)
    while found <> invalid
        ' text in a chord tag, like N.C. or a remark, has no shape
        if not seen.DoesExist(found.chord) and ParseChordName(found.chord) <> invalid then chords.Push(found.chord)
        seen[found.chord] = true
        found = NextChord(content, found.finish)
    end while
    return chords
end function

' The names to look a chord's shape up under, best first: as written, spelled as the API does, with the other name of its
' root (A#m, Bbm), then simpler chords in its place. Each {name, simpler}.
function ChordCandidates(chord as string) as object
    names = []
    parsed = ParseChordName(chord)
    if parsed = invalid then return names
    names.Push({ name: chord.Trim(), simpler: false })
    qualities = ChordQualities()
    bass = ""
    if parsed.bass <> "" then bass = "/" + parsed.bass
    AddCandidate(names, parsed.root + parsed.suffix + bass, false)
    AddCandidate(names, parsed.root + qualities[parsed.quality].suffix + bass, not parsed.exact)
    if bass <> "" then AddCandidate(names, parsed.root + parsed.suffix, true)
    quality = parsed.quality
    while quality <> ""
        AddCandidate(names, parsed.root + qualities[quality].suffix, not parsed.exact or quality <> parsed.quality or bass <> "")
        quality = qualities[quality].simpler
    end while
    return names
end function

' Adds name to a chord's candidates, written with sharps and with flats
sub AddCandidate(names as object, name as string, simpler as boolean)
    for each spelling in [TransposeChord(name, 0, false), TransposeChord(name, 0, true)]
        known = false
        for each other in names
            if other.name = spelling then known = true
        end for
        if not known then names.Push({ name: spelling, simpler: simpler })
    end for
end sub

' The path of the shapes of up to 30 chords
function ChordsPath(instrument as string, tuning as string, names as object) as string
    return "/chords/" + instrument.EncodeUriComponent() + "/" + tuning.EncodeUriComponent() + "?names=" + names.Join(",").EncodeUriComponent()
end function

' The most chords the API answers at once
function MaxChordsPerRequest() as integer
    return 30
end function

' Adds the chords in a /chords answer to shapes, a case-sensitive map of each chord to its first shape as stored
sub ReadShapes(json as dynamic, shapes as object)
    if json = invalid or GetInterface(json.chords, "ifArray") = invalid then return
    for each item in json.chords
        if GetInterface(item.chord, "ifString") <> invalid and GetInterface(item.variations, "ifArray") <> invalid and item.variations.Count() > 0
            shape = item.variations[0]
            if GetInterface(shape.frets, "ifArray") <> invalid then shapes[item.chord] = shape
        end if
    end for
end sub

' How to draw a stored shape: {strings, firstFret, fretCount, dots: [{string, fret, finger}], barres: [{fret, from, to}],
' open, muted}. Strings count from 0, the lowest, on the left; stored shapes start with the highest.
function ToDiagram(shape as object) as object
    strings = shape.frets.Count()
    barres = []
    if GetInterface(shape.listCapos, "ifArray") <> invalid
        for each barre in shape.listCapos
            ' some have empty entries
            if IsNumber(barre.fret) and barre.fret > 0 and IsNumber(barre.startString) and IsNumber(barre.lastString)
                barres.Push({ fret: Int(barre.fret), from: strings - 1 - Int(barre.lastString), to: strings - 1 - Int(barre.startString) })
            end if
        end for
    end if
    highest = 0
    lowest = 99
    for each fret in shape.frets
        if fret > highest then highest = fret
        if fret > 0 and fret < lowest then lowest = fret
    end for
    for each barre in barres
        if barre.fret > highest then highest = barre.fret
        if barre.fret < lowest then lowest = barre.fret
    end for
    diagram = { strings: strings, firstFret: 1, fretCount: 4, dots: [], barres: barres, open: [], muted: [] }
    if highest > 4 then diagram.firstFret = lowest
    if highest - diagram.firstFret + 1 > 4 then diagram.fretCount = highest - diagram.firstFret + 1

    for i = strings - 1 to 0 step -1
        fret = shape.frets[i]
        position = strings - 1 - i
        if fret < 0
            diagram.muted.Push(position)
        else if fret = 0
            diagram.open.Push(position)
        else
            covered = false
            for each barre in barres
                if barre.fret = fret and position >= barre.from and position <= barre.to then covered = true
            end for
            finger = 0
            if GetInterface(shape.fingers, "ifArray") <> invalid and IsNumber(shape.fingers[i]) then finger = Int(shape.fingers[i])
            if not covered then diagram.dots.Push({ string: position, fret: fret, finger: finger })
        end if
    end for
    return diagram
end function

' The ways to write chord names, by the names settings keep
function Notations() as object
    return [{ id: "english", label: "English (C D E)" }, { id: "german", label: "German (B, H)" }, { id: "solfege", label: "Solfege (Do Re Mi)" }]
end function

' An English chord name written in a notation; anything that isn't a chord stays as it is. Only for showing: transposing and
' looking up shapes use English names.
function DisplayChord(chord as string, notation as string) as string
    if notation = "english" then return chord
    solfege = { C: "Do", D: "Re", E: "Mi", F: "Fa", G: "Sol", A: "La", B: "Si" }
    parts = []
    for each part in chord.Split("/")
        note = NoteAt(part)
        if note = ""
            parts.Push(part)
        else
            rest = Mid(part, Len(note) + 1)
            if notation = "solfege"
                note = solfege[Left(note, 1)] + Mid(note, 2)
            else if note = "B"
                note = "H"
            else if note = "Bb" or note = "A#"
                note = "B"
            end if
            parts.Push(note + rest)
        end if
    end for
    return parts.Join("/")
end function

' content with every chord written in a notation
function DisplayContent(content as string, notation as string) as string
    if notation = "english" then return content
    pieces = []
    rest = content
    found = NextChord(rest, 1)
    while found <> invalid
        pieces.Push(Left(rest, found.start - 1) + "{ch:" + DisplayChord(found.chord, notation) + "}")
        rest = Mid(rest, found.finish)
        found = NextChord(rest, 1)
    end while
    pieces.Push(rest)
    return pieces.Join("")
end function
