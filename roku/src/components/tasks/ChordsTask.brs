' Names the function the task runs
sub Init()
    m.top.functionName = "RunLookup"
end sub

' Looks the chords up and sets result
sub RunLookup()
    candidates = []
    names = []
    known = {}
    known.SetModeCaseSensitive()
    for each chord in m.top.chords
        list = ChordCandidates(chord)
        candidates.Push(list)
        for each candidate in list
            if not known.DoesExist(candidate.name) then names.Push(candidate.name)
            known[candidate.name] = true
        end for
    end for

    shapes = {}
    shapes.SetModeCaseSensitive()
    while names.Count() > 0
        some = []
        while names.Count() > 0 and some.Count() < MaxChordsPerRequest()
            some.Push(names.Shift())
        end while
        answer = SendRequest(ApiUrl() + ChordsPath(m.top.instrument, m.top.tuning, some), {}, "")
        if answer.code = 200 then ReadShapes(answer.json, shapes)
    end while

    result = []
    for i = 0 to candidates.Count() - 1
        for each candidate in candidates[i]
            if shapes.DoesExist(candidate.name)
                note = ""
                if candidate.simpler then note = "(" + DisplayChord(candidate.name, m.top.notation) + ")"
                result.Push({ name: DisplayChord(m.top.chords[i], m.top.notation), note: note, diagram: ToDiagram(shapes[candidate.name]) })
                exit for
            end if
        end for
    end for
    m.top.result = result
end sub
