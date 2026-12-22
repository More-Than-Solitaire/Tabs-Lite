' QR codes (ISO/IEC 18004), so a phone can open a link the TV shows. Byte mode with the lowest error correction, up to version 6.

' The most bytes that fit
function MaxQrLength() as integer
    return 134
end function

' The code for text as rows of 0 (light) and 1 (dark), without the light border it needs around it; invalid if text is too long
function QrMatrix(text as string) as object
    ' for each version: bytes of data, bytes of error correction in a block, blocks
    versions = [[19, 7, 1], [34, 10, 1], [55, 15, 1], [80, 20, 1], [108, 26, 1], [136, 18, 2]]
    bytes = CreateObject("roByteArray")
    bytes.FromAsciiString(text)
    version = 0
    for i = versions.Count() - 1 to 0 step -1
        ' the mode and length take a byte and a half
        if bytes.Count() + 2 <= versions[i][0] then version = i + 1
    end for
    if version = 0 then return invalid
    layout = versions[version - 1]
    codewords = QrCodewords(QrData(bytes, layout[0]), layout[1], layout[2])

    size = 17 + version * 4
    grid = []
    for y = 0 to size - 1
        row = []
        for x = 0 to size - 1
            ' -1 is a place for data
            row.Push(-1)
        end for
        grid.Push(row)
    end for
    QrFinder(grid, 0, 0)
    QrFinder(grid, size - 7, 0)
    QrFinder(grid, 0, size - 7)
    if version > 1 then QrAlignment(grid, size - 7)
    for i = 8 to size - 9
        grid[6][i] = (i + 1) mod 2
        grid[i][6] = (i + 1) mod 2
    end for
    QrFormat(grid)
    QrPlace(grid, codewords)
    return grid
end function

' The data as a list of `length` bytes: mode, length, text and padding
function QrData(bytes as object, length as integer) as object
    ' mode 4 (bytes) in 4 bits, then the length in 8, so each byte straddles two
    nibbles = [4, bytes.Count() \ 16, bytes.Count() mod 16]
    for each value in bytes
        nibbles.Push(value \ 16)
        nibbles.Push(value mod 16)
    end for
    nibbles.Push(0)
    data = []
    for i = 0 to nibbles.Count() - 2 step 2
        data.Push(nibbles[i] * 16 + nibbles[i + 1])
    end for
    padding = 236
    while data.Count() < length
        data.Push(padding)
        padding = 253 - padding
    end while
    return data
end function

' The data split into blocks and mixed, followed by the blocks' error correction, mixed the same way
function QrCodewords(data as object, correction as integer, blocks as integer) as object
    powers = []
    logs = []
    logs[255] = 0
    value = 1
    for i = 0 to 254
        powers.Push(value)
        logs[value] = i
        value = value * 2
        if value > 255 then value = QrXor(value, 285)
    end for

    ' the generator polynomial, by its coefficients' powers of 2
    generator = [0]
    for i = 0 to correction - 1
        longer = [0]
        for j = 0 to generator.Count() - 1
            carried = powers[(generator[j] + i) mod 255]
            if j + 1 < generator.Count() then carried = QrXor(carried, powers[generator[j + 1]])
            longer.Push(logs[carried])
        end for
        generator = longer
    end for

    size = data.Count() \ blocks
    remainders = []
    for block = 0 to blocks - 1
        rest = []
        for i = 0 to size - 1
            rest.Push(data[block * size + i])
        end for
        for i = 1 to correction
            rest.Push(0)
        end for
        for i = 0 to size - 1
            lead = rest[i]
            if lead <> 0
                for j = 0 to correction
                    rest[i + j] = QrXor(rest[i + j], powers[(logs[lead] + generator[j]) mod 255])
                end for
            end if
        end for
        remainders.Push(rest)
    end for

    mixed = []
    for i = 0 to size - 1
        for block = 0 to blocks - 1
            mixed.Push(data[block * size + i])
        end for
    end for
    for i = size to size + correction - 1
        for block = 0 to blocks - 1
            mixed.Push(remainders[block][i])
        end for
    end for
    return mixed
end function

' a xor b, which this language has no operator for
function QrXor(a as integer, b as integer) as integer
    return (a or b) - (a and b)
end function

' Draws the large square of a corner at x and y, with the light line around it
sub QrFinder(grid as object, x as integer, y as integer)
    size = grid.Count()
    for i = -1 to 7
        for j = -1 to 7
            if y + i >= 0 and y + i < size and x + j >= 0 and x + j < size
                edge = (i = 0 or i = 6) and j >= 0 and j <= 6 or (j = 0 or j = 6) and i >= 0 and i <= 6
                middle = i >= 2 and i <= 4 and j >= 2 and j <= 4
                grid[y + i][x + j] = 0
                if edge or middle then grid[y + i][x + j] = 1
            end if
        end for
    end for
end sub

' Draws the small square centered at `center` both ways
sub QrAlignment(grid as object, center as integer)
    for i = -2 to 2
        for j = -2 to 2
            grid[center + i][center + j] = 1
            if (Abs(i) = 1 and Abs(j) <= 1) or (Abs(j) = 1 and Abs(i) <= 1) then grid[center + i][center + j] = 0
        end for
    end for
end sub

' Writes which error correction (L) and mask (0) are used, twice
sub QrFormat(grid as object)
    size = grid.Count()
    bits = "111011111000100"
    for i = 0 to 14
        bit = Val(Mid(bits, i + 1, 1), 10)
        ' around the top left square, skipping the dotted lines
        if i < 6
            grid[8][i] = bit
        else if i < 8
            grid[8][i + 1] = bit
        else if i = 8
            grid[7][8] = bit
        else
            grid[14 - i][8] = bit
        end if
        ' and along the other two
        if i < 7
            grid[size - 1 - i][8] = bit
        else
            grid[8][size - 15 + i] = bit
        end if
    end for
    grid[size - 8][8] = 1
end sub

' Fills the free places with the codewords, two columns at a time from the bottom right, up and down in turn, masked
sub QrPlace(grid as object, codewords as object)
    size = grid.Count()
    index = 0
    weight = 128
    upward = true
    right = size - 1
    while right > 0
        ' the dotted line's column is skipped
        if right = 6 then right = 5
        for offset = 0 to size - 1
            y = offset
            if upward then y = size - 1 - offset
            for x = right to right - 1 step -1
                if grid[y][x] = -1
                    bit = 0
                    if index < codewords.Count() and (codewords[index] and weight) <> 0 then bit = 1
                    if (x + y) mod 2 = 0 then bit = 1 - bit
                    grid[y][x] = bit
                    weight = weight \ 2
                    if weight = 0
                        weight = 128
                        index = index + 1
                    end if
                end if
            end for
        end for
        upward = not upward
        right = right - 2
    end while
end sub
