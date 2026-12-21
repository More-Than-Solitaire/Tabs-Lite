' Sets up the list, empty
sub Init()
    m.list = m.top.FindNode("list")
    m.message = m.top.FindNode("message")
    m.message.color = Theme().muted
    m.list.drawFocusFeedbackOnTop = false
    m.list.ObserveField("itemSelected", "OnItemSelected")
    SizeList()
end sub

' Fits the list and message to width and visibleRows
sub SizeList()
    m.list.itemSize = [m.top.width, 104]
    m.list.numRows = m.top.visibleRows
    m.message.width = m.top.width
end sub

' Lists items, from the first
sub ShowItems()
    content = CreateObject("roSGNode", "ContentNode")
    for each item in m.top.items
        row = content.CreateChild("ContentNode")
        row.title = item.title
        row.description = item.subtitle
    end for
    m.list.content = content
    m.list.visible = m.top.items.Count() > 0
    m.message.visible = not m.list.visible
end sub

' Shows message where the list would be
sub ShowMessage()
    m.message.text = m.top.message
end sub

' Passes on the item picked
sub OnItemSelected()
    m.top.picked = m.list.itemSelected
end sub

' Gives the list the remote's focus
sub TakeFocus()
    if m.top.takeFocus and m.list.visible then m.list.SetFocus(true)
end sub
