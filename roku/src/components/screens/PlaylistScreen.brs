' Sets up the screen, empty until args is set
sub Init()
    m.title = m.top.FindNode("title")
    m.description = m.top.FindNode("description")
    m.songs = m.top.FindNode("songs")
    m.title.color = Theme().accent
    m.description.color = Theme().text
    m.top.FindNode("hint").color = Theme().muted
    m.songs.message = "No songs yet. Press * while a tab is open to add it to a playlist."
    m.account = m.global.account
    m.top.focusable = true
    m.songs.ObserveField("picked", "OnPicked")
    m.account.ObserveField("library", "ShowPlaylist")
    m.top.ObserveField("args", "ShowPlaylist")
    m.top.ObserveField("shown", "OnShown")
end sub

' The playlist, or invalid once it's been deleted, perhaps on another device
function ShownPlaylist() as object
    return FindPlaylist(m.account.library, m.top.args.playlistId)
end function

' Shows the playlist as it is now
sub ShowPlaylist()
    shown = ShownPlaylist()
    if shown = invalid then return
    m.title.text = shown.title
    m.description.text = shown.description
    items = []
    for each entry in shown.entries
        items.Push({ title: EntryTitle(entry), subtitle: entry.artist })
    end for
    m.songs.items = items
end sub

' Takes the focus: the songs, or the screen itself if there are none, so * still works
sub FocusSongs()
    if ShownPlaylist() <> invalid and ShownPlaylist().entries.Count() > 0
        m.songs.takeFocus = true
    else
        m.top.SetFocus(true)
    end if
end sub

' The screen came to the front
sub OnShown()
    FocusSongs()
end sub

' Opens the song picked, with the ones after it to go on to
sub OnPicked()
    entry = ShownPlaylist().entries[m.songs.picked]
    if entry <> invalid then m.top.navigate = { screen: "TabScreen", args: { tabId: entry.tabId, playlistId: m.top.args.playlistId, index: m.songs.picked } }
end sub

' Offers what can be done with the playlist and the song highlighted
sub ShowActions()
    m.actions = []
    entries = ShownPlaylist().entries
    m.index = m.songs.focused
    message = []
    if entries[m.index] <> invalid
        message.Push(EntryTitle(entries[m.index]))
        if m.index > 0 then m.actions.Push("Move up")
        if m.index < entries.Count() - 1 then m.actions.Push("Move down")
        m.actions.Push("Remove from playlist")
    end if
    if HasAccounts() then m.actions.Push("Share playlist")
    m.actions.Append(["Rename playlist", "Change description", "Delete playlist", "Cancel"])
    ShowMessage(ShownPlaylist().title, message, m.actions, "OnAction")
end sub

' Does what was picked
sub OnAction()
    action = m.actions[DialogButton()]
    if action = "Rename playlist"
        AskForText("Rename playlist", [], "generic", ShownPlaylist().title, "Rename", "OnRename")
    else if action = "Change description"
        AskForText("Description", [], "generic", ShownPlaylist().description, "Save", "OnDescribe")
    else if action = "Share playlist"
        if m.account.state.pro
            m.top.navigate = { screen: "ShareScreen", args: { playlistId: m.top.args.playlistId, title: ShownPlaylist().title } }
        else
            ShowMessage("Share playlist", ["Sharing playlists needs Tabs Lite Pro. You can get it under Account on the first screen."], ["OK"])
        end if
    else if action = "Delete playlist"
        ShowMessage("Delete playlist?", ["This deletes """ + ShownPlaylist().title + """ for good."], ["Delete", "Cancel"], "OnDelete")
    else if action = "Remove from playlist"
        ChangeEntry({ op: "remove" })
    else if action = "Move up"
        ChangeEntry({ op: "move", by: -1 })
    else if action = "Move down"
        ChangeEntry({ op: "move", by: 1 })
    end if
end sub

' Makes a change to the song highlighted, and keeps the highlight on it
sub ChangeEntry(change as object)
    change.index = m.index
    change.tabId = ShownPlaylist().entries[m.index].tabId
    SaveChange(change)
    FocusSongs()
    target = m.index
    if change.op = "move" then target = m.index + change.by
    if target >= ShownPlaylist().entries.Count() then target = ShownPlaylist().entries.Count() - 1
    if target >= 0 then m.songs.jumpTo = target
end sub

' Changes the playlist, or says why it can't be
sub SaveChange(change as object)
    problem = m.account.CallFunc("Edit", { playlistId: m.top.args.playlistId, change: change })
    if problem <> "" then ShowMessage(m.title.text, [problem], ["OK"])
end sub

' Renames the playlist
sub OnRename()
    title = DialogText().Trim()
    if DialogButton() = 0 and title <> "" then SaveChange({ op: "rename", title: title })
end sub

' Changes the description
sub OnDescribe()
    description = DialogText().Trim()
    if DialogButton() = 0 then SaveChange({ op: "describe", description: description })
end sub

' Deletes the playlist
sub OnDelete()
    if DialogButton() <> 0 then return
    problem = m.account.CallFunc("Remove", m.top.args.playlistId)
    if problem <> ""
        ShowMessage(m.title.text, [problem], ["OK"])
    else
        m.top.finished = true
    end if
end sub

' * offers what can be done
function OnKeyEvent(key as string, press as boolean) as boolean
    if not press or key <> "options" or ShownPlaylist() = invalid then return false
    ShowActions()
    return true
end function
