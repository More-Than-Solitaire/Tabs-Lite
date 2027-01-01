package com.gbros.tabslite.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountActions
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.SponsorshipRepository
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.data.shownEnd
import com.gbros.tabslite.ui.common.Message
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/** What the popup that asks the user to sign in shows */
data class SignInPromptUiState(
    /** Whether someone is signed in, which is all a feature of the free account needs */
    val isSignedIn: Boolean = false,
    /** Whether the signed in account has Pro now */
    val isPlus: Boolean = false,
    /** Whether it's still unknown if the account that just signed in has Pro */
    val isCheckingPro: Boolean = false,
    /** When the Pro someone sponsors for everyone ends, which signing in is enough to get; null if nobody does */
    val proSponsoredUntil: Instant? = null,
    /** Whether the build can sign in with Google */
    val isGoogleSignInAvailable: Boolean = false,
    /** Whether the device can sign in with a passkey */
    val arePasskeysAvailable: Boolean = false,
    /** The address a sign-in link was last emailed to from here, or null */
    val emailLinkSentTo: String? = null,
    /** Whether signing in, or sending a link, is under way */
    val isBusy: Boolean = false,
    /** Why the last try to sign in failed, or null */
    val error: Message? = null,
)

/** The popup over any screen that asks the user to sign in for what they just tapped, with the ways to do it right there */
class SignInPromptViewModel(
    /** Who is signed in, and the ways to */
    private val account: AccountRepository,
    /** What the user is signing in for, forgotten when they close the popup instead */
    private val actions: AccountActions,
    /** Who sponsors Pro for everyone */
    private val sponsorships: SponsorshipRepository,
    /** The time a sponsorship's end is checked against */
    private val clock: Clock = Clock.System,
) : ViewModel() {
    /** How signing in here goes: [SignInPromptUiState]'s fields of the same names */
    private data class Progress(val emailLinkSentTo: String? = null, val isBusy: Boolean = false, val error: Message? = null)

    /** How signing in here goes */
    private val progress = MutableStateFlow(Progress())

    /** What the popup shows */
    val state: StateFlow<SignInPromptUiState> = combine(
        combine(account.signedInUid, account.isPlus, account.isEntitlementLoaded, ::Triple),
        sponsorships.active,
        progress,
    ) { (uid, isPlus, isProKnown), sponsors, progress ->
        val now = clock.now()
        SignInPromptUiState(
            isSignedIn = uid != null,
            isPlus = isPlus,
            isCheckingPro = uid != null && !isProKnown,
            proSponsoredUntil = sponsors.filter { it.proUntil > now }.maxOfOrNull { it.shownEnd(now) },
            isGoogleSignInAvailable = account.isGoogleSignInAvailable,
            arePasskeysAvailable = account.arePasskeysAvailable,
            emailLinkSentTo = progress.emailLinkSentTo,
            isBusy = progress.isBusy,
            error = progress.error,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        SignInPromptUiState(
            isSignedIn = account.signedInUid.value != null,
            isPlus = account.isPlus.value,
            isCheckingPro = account.signedInUid.value != null && !account.isEntitlementLoaded.value,
            isGoogleSignInAvailable = account.isGoogleSignInAvailable,
            arePasskeysAvailable = account.arePasskeysAvailable,
        ),
    )

    init {
        viewModelScope.launch { sponsorships.refresh() }
    }

    /** The popup says that [feature] needs Pro */
    fun onProNeeded(feature: ProFeature) = account.onProPromptShown(feature)

    /** Signs in with Google */
    fun signInWithGoogle(host: UiHost) = runBusy { account.signInWithGoogle(host) }

    /** Signs in with a passkey the user picks */
    fun signInWithPasskey(host: UiHost) = runBusy { account.signInWithPasskey(host) }

    /** Signs in with the ID token and raw nonce from Sign in with Apple */
    fun signInWithApple(idToken: String, rawNonce: String) = runBusy { account.signInWithApple(idToken, rawNonce) }

    /** Apple's sheet closed without signing in, with its error [code], or null if the user cancelled */
    fun onAppleSignInFailed(code: String?) = runBusy { account.onAppleSignInFailed(code) }

    /** Emails a sign-in link to [email] */
    fun sendEmailLink(email: String) = runBusy {
        account.sendEmailSignInLink(email).also { error -> if (error == null) progress.update { it.copy(emailLinkSentTo = email.trim()) } }
    }

    /** The user closed the popup: what they were doing is dropped, unless they can still finish it with the link emailed to them */
    fun onDismiss() {
        if (progress.value.emailLinkSentTo == null) actions.cancel()
        progress.update { Progress(isBusy = it.isBusy) }
    }

    /** Runs [action], which returns what went wrong or null, unless another is under way */
    private fun runBusy(action: suspend () -> Message?) {
        if (progress.value.isBusy) return
        progress.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch {
            var error: Message? = null
            try {
                error = action()
            } finally {
                progress.update { it.copy(isBusy = false, error = error) }
            }
        }
    }
}
