' Names the function the task runs
sub Init()
    m.top.functionName = "RunRequest"
end sub

' Makes the request and sets result. The answer is read here, since a song's JSON is big enough to hold up the screen.
sub RunRequest()
    headers = {}
    if m.top.body <> "" then headers["Content-Type"] = "application/json"
    answer = SendRequest(ApiUrl() + m.top.path, headers, m.top.body)
    if answer.code = 200 and answer.json <> invalid
        m.top.result = ReadAnswer(answer.json)
    else
        m.top.result = { status: "error" }
    end if
end sub

' The result for the JSON of a successful answer
function ReadAnswer(json as object) as object
    if m.top.shape = "songs" then return { status: "ok", data: { songs: ReadSongs(json), hasMore: json.hasMore = true } }
    if m.top.shape = "none" then return { status: "ok" }
    song = ReadTab(json)
    if song = invalid then return { status: "missing" }
    return { status: "ok", data: song }
end function
