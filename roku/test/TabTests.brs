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
