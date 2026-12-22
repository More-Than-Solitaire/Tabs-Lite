' Where accounts and purchases are. The public API's address is ApiUrl in Api.brs.

' The Firebase API key accounts sign in with, or "" to build an app without accounts. It isn't a secret: it says which
' project a request is for. The website's key only works on the website, so the Roku app needs its own (RELEASING.md, "Roku").
function FirebaseApiKey() as string
    return ""
end function

' Whether this build has accounts, and so Tabs Lite Pro
function HasAccounts() as boolean
    return FirebaseApiKey() <> ""
end function

' Firebase's sign-in service (Identity Toolkit)
function AuthUrl() as string
    return "https://identitytoolkit.googleapis.com/v1"
end function

' Where a refresh token is exchanged for an ID token
function TokenUrl() as string
    return "https://securetoken.googleapis.com/v1/token"
end function

' The database that Firestore document names start with
function DatabaseName() as string
    return "projects/tabslite/databases/(default)"
end function

' Firestore's REST API
function FirestoreUrl() as string
    return "https://firestore.googleapis.com/v1/" + DatabaseName() + "/documents"
end function

' The backend's callable functions
function FunctionsUrl() as string
    return "https://us-central1-tabslite.cloudfunctions.net"
end function

' The Roku Pay product identifier of the yearly Tabs Lite Pro subscription, also in the backend's ROKU_PLUS_PRODUCT_IDS
function ProProductCode() as string
    return "tabslite_pro_yearly"
end function
