' Draws the code
sub ShowCode()
    m.top.RemoveChildrenIndex(m.top.GetChildCount(), 0)
    if m.top.text = "" then return
    grid = QrMatrix(m.top.text)
    if grid = invalid then return
    ' four light squares are needed on each side, and whole pixels, or a phone may not read it
    square = m.top.size \ (grid.Count() + 8)
    width = square * (grid.Count() + 8)
    AddBox(0, 0, width, width, "#EBEBEB")
    for y = 0 to grid.Count() - 1
        x = 0
        while x < grid.Count()
            length = 0
            while x + length < grid.Count() and grid[y][x + length] = 1
                length = length + 1
            end while
            if length > 0 then AddBox((x + 4) * square, (y + 4) * square, length * square, square, "#101010")
            x = x + length + 1
        end while
    end for
end sub

' Adds a filled box
sub AddBox(x as integer, y as integer, width as integer, height as integer, color as string)
    rectangle = m.top.CreateChild("Rectangle")
    rectangle.translation = [x, y]
    rectangle.width = width
    rectangle.height = height
    rectangle.color = color
end sub
