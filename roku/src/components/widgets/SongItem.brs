' Finds the labels and colors them
sub Init()
    m.title = m.top.FindNode("title")
    m.subtitle = m.top.FindNode("subtitle")
    m.title.color = Theme().accent
    m.subtitle.color = Theme().text
end sub

' Shows itemContent in the row's current size
sub ShowItem()
    item = m.top.itemContent
    if item = invalid or m.top.width = 0 then return
    m.title.width = m.top.width - 56
    m.subtitle.width = m.top.width - 56
    m.title.text = item.title
    m.subtitle.text = item.description
    top = 14
    if item.description = "" then top = (m.top.height - 44) / 2
    m.title.translation = [28, top]
end sub
