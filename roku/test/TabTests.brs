' Tests of parsing, transposing and laying out tabs. The transposing and parsing cases are the website's
' (web/test/chord.test.ts, tablature.test.ts and tabContent.test.ts); keep them in step.

' Counts and prints a failure unless actual is expected; arrays and objects are compared as JSON
sub Check(actual as dynamic, expected as dynamic)
    actualJson = FormatJson(actual)
    expectedJson = FormatJson(expected)
    if actualJson = expectedJson then return
    m.failures = m.failures + 1
    print "FAIL "; m.test; Chr(10); "  expected "; expectedJson; Chr(10); "  actual   "; actualJson
end sub

' Checks that lines, transposed, are expected
sub CheckTablature(lines as object, halfSteps as integer, expected as object)
    Check(TransposeTablature(lines.Join(Chr(10)), halfSteps).Split(Chr(10)), expected)
end sub

sub TestTransposeChord()
    Check(TransposeChord("Em7", 2, false), "F#m7")
    Check(TransposeChord("Dsus4", -3, false), "Bsus4")
    Check(TransposeChord("A7sus4", 1, false), "A#7sus4")
    Check(TransposeChord("B", 1, false), "C")
    Check(TransposeChord("C", -1, false), "B")
    Check(TransposeChord("G", 12, false), "G")
    Check(TransposeChord("G", -13, false), "F#")
    Check(TransposeChord("G/B", 2, false), "A/C#")
    Check(TransposeChord("D/F#", 1, true), "Eb/G")
    Check(TransposeChord("A#m", 0, true), "Bbm")
    Check(TransposeChord("Bbm", 0, false), "A#m")
    Check(TransposeChord("Ab", 1, false), "A")
    Check(TransposeChord("Db", -1, true), "C")
    Check(TransposeChord("H7", 1, false), "C7")
    Check(TransposeChord("N.C.", 3, false), "N.C.")
    Check(TransposeChord("", 3, false), "")
end sub

sub TestTransposeContent()
    Check(TransposeContent("[tab]{ch:Em7}  Today {ch:G}is[/tab] G", 2, false), "[tab]{ch:F#m7}  Today {ch:A}is[/tab] G")
    lf = Chr(10)
    Check(TransposeContent("Intro {ch:Am}" + lf + "[tab]e|--9--|" + lf + "B|--8--|[/tab]", 2, false), "Intro {ch:Bm}" + lf + "[tab]e|--11--|" + lf + "B|--10--|[/tab]")
end sub

sub TestTransposeTablature()
    CheckTablature(["e|---3---5---|", "B|-1---1-----|"], 2, ["e|---5---7---|", "B|-3---3-----|"])
    CheckTablature(["e|--9--|", "B|--8--|", "G|-----|"], 2, ["e|--11--|", "B|--10--|", "G|------|"])
    CheckTablature(["e|--10--|", "B|--9---|"], -2, ["e|--8---|", "B|--7---|"])
    CheckTablature(["e|--10--|", "B|--9---|", "G|------|"], 2, ["e|--12---|", "B|--11---|", "G|-------|"])
    CheckTablature(["[tab]e|--9-|", "B|--8-|[/tab]"], 2, ["[tab]e|--11-|", "B|--10-|[/tab]"])
    CheckTablature(["G     3-5-5-4-3-3", "B     7-9-9-8-7-7"], 2, ["G     5-7--7--6--5-5", "B     9-11-11-10-9-9"])
    CheckTablature(["e|--5--7--|"], 10, ["e|--3--5--|"])
    CheckTablature(["e|--0--2--|"], 10, ["e|--10--12--|"])
    CheckTablature(["e|--0--2--|"], -1, ["e|--11--13--|"])
    CheckTablature(["e|--3--5--|"], -1, ["e|--2--4--|"])
    CheckTablature(["e|--3h5p3--5/7--x--(5)--|"], 2, ["e|--5h7p5--7/9--x--(7)--|"])
    CheckTablature(["e|--3--| x4"], 2, ["e|--5--| x4"])
    CheckTablature(["e|--3--|(4x)"], 2, ["e|--5--|(4x)"])
    CheckTablature(["e|--{ch:Em7}9--|", "B|--8--|"], 2, ["e|--{ch:Em7}11--|", "B|--10--|"])
    CheckTablature(["e|--9--{ch:G}3--|", "B|--8--1--|"], 2, ["e|--11--{ch:G}5--|", "B|--10--3--|"])
    CheckTablature(["[Verse 1]", "[tab]{ch:C}Hello 3-4 {ch:G}world[/tab]", "Capo on 2", "Intro: 1-2-3-4", "e|--3--|"], 2, ["[Verse 1]", "[tab]{ch:C}Hello 3-4 {ch:G}world[/tab]", "Capo on 2", "Intro: 1-2-3-4", "e|--5--|"])
    CheckTablature(["e|--10--|"], 0, ["e|--10--|"])
    CheckTablature(["e|--10--|"], 12, ["e|--10--|"])
    CheckTablature(["e|--9-|", "", "e|--0--|"], 2, ["e|--11-|", "", "e|--2--|"])
end sub

' Whether each block is a [tab] block, and whether it has space before it
function BlockKinds(content as string) as object
    kinds = []
    for each block in ParseTabContent(content)
        kinds.Push([block.tabbed, block.spaceBefore])
    end for
    return kinds
end function

sub TestParseBlocks()
    lf = Chr(10)
    crlf = Chr(13) + lf
    Check(BlockKinds("Capo on 2" + lf + lf + "{ch:Em7}  {ch:G}" + lf + "[tab]{ch:Em7}  Today[/tab]" + lf + "Outro {ch:D}"), [[false, false], [true, false], [false, false]])
    Check(BlockKinds("[tab]a[/tab]" + crlf + "[tab]b[/tab]" + crlf + crlf + "[tab]c[/tab]"), [[true, false], [true, false], [true, true]])
    Check(BlockKinds("[tab]a[/tab]" + lf + lf + "Outro" + lf + lf + "[tab]b[/tab]"), [[true, false], [false, true], [true, true]])
    Check(BlockKinds(lf + lf + "  " + lf + "[tab]first[/tab]"), [[true, false]])
    Check(BlockKinds("[tab]one[/tab]" + lf + lf + "[tab][/tab]" + lf + "[tab]two[/tab]"), [[true, false], [true, true]])
    Check(ParseTabContent(""), [])
end sub

sub TestParseChords()
    lines = ParseTabContent("[tab]{ch:Em7}  Today {ch:G}is gonna[/tab]")[0].lines
    Check(lines[0].text, "  Today is gonna")
    Check(lines[0].chords, [{ column: 0, chord: "Em7" }, { column: 8, chord: "G" }])
    lines = ParseTabContent("[tab]a{ch:C}{ch:D}[/tab]")[0].lines
    Check(lines[0].text, "a  ")
    Check(lines[0].chords, [{ column: 1, chord: "C" }, { column: 2, chord: "D" }])
    Check(ParseTabContent("[tab]x {ch:Am[/tab]")[0].lines[0].text, "x {ch:Am")
    Check(ParseTabContent("{ch:Em7}  {ch:G}")[0].lines[0], [{ chord: "Em7" }, { text: "  " }, { chord: "G" }])
end sub

sub TestLayoutKeepsChordsOverTheirLetters()
    rows = LayoutTab(ParseTabContent("[tab]By now y{ch:G}ou should[/tab]"), 40)
    Check(rows.Count(), 1)
    Check(rows[0].text, "By now you should")
    Check(rows[0].above, [{ column: 8, chord: "G" }])
end sub

sub TestLayoutMakesRoomBetweenWords()
    ' the chords need more room than the word, so the next word moves right instead of the chords running together
    rows = LayoutTab(ParseTabContent("[tab]{ch:Cadd9}a {ch:Dsus4}b c[/tab]"), 40)
    Check(rows[0].text, "a      b      c")
    Check(rows[0].above, [{ column: 0, chord: "Cadd9" }, { column: 7, chord: "Dsus4" }])
end sub

sub TestLayoutWrapsAtWords()
    rows = LayoutTab(ParseTabContent("[tab]one two {ch:G}three four[/tab]"), 10)
    Check([rows[0].text.Trim(), rows[1].text.Trim()], ["one two", "three four"])
    Check(rows[1].above, [{ column: 0, chord: "G" }])
    rows = LayoutTab(ParseTabContent("abcdefghijklmno"), 10)
    Check([rows[0].text, rows[1].text], ["abcdefghij", "klmno"])
end sub

sub TestLayoutWrapsTablatureTogether()
    lf = Chr(10)
    rows = LayoutTab(ParseTabContent("[tab]e|--1--|--2--|" + lf + "B|--3--|--4--|[/tab]"), 10)
    texts = []
    for each row in rows
        texts.Push(row.text)
    end for
    Check(texts, ["e|--1--|", "B|--3--|", "", "--2--|", "--4--|"])
end sub

sub TestLayoutInlineChords()
    rows = LayoutTab(ParseTabContent("Intro {ch:Am} x2" + Chr(10) + Chr(10) + "[Verse]"), 40)
    Check([rows[0].text, rows[1].text, rows[2].text], ["Intro    x2", "", "[Verse]"])
    Check(rows[0].inline, [{ column: 6, chord: "Am" }])
end sub

sub TestLayoutSpaceBeforeVerse()
    rows = LayoutTab(ParseTabContent("[tab]a[/tab]" + Chr(10) + Chr(10) + "[tab]b[/tab]"), 40)
    Check([rows[0].gap, rows[1].gap], [false, true])
end sub

' Each chord of the website's test of a level, simplified
function AtLevel(level as integer) as object
    simplified = []
    for each chord in ["D7/G", "Am7", "Bdim", "Caug", "Dsus4/F#", "Dsus2", "Cmaj7", "Cmaj9", "Em7b5", "G9", "G13", "F#m11/C#", "C5", "Cadd9/G", "Bb6", "E7#9", "Am/G"]
        simplified.Push(SimplifyChord(chord, ProfileForLevel(level)))
    end for
    return simplified
end function

' The cases of web/test/chordSimplify.test.ts
sub TestSimplifyChord()
    Check(AtLevel(0), ["D", "A", "B", "C", "D", "D", "C", "C", "E", "G", "G", "F#", "C", "C", "Bb", "E", "A"])
    Check(AtLevel(1), ["D", "Am", "Bm", "C", "D", "D", "C", "C", "Em", "G", "G", "F#m", "C", "C", "Bb", "E", "Am"])
    Check(AtLevel(2), ["D7", "Am7", "Bm", "C", "Dsus4", "D", "C", "C", "Em7", "G7", "G7", "F#m7", "C", "C", "Bb", "E7", "Am"])
    Check(AtLevel(3), ["D7/G", "Am7", "Bm", "C", "Dsus4/F#", "D", "C", "C", "Em7", "G7", "G7", "F#m7/C#", "C", "C/G", "Bb", "E7", "Am/G"])
    Check(SimplifyChord("N.C.", ProfileForLevel(0)), "N.C.")
    ' seventh sus chords are kept at the sevenths level, but not turned into sevenths
    Check([SimplifyChord("F#7sus4", ProfileForLevel(2)), SimplifyChord("F#7sus", ProfileForLevel(2))], ["F#7sus4", "F#7sus"])
    Check(SimplifyChord("F#7sus4", ProfileForLevel(1)), "F#")
    noSus = ProfileForLevel(0)
    noSus.kept.dom7 = true
    Check(SimplifyChord("F#7sus4", noSus), "F#")
    ' spelled-out chords
    Check([SimplifyChord("Cmajor7", ProfileForLevel(1)), SimplifyChord("Aminor", ProfileForLevel(0))], ["C", "A"])
    Check([SimplifyChord("Aminor/G", ProfileForLevel(1)), SimplifyChord("Cadd#11", ProfileForLevel(2))], ["Aminor", "C"])
    Check(SimplifyChord("C7+", ProfileForLevel(2)), "C7")
end sub

sub TestChordKinds()
    kinds = [
        { name: "Cmajor", quality: "major" },
        { name: "Cmajor7", quality: "maj7" },
        { name: "Cma7", quality: "maj7" },
        { name: "CMA7", quality: "maj7" },
        { name: "Cminor", quality: "minor" },
        { name: "Cminor7", quality: "min7" },
        { name: "CmMAJ7", quality: "minMaj7" },
        { name: "C" + Chr(186) + "7", quality: "dim7" },
        { name: "CAug", quality: "aug" },
        { name: "C7+", quality: "dom7" },
        { name: "CAdd9", quality: "add9" },
        { name: "CMadd9", quality: "add9" },
        { name: "Cadd#11", quality: "major" },
        { name: "C69", quality: "six" },
        { name: "Cadd9/#11", quality: "add9" },
        { name: "Cm7/b5", quality: "halfDim" }
    ]
    for each kind in kinds
        parsed = ParseChordName(kind.name)
        Check(parsed <> invalid, true)
        if parsed <> invalid then Check([kind.name, parsed.quality], [kind.name, kind.quality])
    end for
    ' solfege, words and misspelled chords aren't chords
    for each name in ["DO", "MI", "LA", "SOLm", "am7", "Gm#", "C/G*", "Chorus", "Bridge"]
        Check(ParseChordName(name) = invalid, true)
    end for
end sub

sub TestSimplifyContent()
    Check(SimplifyContent("{ch:G}a {ch:G7}b {ch:C}c" + Chr(10) + "{ch:C}d", ProfileForLevel(0)), "{ch:G}a b {ch:C}c" + Chr(10) + "{ch:C}d")
    Check(SimplifyContent("{ch:G9} {ch:G9}", ProfileForLevel(4)), "{ch:G9} {ch:G9}")
end sub

sub TestCustomSimplify()
    custom = WithQuality(WithQuality(NoCustomization(), "maj7", true), "minor", false)
    custom.bass = "keep"
    profile = CustomProfile(1, custom)
    Check([SimplifyChord("Cmaj7/G", profile), SimplifyChord("Am7", profile), SimplifyChord("D7", profile)], ["Cmaj7/G", "A", "D"])
    Check(IsCustomized(WithQuality(NoCustomization(), "dim", true)), true)
    Check(WithQuality(custom, "minor", true).removed, [])
    ' every kind can be dropped but major, which everything becomes in the end
    Check(CustomProfile(4, WithQuality(NoCustomization(), "major", false)).kept.major, true)
    ' the changes need Pro, and none leave chords as written
    settings = DefaultSettings()
    Check(SimplifyProfile(settings, true), invalid)
    settings.simplifyRemoved = ["dom7"]
    Check(SimplifyProfile(settings, false), invalid)
    Check(SimplifyChord("D7", SimplifyProfile(settings, true)), "D")
end sub

sub TestPhoneCustomization()
    custom = ReadPhoneCustomization("{""added"":[""SEVEN_SUS4"",""NEW_KIND""],""removed"":[""MINOR""],""keepBass"":true,""keepRepeats"":null}")
    Check([custom.added[0], custom.removed[0], custom.bass, custom.repeats], ["sevensus4", "minor", "keep", ""])
    Check(SimplifyChord("C7sus4/G", CustomProfile(1, custom)), "C7sus4/G")
    Check(IsCustomized(ReadPhoneCustomization("nonsense")), false)
end sub

sub TestBlockRows()
    starts = []
    rows = LayoutTab(ParseTabContent("one" + Chr(10) + "two[tab]a{ch:C}b[/tab]three"), 40, starts)
    Check([starts, rows.Count()], [[0, 2, 3], 4])
end sub

sub TestDisplayChord()
    Check([DisplayChord("Bbm7/D", "german"), DisplayChord("B7", "german"), DisplayChord("A#", "german")], ["Bm7/D", "H7", "B"])
    Check([DisplayChord("F#m7", "solfege"), DisplayChord("Bb/D", "solfege"), DisplayChord("N.C.", "solfege")], ["Fa#m7", "Sib/Re", "N.C."])
    Check(DisplayContent("a {ch:B}b", "german"), "a {ch:H}b")
end sub

sub TestChordsIn()
    Check(ChordsIn("{ch:Am} {ch:N.C.} {ch:G}{ch:Am} {ch:AM}"), ["Am", "G", "AM"])
end sub

sub TestChordCandidates()
    names = []
    for each candidate in ChordCandidates("C7sus/G")
        text = candidate.name
        if candidate.simpler then text = "(" + text + ")"
        names.Push(text)
    end for
    Check(names, ["C7sus/G", "C7sus4/G", "(C7sus)", "(C7sus4)", "(Csus4)", "(C)"])
    Check(ChordCandidates("Bbm")[1].name, "A#m")
end sub

sub TestToDiagram()
    ' F as the API stores it, highest string first
    f = ToDiagram(ReadJson("{""frets"":[1,1,2,3,3,1],""fingers"":[0,0,2,4,3,0],""listCapos"":[{""lastString"":5,""fret"":1,""finger"":1,""startString"":0},{}]}"))
    Check([f.firstFret, f.fretCount, f.barres[0].from, f.barres[0].to], [1, 4, 0, 5])
    dots = []
    for each dot in f.dots
        dots.Push(dot.string.ToStr() + ":" + dot.fret.ToStr())
    end for
    Check(dots, ["1:3", "2:3", "3:2"])
    high = ToDiagram({ frets: [8, 8, 9, 10, 0, -1], fingers: [1, 1, 2, 3, 0, 0] })
    Check([high.firstFret, high.fretCount, high.open[0], high.muted[0]], [8, 4, 1, 0])
end sub

sub TestChordChoice()
    Check(ChordChoice("tenor banjo", "", false).instrument.id, "guitar")
    Check(ChordChoice("tenor banjo", "", true).instrument.id, "tenor banjo")
    Check(ChordChoice("guitar", "D A D G A D", false).tuning.name, "Standard")
    Check(ChordChoice("guitar", "D A D G A D", true).tuning.name, "DADGAD")
    ' without Pro, stepping passes over what needs it
    settings = DefaultSettings()
    StepSetting(settings, "instrument", -1, false)
    Check(settings.instrument, "banjo")
end sub
