' The app's dark theme for the TV

' The colors, sizes in 1080p pixels and safe-area margins. Colors stay under 235 per channel, which Roku asks for (broadcast safe).
function Theme() as object
    return {
        background: "#1E1B16",
        surface: "#2B2620",
        focused: "#53452A",
        text: "#E9E1D8",
        muted: "#D0C5B4",
        accent: "#EBB328",
        marginX: 96,
        marginY: 60
    }
end function

' A Font node of the fixed-width font tabs are shown in
function MonoFont(size as float, bold = false as boolean) as object
    font = CreateObject("roSGNode", "Font")
    font.uri = "pkg:/fonts/roboto_mono_regular.ttf"
    if bold then font.uri = "pkg:/fonts/roboto_mono_bold.ttf"
    font.size = size
    return font
end function
