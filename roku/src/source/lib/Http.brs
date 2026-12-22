' HTTP requests, for Task threads only: they wait for the answer

' Makes a request and waits for the answer, {code, json}: code is 0 if none came, and json invalid if it isn't JSON.
' body is sent with a POST, and "" makes it a GET.
function SendRequest(url as string, headers as object, body as string) as object
    port = CreateObject("roMessagePort")
    transfer = CreateObject("roUrlTransfer")
    transfer.SetMessagePort(port)
    transfer.SetCertificatesFile("common:/certs/ca-bundle.crt")
    transfer.EnableEncodings(true)
    ' or an error's explanation would be thrown away
    transfer.RetainBodyOnError(true)
    transfer.SetHeaders(headers)
    transfer.SetUrl(url)
    if body = ""
        started = transfer.AsyncGetToString()
    else
        started = transfer.AsyncPostFromString(body)
    end if
    if not started then return { code: 0, json: invalid }
    ' Roku wants an answer on screen within 10 seconds
    message = Wait(9000, port)
    if message = invalid
        transfer.AsyncCancel()
        return { code: 0, json: invalid }
    end if
    code = message.GetResponseCode()
    if code < 0 then code = 0
    return { code: code, json: ReadJson(message.GetString()) }
end function
