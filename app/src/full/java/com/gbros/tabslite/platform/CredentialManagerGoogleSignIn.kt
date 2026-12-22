package com.gbros.tabslite.platform

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.gbros.tabslite.R
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.UiHost
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * [GoogleSignIn] with Credential Manager's "Sign in with Google" button flow, which works whatever the user's sign-in
 * prompt settings (the Google ID option's bottom sheet doesn't) and offers to add an account if there's none
 */
class CredentialManagerGoogleSignIn(context: Context) : GoogleSignIn {
    /** The application context, for the client ID and clearing credentials */
    private val context = context.applicationContext

    override val isAvailable: Boolean get() = true

    override suspend fun requestIdToken(host: UiHost): GoogleSignIn.Result {
        // the web OAuth client ID, from app/src/firebase/res/values/firebase.xml
        val webClientId = context.getString(R.string.default_web_client_id)
        val request = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build()).build()

        val activity = host.activity
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type in ID_TOKEN_TYPES) {
                GoogleSignIn.Result.Token(GoogleIdTokenCredential.createFrom(credential.data).idToken)
            } else {
                GoogleSignIn.Result.UnexpectedCredential(credential.type)
            }
        } catch (_: GetCredentialCancellationException) {
            GoogleSignIn.Result.Cancelled
        } catch (_: NoCredentialException) {
            GoogleSignIn.Result.NoAccount
        }
    }

    override suspend fun clearCredentials() {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }

    private companion object {
        /** The credential types that hold a Google ID token: the library has one for the button flow too, though the docs only name the first */
        val ID_TOKEN_TYPES = setOf(GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL, GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL)
    }
}
