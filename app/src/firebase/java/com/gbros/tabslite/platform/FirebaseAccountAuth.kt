package com.gbros.tabslite.platform

import android.content.Context
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountUser
import com.google.firebase.Firebase
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.ActionCodeSettings
import com.google.firebase.auth.FirebaseAuthActionCodeException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/**
 * [AccountAuth] on Firebase Auth. Firebase is only touched once a member is used.
 */
class FirebaseAccountAuth(context: Context) : AccountAuth {
    /** The app's package, which emailed sign-in links open */
    private val packageName = context.packageName
    /** Firebase Auth, first touched when a member is used */
    private val auth by lazy { Firebase.auth }

    override val currentUser: StateFlow<AccountUser?> by lazy {
        val user = MutableStateFlow(auth.currentUser?.toAccountUser())
        auth.addAuthStateListener { firebaseAuth -> user.value = firebaseAuth.currentUser?.toAccountUser() }
        user.asStateFlow()
    }

    override suspend fun signInWithGoogleIdToken(idToken: String) {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    override suspend fun signInWithCustomToken(token: String) {
        auth.signInWithCustomToken(token).await()
    }

    override suspend fun sendSignInLinkToEmail(email: String, continueUrl: String) {
        val settings = ActionCodeSettings.newBuilder()
            .setUrl(continueUrl)
            .setHandleCodeInApp(true)
            .setAndroidPackageName(packageName, true, null)
            .build()
        withEmailFailures { auth.sendSignInLinkToEmail(email, settings).await() }
    }

    override fun isSignInWithEmailLink(link: String): Boolean = auth.isSignInWithEmailLink(link)

    override suspend fun signInWithEmailLink(email: String, link: String) {
        withEmailFailures { auth.signInWithEmailLink(email, link).await() }
    }

    /** Runs [action], throwing [AccountAuth]'s own exceptions for the failures it has one for */
    private suspend fun withEmailFailures(action: suspend () -> Unit) {
        try {
            action()
        } catch (ex: FirebaseAuthActionCodeException) {
            throw AccountAuth.LinkUnusableException(ex.localizedMessage, ex)
        } catch (ex: FirebaseAuthInvalidCredentialsException) {
            throw if (ex.errorCode == "ERROR_INVALID_EMAIL") AccountAuth.InvalidEmailException(ex) else ex
        } catch (ex: FirebaseTooManyRequestsException) {
            throw AccountAuth.TooManyAttemptsException(ex)
        }
    }

    override fun signOut() = auth.signOut()

    /** This user as the shared code sees an account */
    private fun FirebaseUser.toAccountUser() = AccountUser(uid = uid, email = email, displayName = displayName)
}
