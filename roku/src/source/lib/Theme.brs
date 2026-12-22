' The app's colors, those of the phone app's dark and light themes

' The colors, by the theme chosen in the settings. They stay under 235 per channel, which Roku asks for (broadcast safe).
function Theme() as object
    ' the registry is slow to read, and each line of a tab asks for a color
    if m.themeColors <> invalid then return m.themeColors
    m.themeColors = {
        name: "dark",
        background: "#1E1B16",
        surface: "#2B2620",
        focused: "#53452A",
        text: "#E9E1D8",
        muted: "#D0C5B4",
        accent: "#EBB328",
        onAccent: "#1E1B16"
    }
    if ThemeName() = "light"
        m.themeColors = {
            name: "light",
            background: "#EBE7DF",
            surface: "#DDD6CB",
            focused: "#E6CD94",
            text: "#1E1B16",
            muted: "#4D4639",
            accent: "#795900",
            onAccent: "#EBE7DF"
        }
    end if
    return m.themeColors
end function

' The theme chosen, "dark" or "light". It's kept apart from the other settings, so it can be read without them.
function ThemeName() as string
    section = CreateObject("roRegistrySection", "theme")
    if section.Exists("name") and section.Read("name") = "light" then return "light"
    return "dark"
end function

' Saves the theme chosen; components made from now on have its colors
sub SaveThemeName(name as string)
    section = CreateObject("roRegistrySection", "theme")
    section.Write("name", name)
    section.Flush()
end sub

' The image behind what's highlighted
function FocusImage() as string
    return "pkg:/images/focus_" + Theme().name + ".9.png"
end function

' The image behind what was highlighted in a list that doesn't have the focus
function FootprintImage() as string
    return "pkg:/images/footprint_" + Theme().name + ".9.png"
end function

' The colors for Roku's own dialogs and keyboards
function ThemePalette() as object
    colors = Theme()
    palette = CreateObject("roSGNode", "RSGPalette")
    palette.colors = {
        PrimaryTextColor: colors.text,
        SecondaryTextColor: colors.muted,
        FocusColor: colors.accent,
        FocusItemColor: colors.onAccent,
        KeyboardColor: colors.focused,
        InputFieldColor: colors.focused,
        DialogBackgroundColor: colors.surface,
        DialogItemColor: colors.accent,
        DialogTextColor: colors.text,
        DialogFocusColor: colors.accent,
        DialogFocusItemColor: colors.onAccent,
        DialogSecondaryTextColor: colors.muted,
        DialogSecondaryItemColor: colors.focused,
        DialogInputFieldColor: colors.focused,
        DialogKeyboardColor: colors.focused,
        DialogFootprintColor: colors.focused
    }
    return palette
end function

' A Font node of the fixed-width font tabs are shown in
function MonoFont(size as float, bold = false as boolean) as object
    font = CreateObject("roSGNode", "Font")
    font.uri = "pkg:/fonts/roboto_mono_regular.ttf"
    if bold then font.uri = "pkg:/fonts/roboto_mono_bold.ttf"
    font.size = size
    return font
end function
