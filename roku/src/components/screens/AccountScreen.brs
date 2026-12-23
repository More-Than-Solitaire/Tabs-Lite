' Shows the account as it is, and looks up what Pro costs
sub Init()
    m.list = m.top.FindNode("actions")
    m.text = m.top.FindNode("text")
    m.top.FindNode("heading").color = Theme().accent
    m.text.color = Theme().text
    m.account = m.global.account
    ' what Pro costs here, or "" until that's known
    m.price = ""
    ' "signIn", "signUp" or "resetPassword", while its email address and password are asked for
    m.asking = ""
    m.email = ""
    m.list.ObserveField("picked", "OnPicked")
    m.account.ObserveField("state", "ShowAccount")
    m.account.ObserveField("answer", "OnAnswer")
    m.top.ObserveField("shown", "OnShown")
    ShowAccount()
    m.account.CallFunc("LoadPrice", invalid)
end sub

' What Pro adds on a Roku and elsewhere
function Benefits() as string
    bullet = Chr(10) + Chr(8226) + " "
    text = "Tabs Lite Pro (optional), for all your devices:"
    text = text + bullet + "Favorites and playlists synced to your account"
    text = text + bullet + "Sharing playlists with a link or with people you invite"
    text = text + bullet + "Showing tabs here from your phone, as a remote"
    text = text + bullet + "Chord diagrams in alternate tunings and for tenor banjo, and picking which chords simplifying keeps"
    text = text + bullet + "More instruments and tunings in the tuner"
    text = text + bullet + "In the phone app: page turners and foot pedals"
    return text + bullet + "Priority support"
end function

' Shows who's signed in and what they can do
sub ShowAccount()
    state = m.account.state
    breaks = Chr(10) + Chr(10)
    m.actions = []
    if state.signedIn
        AddAction("password", "Change password", "Emails you a link")
        AddAction("signOut", "Sign out", "")
        AddAction("delete", "Delete account", "")
        if state.pro
            until = "Tabs Lite Pro is active."
            if state.until <> "" then until = "Tabs Lite Pro is active until " + ReadableDate(state.until) + ", unless it renews before then."
            m.text.text = "Signed in as " + state.email + breaks + until
            if state.onRoku then m.text.text = m.text.text + breaks + "To cancel a subscription bought on this Roku, highlight Tabs Lite on the Roku home screen, press * and choose Manage subscription."
            m.text.text = m.text.text + breaks + "Priority support: support@tabslite.com"
        else
            m.actions.Unshift({ id: "buy", title: "Get Tabs Lite Pro", subtitle: m.price })
            m.text.text = "Signed in as " + state.email + breaks + "You have a free account." + breaks + Benefits()
        end if
    else
        AddAction("signIn", "Sign in", "With your email address and password")
        AddAction("signUp", "Create a free account", "")
        AddAction("resetPassword", "Set or reset a password", "Emails you a link")
        m.text.text = "Accounts are free, and you don't need Tabs Lite Pro to sign in. If you already use Tabs Lite with Google or an emailed link, set a password first: it's for the same account." + breaks + Benefits()
        if m.price <> "" then m.text.text = m.text.text + breaks + "Pro is " + m.price + ". You can get it any time after signing in."
    end if
    m.list.items = m.actions
    if m.top.visible and m.list.IsInFocusChain() then m.list.takeFocus = true
end sub

' Adds something that can be done
sub AddAction(id as string, title as string, subtitle as string)
    m.actions.Push({ id: id, title: title, subtitle: subtitle })
end sub

' A date like 2027-06-30 as text
function ReadableDate(day as string) as string
    date = CreateObject("roDateTime")
    date.FromISO8601String(day + "T12:00:00Z")
    return date.AsDateString("long-date")
end function

' Does what was picked
sub OnPicked()
    action = m.actions[m.list.picked]
    if action = invalid then return
    state = m.account.state
    if action.id = "signIn" or action.id = "signUp" or action.id = "resetPassword"
        m.asking = action.id
        context = "signin"
        if action.id = "signUp" then context = "signup"
        m.account.CallFunc("AskForEmail", context)
    else if action.id = "password"
        m.account.CallFunc("Ask", { action: "resetPassword", email: state.email })
        m.email = state.email
    else if action.id = "buy"
        ShowProgress("Opening Roku Pay...")
        m.account.CallFunc("Buy", invalid)
    else if action.id = "signOut"
        ShowMessage("Sign out?", ["What's in your account stays there. You'll be signed out on this Roku."], ["Sign out", "Cancel"], "OnSignOut")
    else if action.id = "delete"
        ShowMessage("Delete account?", ["This deletes your Tabs Lite account and everything in it for good, on all your devices.", "It doesn't cancel a Tabs Lite Pro subscription. Cancel that where you bought it."], ["Cancel", "Delete account"], "OnDelete")
    end if
end sub

' Shows that something is under way, in place of any dialog
sub ShowProgress(title as string)
    dialog = CreateObject("roSGNode", "StandardProgressDialog")
    dialog.title = title
    OpenDialog(dialog, "OnDialogClose")
end sub

' Closes a progress dialog
sub CloseProgress()
    if m.dialog <> invalid and m.dialog.SubType() = "StandardProgressDialog" then m.dialog.close = true
end sub

' Asks for the email address by keyboard
sub AskEmail()
    AskForText("Email address", [], "email", m.email, "Continue", "OnEmailTyped")
end sub

' The email address was typed
sub OnEmailTyped()
    email = DialogText().Trim()
    if DialogButton() = 0 and email <> ""
        m.email = email
        OnEmailKnown()
    end if
end sub

' Goes on with the email address: asks for the password, or sends the link to set one
sub OnEmailKnown()
    if m.asking = "resetPassword"
        ShowProgress("Sending...")
        m.account.CallFunc("Ask", { action: "resetPassword", email: m.email })
    else if m.asking = "signUp"
        AskForText("Choose a password", ["For " + m.email + ". At least 8 characters."], "password", "", "Create account", "OnPassword")
    else
        AskForText("Password", ["For " + m.email + "."], "password", "", "Sign in", "OnPassword")
    end if
end sub

' The password was typed
sub OnPassword()
    password = DialogText()
    if DialogButton() <> 0 then return
    if m.asking = "signUp" and Len(password) < 8
        ShowMessage("Choose a longer password", ["It needs at least 8 characters."], ["Try again", "Cancel"], "OnTryAgain")
        return
    end if
    ShowProgress("Signing in...")
    m.account.CallFunc("Ask", { action: m.asking, email: m.email, password: password })
end sub

' Asks for the password again, or lets them leave it
sub OnTryAgain()
    if DialogButton() = 0 then OnEmailKnown()
end sub

' Signs out
sub OnSignOut()
    if DialogButton() = 0 then m.account.CallFunc("SignOut", invalid)
end sub

' Deletes the account
sub OnDelete()
    if DialogButton() <> 1 then return
    ShowProgress("Deleting...")
    m.account.CallFunc("Ask", { action: "deleteAccount" })
end sub

' Something asked for here is done, or failed
sub OnAnswer()
    if not m.top.visible then return
    answer = m.account.answer
    if answer.action = "price"
        if answer.status = "ok" and answer.data.cost <> ""
            m.price = answer.data.cost + " a year"
            ShowAccount()
        end if
        return
    else if answer.action = "email"
        m.email = answer.data.email
        if m.email = ""
            AskEmail()
        else
            OnEmailKnown()
        end if
        return
    else if answer.action = "saved" or answer.action = "signedOut"
        ShowMessage("Account", [answer.message], ["OK"])
        return
    end if

    CloseProgress()
    if answer.action = "resetPassword" and answer.status = "ok"
        ShowMessage("Check your email", ["If " + m.email + " has a Tabs Lite account, there's an email on its way with a link to set its password. Then sign in here."], ["OK"])
    else if answer.action = "signIn" and answer.status <> "ok"
        ShowMessage("Couldn't sign in", [answer.message], ["Try again", "Cancel"], "OnTryAgain")
    else if answer.action = "buy" and answer.status = "ok"
        ShowMessage("Thank you!", ["Tabs Lite Pro is on for " + m.account.state.email + ", on all your devices."], ["OK"])
    else if answer.status <> "ok" and answer.message <> ""
        ShowMessage("Account", [answer.message], ["OK"])
    end if
end sub

' The screen came to the front
sub OnShown()
    m.list.takeFocus = true
end sub
