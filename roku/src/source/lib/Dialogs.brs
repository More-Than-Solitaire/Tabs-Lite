' Dialogs over a screen, the same for all of them

' Shows a message with buttons. The function named handler, if not "", is called when one is pressed; DialogButton says which.
sub ShowMessage(title as string, message as object, buttons as object, handler = "OnDialogClose" as string)
    dialog = CreateObject("roSGNode", "StandardMessageDialog")
    dialog.title = title
    dialog.message = message
    dialog.buttons = buttons
    OpenDialog(dialog, handler)
end sub

' Asks for text; domain is a keyboardDomain such as "email". DialogText has what was typed.
sub AskForText(title as string, message as object, domain as string, text as string, button as string, handler as string)
    dialog = CreateObject("roSGNode", "StandardKeyboardDialog")
    dialog.title = title
    dialog.message = message
    dialog.keyboardDomain = domain
    dialog.text = text
    if domain = "password" then dialog.textEditBox.secureMode = true
    dialog.buttons = [button, "Cancel"]
    OpenDialog(dialog, handler)
end sub

' Opens dialog in place of any that's open
sub OpenDialog(dialog as object, handler as string)
    m.dialog = dialog
    palette = CreateObject("roSGNode", "RSGPalette")
    palette.colors = {
        DialogBackgroundColor: Theme().surface,
        DialogItemColor: Theme().accent,
        DialogTextColor: Theme().text,
        DialogFocusColor: Theme().accent,
        DialogFocusItemColor: Theme().background,
        DialogSecondaryTextColor: Theme().muted,
        DialogSecondaryItemColor: Theme().focused,
        DialogInputFieldColor: Theme().focused,
        DialogKeyboardColor: Theme().focused,
        DialogFootprintColor: Theme().focused
    }
    dialog.palette = palette
    dialog.ObserveField("buttonSelected", handler)
    m.top.GetScene().dialog = dialog
end sub

' Closes the dialog and says which button was pressed, from 0
function DialogButton() as integer
    button = m.dialog.buttonSelected
    m.dialog.UnobserveField("buttonSelected")
    m.dialog.close = true
    return button
end function

' What was typed in the dialog
function DialogText() as string
    return m.dialog.text
end function

' Closes a dialog that only had something to say
sub OnDialogClose()
    DialogButton()
end sub
