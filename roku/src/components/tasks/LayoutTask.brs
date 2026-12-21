' Names the function the task runs
sub Init()
    m.top.functionName = "RunLayout"
end sub

' Lays the tab out and sets result
sub RunLayout()
    content = m.top.content
    ' as written, chords keep the spelling their author chose
    if m.top.transpose <> 0 or m.top.useFlats then content = TransposeContent(content, m.top.transpose, m.top.useFlats)
    m.top.result = { rows: LayoutTab(ParseTabContent(content), m.top.columns) }
end sub
