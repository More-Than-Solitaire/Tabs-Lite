package com.gbros.tabslite.platform

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.utilities.isTelevision

/**
 * [Passkeys] with Credential Manager. Android only gives this app those of tabslite.com if the site's assetlinks.json names
 * the key it's signed with (`get_login_creds`), and so does the backend.
 */
class CredentialManagerPasskeys(context: Context) : Passkeys {
    /** Android has passkeys from version 9; a TV signs in with a code */
    override val isAvailable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !context.isTelevision()

    override val deviceName: String
        get() = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "${Build.MANUFACTURER.replaceFirstChar(Char::uppercase)} ${Build.MODEL}"

    override suspend fun create(host: UiHost, optionsJson: String): Passkeys.Result {
        val activity = host.activity
        return try {
            val response = CredentialManager.create(activity).createCredential(activity, CreatePublicKeyCredentialRequest(optionsJson))
            Passkeys.Result.Answer((response as CreatePublicKeyCredentialResponse).registrationResponseJson)
        } catch (_: CreateCredentialCancellationException) {
            Passkeys.Result.Cancelled
        } catch (ex: CreateCredentialException) {
            when {
                ex is CreatePublicKeyCredentialDomException && ex.domError is InvalidStateError -> Passkeys.Result.AlreadyAdded
                // only asked once it failed, as a password manager may make passkeys without a screen lock
                !activity.getSystemService(KeyguardManager::class.java).isDeviceSecure -> Passkeys.Result.NoScreenLock
                else -> throw ex
            }
        }
    }

    override suspend fun get(host: UiHost, optionsJson: String): Passkeys.Result {
        val activity = host.activity
        val request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(optionsJson)))
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            Passkeys.Result.Answer((credential as PublicKeyCredential).authenticationResponseJson)
        } catch (_: GetCredentialCancellationException) {
            Passkeys.Result.Cancelled
        } catch (_: NoCredentialException) {
            Passkeys.Result.NoPasskey
        }
    }
}
