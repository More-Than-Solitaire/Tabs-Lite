' Simplifying chords (D7/G to D), as web/src/model/chordSimplify.ts and the app's ChordSimplifier do. Keep them in step.

' The level that shows every chord as written; the levels below it go down to 0, majors only
function OriginalLevel() as integer
    return 4
end function

' What each level is called
function LevelNames() as object
    return ["Majors only", "Majors and minors", "Sevenths and suspended", "All but rare chords", "Original chords"]
end function

' How each kind of chord is written after its root, and the simpler kind it becomes when its own isn't kept
function ChordQualities() as object
    return {
        major: { suffix: "", simpler: "" },
        minor: { suffix: "m", simpler: "major" },
        dom7: { suffix: "7", simpler: "major" },
        min7: { suffix: "m7", simpler: "minor" },
        maj7: { suffix: "maj7", simpler: "major" },
        sus4: { suffix: "sus4", simpler: "major" },
        sus2: { suffix: "sus2", simpler: "major" },
        dim: { suffix: "dim", simpler: "minor" },
        aug: { suffix: "aug", simpler: "major" },
        power: { suffix: "5", simpler: "major" },
        six: { suffix: "6", simpler: "major" },
        minorSix: { suffix: "m6", simpler: "minor" },
        add9: { suffix: "add9", simpler: "major" },
        sevenSus4: { suffix: "7sus4", simpler: "sus4" },
        minMaj7: { suffix: "m(maj7)", simpler: "minor" },
        dim7: { suffix: "dim7", simpler: "dim" },
        halfDim: { suffix: "m7b5", simpler: "min7" }
    }
end function

' What a level of simplifying does, a profile: {kept, keepBass, keepExtras, removeRepeats}. Kinds of chord that aren't in kept
' become simpler ones, bass notes and extensions (the 9 of G9) go unless they're kept, and a chord that's then the same as the
' one before it on its line is removed with removeRepeats.
function ProfileForLevel(level as integer) as object
    if level >= OriginalLevel()
        profile = { kept: {}, keepBass: true, keepExtras: true, removeRepeats: false }
        for each quality in ChordQualities()
            profile.kept[quality] = true
        end for
        return profile
    end if
    profile = { kept: { major: true }, keepBass: level >= 3, keepExtras: false, removeRepeats: true }
    if level >= 1 then profile.kept.minor = true
    if level >= 2 then profile.kept.Append({ dom7: true, min7: true, sus4: true, sevenSus4: true })
    return profile
end function

' Changes to what a level does, with none made: {added, removed, bass, repeats}. added and removed are kinds of chord to keep or
' not whatever the level says, and bass and repeats are "keep", "drop", or "" for what the level does.
function NoCustomization() as object
    return { added: [], removed: [], bass: "", repeats: "" }
end function

' The profile of a level with changes made to it
function CustomProfile(level as integer, custom as object) as object
    profile = ProfileForLevel(level)
    for each quality in custom.added
        if ChordQualities().DoesExist(quality) then profile.kept[quality] = true
    end for
    for each quality in custom.removed
        profile.kept.Delete(quality)
    end for
    profile.kept.major = true
    if custom.bass <> "" then profile.keepBass = custom.bass = "keep"
    if custom.repeats <> "" then profile.removeRepeats = custom.repeats = "drop"
    return profile
end function

' Whether custom has any changes
function IsCustomized(custom as object) as boolean
    return custom.added.Count() > 0 or custom.removed.Count() > 0 or custom.bass <> "" or custom.repeats <> ""
end function

' custom with a kind of chord kept or not
function WithQuality(custom as object, quality as string, keep as boolean) as object
    changed = { added: [], removed: [], bass: custom.bass, repeats: custom.repeats }
    for each other in custom.added
        if other <> quality then changed.added.Push(other)
    end for
    for each other in custom.removed
        if other <> quality then changed.removed.Push(other)
    end for
    if keep
        changed.added.Push(quality)
    else
        changed.removed.Push(quality)
    end if
    return changed
end function

' The changes in a phone's message, whose kinds are written like SEVEN_SUS4; none if it can't be read
function ReadPhoneCustomization(json as dynamic) as object
    custom = NoCustomization()
    if TextOr(json, "") = "" then return custom
    saved = ReadJson(json)
    if saved = invalid then return custom
    for each list in ["added", "removed"]
        if GetInterface(saved[list], "ifArray") <> invalid
            for each name in saved[list]
                if GetInterface(name, "ifString") <> invalid then custom[list].Push(LCase(name.Replace("_", "")))
            end for
        end if
    end for
    if GetInterface(saved.keepBass, "ifBoolean") <> invalid
        custom.bass = "drop"
        if saved.keepBass then custom.bass = "keep"
    end if
    if GetInterface(saved.keepRepeats, "ifBoolean") <> invalid
        custom.repeats = "drop"
        if saved.keepRepeats then custom.repeats = "keep"
    end if
    return custom
end function

' content with its chords cut down to what profile keeps
function SimplifyContent(content as string, profile as object) as string
    lines = []
    for each line in content.Split(Chr(10))
        pieces = []
        rest = line
        previous = ""
        found = NextChord(rest, 1)
        while found <> invalid
            pieces.Push(Left(rest, found.start - 1))
            chord = SimplifyChord(found.chord, profile)
            if chord <> previous or not profile.removeRepeats then pieces.Push("{ch:" + chord + "}")
            previous = chord
            rest = Mid(rest, found.finish)
            found = NextChord(rest, 1)
        end while
        pieces.Push(rest)
        lines.Push(pieces.Join(""))
    end for
    return lines.Join(Chr(10))
end function

' chord cut down to what profile keeps; a name that isn't a chord, like N.C., stays as it is
function SimplifyChord(chord as string, profile as object) as string
    parsed = ParseChordName(chord)
    if parsed = invalid then return chord
    qualities = ChordQualities()
    quality = parsed.quality
    while not profile.kept.DoesExist(quality) and qualities[quality].simpler <> ""
        quality = qualities[quality].simpler
    end while
    bass = ""
    if profile.keepBass then bass = parsed.bass
    if quality = parsed.quality and (parsed.exact or profile.keepExtras)
        if bass = parsed.bass then return chord
        simple = parsed.root + parsed.suffix
    else
        simple = parsed.root + qualities[quality].suffix
    end if
    if bass <> "" then simple = simple + "/" + bass
    return simple
end function

' The note name (C, F#, Bb) text starts with, or ""
function NoteAt(text as string) as string
    letter = Left(text, 1)
    if letter = "" or Instr(1, "ABCDEFG", letter) = 0 then return ""
    accidental = Mid(text, 2, 1)
    if accidental <> "" and Instr(1, "#b" + Chr(9839) + Chr(9837), accidental) > 0 then return Left(text, 2)
    return letter
end function

' A chord name as {root, suffix, quality, bass, exact}, or invalid if it isn't one. bass is "" without a slash, and exact is
' false when the name has more than its kind says (extensions, alterations, added notes).
function ParseChordName(chord as string) as object
    name = chord.Trim()
    root = NoteAt(name)
    if root = "" then return invalid
    suffix = Mid(name, Len(root) + 1)
    bass = ""
    slash = 0
    found = Instr(1, suffix, "/")
    while found > 0
        slash = found
        found = Instr(slash + 1, suffix, "/")
    end while
    if slash > 0
        after = Mid(suffix, slash + 1).Trim()
        if after <> "" and NoteAt(after) = after
            bass = after
            suffix = Left(suffix, slash - 1)
        end if
    end if
    kind = ClassifySuffix(suffix)
    if kind = invalid then return invalid
    return { root: root, suffix: suffix, quality: kind.quality, bass: bass, exact: kind.exact }
end function

' If state.text goes on with one of tokens, moves past it; whether it did
function Eat(state as object, tokens as object) as boolean
    for each token in tokens
        if Left(state.text, Len(token)) = token
            state.text = Mid(state.text, Len(token) + 1)
            return true
        end if
    end for
    return false
end function

' The number state.text goes on with, moving past it, or -1 if there's none
function EatNumber(state as object) as integer
    digits = CreateObject("roRegex", "^[0-9]{1,6}", "").Match(state.text)
    if digits.Count() = 0 then return -1
    state.text = Mid(state.text, Len(digits[0]) + 1)
    return Val(digits[0], 10)
end function

' If state.text goes on by saying "major", moves past it; whether it did
function EatMajor(state as object) as boolean
    ' "ma" only counts before a number (Cma7), or Cmadd9 would be read as major
    if CreateObject("roRegex", "^(ma|MA)[0-9]", "").IsMatch(state.text) then return Eat(state, ["ma", "MA"])
    ' the "a" of CMadd9 and CMaug isn't part of "Ma"
    if CreateObject("roRegex", "^M(add|aug)", "").IsMatch(state.text) then return Eat(state, ["M"])
    return Eat(state, ["major", "Major", "maj", "Maj", "MAJ", "Ma", "M", Chr(916), "^"])
end function

' The kind of chord the text after a root describes and whether that's all it describes, as {quality, exact}, or invalid
function ClassifySuffix(suffix as string) as object
    whole = CreateObject("roRegex", "[() ,]", "").ReplaceAll(suffix, "")
    state = { text: whole }
    triad = "major"
    majorSeventh = false
    extension = 0
    six = false
    sus = 0
    add9 = false
    flatFive = false
    extras = false

    if EatMajor(state)
        majorSeventh = true
    else if Eat(state, ["minor", "min", "mi", "m", "-"])
        triad = "minor"
        ' a minor chord's major seventh: m(maj7), mM7
        if EatMajor(state) then majorSeventh = true
    else if Eat(state, ["dim", Chr(176), Chr(186), "o"])
        triad = "dim"
    else if Eat(state, [Chr(248)])
        triad = "halfDim"
    else if Eat(state, ["aug", "Aug", "+"])
        triad = "aug"
    end if

    while state.text <> ""
        number = EatNumber(state)
        if number >= 0
            if number = 7 or number = 9 or number = 11 or number = 13
                if extension <> 0 or number <> 7 then extras = true
                if extension = 0 then extension = number
            else if number = 6
                six = true
            else if number = 69
                six = true
                extras = true
            else if number = 5
                if triad = "major" and not majorSeventh and extension = 0 and not six and state.text = ""
                    triad = "power"
                else
                    extras = true
                end if
            else if number = 2
                add9 = true
            else if number = 4
                sus = 4
            else
                return invalid
            end if
        else if Eat(state, ["sus"])
            sus = EatNumber(state)
            if sus < 0 then sus = 4
        else if Eat(state, ["add", "Add"])
            altered = Eat(state, ["b", "#"])
            number = EatNumber(state)
            if number < 0 then return invalid
            if not altered and (number = 9 or number = 2)
                add9 = true
            else
                extras = true
            end if
        else if Eat(state, ["no", "omit"])
            if EatNumber(state) < 0 then return invalid
            extras = true
        else if Eat(state, ["alt", "aug"])
            extras = true
        else if EatMajor(state)
            majorSeventh = true
            if extension = 0 and not CreateObject("roRegex", "^[0-9]", "").IsMatch(state.text) then extension = 7
        else if Eat(state, ["b", "-", Chr(9837)])
            number = EatNumber(state)
            if number < 0 then return invalid
            if number = 5
                flatFive = true
            else
                extras = true
            end if
        else if Eat(state, ["#", Chr(9839)])
            if EatNumber(state) < 0 then return invalid
            extras = true
        else if Eat(state, ["+"])
            ' without a number it means augmented (C7+)
            EatNumber(state)
            extras = true
        else if Eat(state, ["/"])
            ' an altered number (the #11 of Cadd9/#11) is read as it is without the slash
            if EatNumber(state) >= 0
                extras = true
            else if not CreateObject("roRegex", "^[#b+-][0-9]", "").IsMatch(state.text)
                return invalid
            end if
        else
            return invalid
        end if
    end while

    ' "Cmaj" and "CM" are plain major chords; a triangle or ^ alone means a major seventh
    if majorSeventh and triad = "major" and extension = 0 and not six and (Left(whole, 1) = Chr(916) or Left(whole, 1) = "^") then extension = 7
    if add9 and (extension <> 0 or six or sus <> 0 or triad <> "major") then extras = true

    if triad = "halfDim" or (triad = "minor" and extension <> 0 and flatFive)
        quality = "halfDim"
    else if triad = "dim"
        quality = "dim"
        if extension <> 0 then quality = "dim7"
    else if triad = "aug"
        quality = "aug"
        if extension <> 0
            quality = "dom7"
            if majorSeventh then quality = "maj7"
        end if
    else if sus <> 0
        quality = "sus4"
        if sus = 2 then quality = "sus2"
        if extension <> 0 then quality = "sevenSus4"
    else if triad = "minor"
        quality = "minor"
        if six then quality = "minorSix"
        if extension <> 0
            quality = "min7"
            if majorSeventh then quality = "minMaj7"
        end if
    else if triad = "power"
        quality = "power"
    else if extension <> 0
        quality = "dom7"
        if majorSeventh then quality = "maj7"
    else if six
        quality = "six"
    else if add9
        quality = "add9"
    else
        quality = "major"
    end if

    if flatFive and quality <> "halfDim" then extras = true
    if triad = "aug" and quality <> "aug" then extras = true
    if sus = 2 and quality = "sevenSus4" then extras = true
    if six and quality <> "six" and quality <> "minorSix" then extras = true
    return { quality: quality, exact: not extras }
end function
