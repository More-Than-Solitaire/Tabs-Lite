' Names the function the task runs
sub Init()
    m.top.functionName = "RunLayout"
end sub

' Lays the tab out and sets result
sub RunLayout()
    content = m.top.content
    ' as written, chords keep the spelling their author chose
    if m.top.transpose <> 0 or m.top.useFlats then content = TransposeContent(content, m.top.transpose, m.top.useFlats)
    if m.top.profile <> invalid then content = SimplifyContent(content, m.top.profile)
    blockRows = []
    m.top.result = {
        chords: ChordsIn(content),
        rows: LayoutTab(ParseTabContent(DisplayContent(content, m.top.notation)), m.top.columns, blockRows),
        blockRows: blockRows
    }
end sub
