' Names the function the task runs
sub Init()
    m.top.functionName = "RunRequest"
end sub

' Makes the request and sets result. The answer is read here, since a song's JSON is big enough to hold up the screen.
sub RunRequest()
    port = CreateObject("roMessagePort")
    transfer = CreateObject("roUrlTransfer")
    transfer.SetMessagePort(port)
    transfer.SetCertificatesFile("common:/certs/ca-bundle.crt")
    transfer.EnableEncodings(true)
    transfer.SetUrl(ApiUrl() + m.top.path)

    result = { status: "error" }
    if transfer.AsyncGetToString()
        ' Roku wants an answer on screen within 10 seconds
        message = Wait(9000, port)
        if message = invalid
            transfer.AsyncCancel()
        else if message.GetResponseCode() = 200
            result = ReadAnswer(ParseJson(message.GetString()))
        end if
    end if
    m.top.result = result
end sub

' The result for the JSON of a successful answer
function ReadAnswer(json as dynamic) as object
    if json = invalid then return { status: "error" }
    if m.top.shape = "songs" then return { status: "ok", data: ReadSongs(json) }
    song = ReadTab(json)
    if song = invalid then return { status: "missing" }
    return { status: "ok", data: song }
end function
