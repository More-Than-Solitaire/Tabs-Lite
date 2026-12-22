' Sets up the list, empty
sub Init()
    m.list = m.top.FindNode("list")
    m.message = m.top.FindNode("message")
    m.message.color = Theme().muted
    m.list.drawFocusFeedbackOnTop = false
    m.list.focusBitmapUri = FocusImage()
    m.list.focusFootprintBitmapUri = FootprintImage()
    m.list.ObserveField("itemSelected", "OnItemSelected")
    m.list.ObserveField("itemFocused", "OnItemFocused")
    SizeList()
end sub

' Fits the list and message to width and visibleRows
sub SizeList()
    m.list.itemSize = [m.top.width, 104]
    m.list.numRows = m.top.visibleRows
    m.message.width = m.top.width
end sub

' Lists items, from the first unless they only go on from the ones listed
sub ShowItems()
    shown = m.list.content
    keep = 0
    if shown <> invalid then keep = shown.GetChildCount()
    if keep > m.top.items.Count() then keep = 0
    for i = 0 to keep - 1
        row = shown.GetChild(i)
        if row.title <> m.top.items[i].title or row.description <> m.top.items[i].subtitle
            keep = 0
            exit for
        end if
    end for
    if keep = 0 then shown = CreateObject("roSGNode", "ContentNode")
    for i = keep to m.top.items.Count() - 1
        row = shown.CreateChild("ContentNode")
        row.title = m.top.items[i].title
        row.description = m.top.items[i].subtitle
    end for
    if keep = 0 then m.list.content = shown
    m.list.visible = m.top.items.Count() > 0
    m.message.visible = not m.list.visible
end sub

' Passes on which item is highlighted
sub OnItemFocused()
    m.top.focused = m.list.itemFocused
end sub

' Highlights an item
sub JumpToItem()
    m.list.jumpToItem = m.top.jumpTo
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
