' Sets up the screen, empty until args is set
sub Init()
    m.title = m.top.FindNode("title")
    m.list = m.top.FindNode("actions")
    m.text = m.top.FindNode("text")
    m.code = m.top.FindNode("code")
    m.link = m.top.FindNode("link")
    m.title.color = Theme().accent
    m.text.color = Theme().text
    m.link.color = Theme().muted
    m.account = m.global.account
    m.actions = []
    m.sharing = invalid
    m.top.focusable = true
    m.list.ObserveField("picked", "OnPicked")
    m.account.ObserveField("answer", "OnAnswer")
    m.top.ObserveField("args", "Load")
    m.top.ObserveField("shown", "OnShown")
end sub

' Looks up how the playlist is shared
sub Load()
    m.title.text = "Share " + m.top.args.title
    m.list.message = "Loading..."
    AskFor("sharing", "")
end sub

' Has the account do something with the playlist; uid is the person it's about, or ""
sub AskFor(action as string, uid as string)
    m.account.CallFunc("Ask", { action: action, playlistId: m.top.args.playlistId, uid: uid })
end sub

' Shows how the playlist is shared and what can be done
sub ShowSharing()
    m.actions = []
    m.code.text = ""
    m.link.text = ""
    if m.sharing.link <> ""
        m.actions.Push({ id: "stopLink", title: "Stop sharing", subtitle: "The link stops working" })
        m.text.text = "Anyone with this link can open the playlist, and sees it as it is then. Scan the code with a phone to open or send it."
        ShowLink(m.sharing.link)
    else
        m.actions.Push({ id: "invite", title: "Invite people", subtitle: "Only people you invite can open it" })
        if m.sharing.people.Count() = 0 then m.actions.Push({ id: "shareLink", title: "Share with a link", subtitle: "Anyone with the link can open it" })
        if m.sharing.invites then m.actions.Push({ id: "cancelInvites", title: "Cancel invites", subtitle: "People who joined stay" })
        for each person in m.sharing.people
            m.actions.Push({ id: "remove", title: person.name, subtitle: "Can open it. OK to remove.", uid: person.uid })
        end for
        if m.sharing.invite <> invalid
            m.text.text = "Anyone who opens this link within a week and signs in can open the playlist and your private tabs in it. Scan the code with a phone to send it to them. It's shown only now."
            ShowLink(m.sharing.invite)
        else
            m.text.text = "Sharing with people lets them open the playlist, but not change it."
        end if
    end if
    m.list.items = m.actions
    if m.top.visible then OnShown()
end sub

' Shows a link as text and as a code for a phone
sub ShowLink(link as string)
    m.code.text = link
    m.link.text = link
end sub

' Does what was picked
sub OnPicked()
    action = m.actions[m.list.picked]
    if action = invalid then return
    if action.id = "remove"
        m.removing = action.uid
        ShowMessage("Remove " + action.title + "?", ["They won't be able to open this playlist any more, or your private tabs they joined through it."], ["Remove", "Cancel"], "OnRemove")
    else
        AskFor(action.id, "")
    end if
end sub

' Removes the person
sub OnRemove()
    if DialogButton() = 0 then AskFor("removeMember", m.removing)
end sub

' The account answered
sub OnAnswer()
    answer = m.account.answer
    isSharing = false
    for each action in ["sharing", "shareLink", "stopLink", "invite", "cancelInvites", "removeMember"]
        if answer.action = action then isSharing = true
    end for
    if not isSharing or not m.top.visible then return
    if answer.status = "ok"
        if answer.data.playlistId <> m.top.args.playlistId then return
        m.sharing = answer.data
        ShowSharing()
    else
        m.list.message = answer.message
        if m.sharing <> invalid then ShowMessage("Share", [answer.message], ["OK"])
    end if
end sub

' The screen came to the front, or its list arrived
sub OnShown()
    if m.actions.Count() > 0
        if not m.list.IsInFocusChain() then m.list.takeFocus = true
    else
        m.top.SetFocus(true)
    end if
end sub
