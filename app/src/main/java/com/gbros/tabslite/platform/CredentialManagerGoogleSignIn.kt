package com.gbros.tabslite.platform

import android.annotation.SuppressLint
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.UiHost
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * [GoogleSignIn] with Credential Manager's Google ID option
 */
class CredentialManagerGoogleSignIn(context: Context) : GoogleSignIn {
    private val context = context.applicationContext

    /**
     * Google sign-in needs an OAuth client in google-services.json, which generates the
     * `default_web_client_id` string
     */
    override val isAvailable: Boolean get() = webClientId() != null

    override suspend fun requestIdToken(host: UiHost): GoogleSignIn.Result {
        val webClientId = webClientId() ?: throw IllegalStateException("Google sign-in isn't set up in this build")
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()

        val activity = host.activity
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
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

    /**
     * The Google web client ID generated from google-services.json. Looked up by name so the app
     * still builds before an OAuth client has been added to the Firebase project.
     */
    @SuppressLint("DiscouragedApi")
    private fun webClientId(): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (id != 0) context.getString(id) else null
    }
}
