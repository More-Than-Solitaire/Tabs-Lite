' Requests to Firebase (sign-in, Firestore and callable functions) over HTTP, for Task threads. Roku has no Firebase SDK.

' The headers of a JSON request, made as the account if idToken isn't ""
function JsonHeaders(idToken as string) as object
    headers = { "Content-Type": "application/json" }
    if idToken <> "" then headers["Authorization"] = "Bearer " + idToken
    return headers
end function

' Calls a method of the sign-in service, e.g. "signInWithPassword"; the answer as from SendRequest
function CallAuth(method as string, body as object) as object
    return SendRequest(AuthUrl() + "/accounts:" + method + "?key=" + FirebaseApiKey(), JsonHeaders(""), FormatJson(body))
end function

' What to tell someone whose sign-in, or new account, was refused with an answer from CallAuth
function AuthErrorText(answer as object) as string
    if answer.code = 0 then return "Couldn't connect. Check the internet connection and try again."
    code = ""
    if answer.json <> invalid and answer.json.error <> invalid then code = TextOr(answer.json.error.message, "")
    ' some codes have an explanation after them, as in "WEAK_PASSWORD : ..."
    code = code.Split(" ")[0]
    if code = "INVALID_LOGIN_CREDENTIALS" or code = "INVALID_PASSWORD" or code = "EMAIL_NOT_FOUND"
        return "That email address and password don't match. If you've never set a password, choose ""Set or reset a password""."
    else if code = "EMAIL_EXISTS"
        return "There's already an account with this email address. Choose Sign in instead."
    else if code = "INVALID_EMAIL" or code = "MISSING_EMAIL"
        return "That email address doesn't look right."
    else if code = "WEAK_PASSWORD" or code = "PASSWORD_DOES_NOT_MEET_REQUIREMENTS" or code = "MISSING_PASSWORD"
        return "Choose a longer or less common password."
    else if code = "TOO_MANY_ATTEMPTS_TRY_LATER"
        return "Too many tries. Wait a few minutes, then try again."
    else if code = "USER_DISABLED"
        return "This account has been disabled."
    end if
    return "Something went wrong. Try again later."
end function

' Calls a backend function as the account; the answer as from SendRequest, its result under json.result
function CallFunction(name as string, data as object, idToken as string) as object
    return SendRequest(FunctionsUrl() + "/" + name, JsonHeaders(idToken), FormatJson({ "data": data }))
end function

' The document at a path such as "users/abc" as {status, doc}: status is "ok", "missing", "denied" or "error"
function GetDocument(path as string, idToken as string) as object
    answer = SendRequest(FirestoreUrl() + "/" + path, JsonHeaders(idToken), "")
    if answer.code = 200 and answer.json <> invalid
        if answer.json.fields = invalid then answer.json.fields = {}
        return { status: "ok", doc: answer.json }
    end if
    if answer.code = 404 then return { status: "missing" }
    if answer.code = 403 then return { status: "denied" }
    return { status: "error" }
end function

' Writes documents, all or none: "ok", "conflict" if a precondition no longer holds, "denied" or "error"
function CommitWrites(writes as object, idToken as string) as string
    answer = SendRequest(FirestoreUrl() + ":commit", JsonHeaders(idToken), FormatJson({ "writes": writes }))
    if answer.code = 200 then return "ok"
    if answer.code = 403 then return "denied"
    if answer.json <> invalid and answer.json.error <> invalid
        status = TextOr(answer.json.error.status, "")
        if status = "FAILED_PRECONDITION" or status = "ABORTED" or status = "ALREADY_EXISTS" then return "conflict"
    end if
    return "error"
end function

' A write of the fields named in only to playlists/{id}, whose updatedAt becomes the server's time. precondition says what
' the document must be now, {"exists": false} or {"updateTime": ...}.
function PlaylistWrite(id as string, fields as object, only as object, precondition as object) as object
    return {
        "update": { "name": DatabaseName() + "/documents/playlists/" + id, "fields": fields },
        "updateMask": { "fieldPaths": only },
        "updateTransforms": [{ "fieldPath": "updatedAt", "setToServerValue": "REQUEST_TIME" }],
        "currentDocument": precondition
    }
end function

' The documents a query finds below a document ("" for the whole database), each {name, fields}; invalid if it couldn't be asked
function QueryDocuments(parent as string, query as object, idToken as string) as object
    url = FirestoreUrl()
    if parent <> "" then url = url + "/" + parent
    answer = SendRequest(url + ":runQuery", JsonHeaders(idToken), FormatJson({ "structuredQuery": query }))
    if answer.code <> 200 or GetInterface(answer.json, "ifArray") = invalid then return invalid
    documents = []
    for each item in answer.json
        ' an answer without a document only says when the query ran
        if item.document <> invalid and item.document.fields <> invalid then documents.Push(item.document)
    end for
    return documents
end function

' A query for up to `limit` documents of a collection whose field compares with value by op, such as "EQUAL"
function FieldQuery(collection as string, field as string, op as string, value as object, limit as integer) as object
    return {
        "from": [{ "collectionId": collection }],
        "where": { "fieldFilter": { "field": { "fieldPath": field }, "op": op, "value": value } },
        "limit": limit
    }
end function

' The query for an account's playlists that aren't deleted
function PlaylistsQuery(uid as string) as object
    equals = function(field as string, value as object) as object
        return { "fieldFilter": { "field": { "fieldPath": field }, "op": "EQUAL", "value": value } }
    end function
    return {
        "from": [{ "collectionId": "playlists" }],
        "where": { "compositeFilter": { "op": "AND", "filters": [equals("ownerUid", { "stringValue": uid }), equals("deleted", { "booleanValue": false })] } },
        ' as many as the website reads
        "limit": 1000
    }
end function

' The last part of a document's name: its ID
function DocumentId(name as string) as string
    parts = name.Split("/")
    return parts[parts.Count() - 1]
end function

' A tab document's fields as the public API would answer them: {tabs: [the tab]}
function AsApiTab(doc as object) as object
    plain = { id: DocumentId(doc.name) }
    for each key in doc.fields
        value = doc.fields[key]
        if value.stringValue <> invalid
            plain[key] = value.stringValue
        else if value.integerValue <> invalid
            plain[key] = Val(value.integerValue, 10)
        else if value.doubleValue <> invalid
            plain[key] = value.doubleValue
        end if
    end for
    return { tabs: [plain] }
end function

' Tabs Lite Pro in the fields of entitlements/{uid}: {pro, until, onRoku}. until is a date like "2027-06-30", or "" if it has
' no end, and onRoku is whether it was ever bought with Roku Pay.
function ReadEntitlement(fields as object, now as string) as object
    result = { pro: false, until: "", onRoku: false }
    if fields.active = invalid or fields.expiresAt = invalid then return result
    expires = TextOr(fields.expiresAt.timestampValue, "")
    ' both are UTC in the same format, so they compare as text; the year 9999 is past what this language's dates hold
    result.pro = fields.active.booleanValue = true and expires > now
    if Left(expires, 4) <> "9999" then result.until = Left(expires, 10)
    if fields.sources <> invalid and fields.sources.mapValue <> invalid and fields.sources.mapValue.fields <> invalid
        result.onRoku = fields.sources.mapValue.fields.roku <> invalid
    end if
    return result
end function
