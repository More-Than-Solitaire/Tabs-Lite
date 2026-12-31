package com.gbros.tabslite.ui.common

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.platform.ActivityUiHost
import com.gbros.tabslite.ui.account.SignInPromptUiState
import com.gbros.tabslite.ui.account.SignInPromptViewModel
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.KeepSystemBarsHidden
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.MarkPrivateWhileShown
import com.gbros.tabslite.utilities.findActivity

/** Makes the popup's ViewModel in place of the app's own repositories, for tests, which don't start the real Application; null in the app */
val LocalSignInPromptViewModel = staticCompositionLocalOf<(() -> SignInPromptViewModel)?> { null }

/** The ViewModel for signing in from the popup or sheet [key] */
@Composable
private fun signInPromptViewModel(key: String): SignInPromptViewModel {
    val context = LocalContext.current
    val make = LocalSignInPromptViewModel.current
    return viewModel(key = key) { make?.invoke() ?: context.appContainer.viewModels.signInPrompt() }
}

/** Says what was just tapped needs a free account ([text]) and signs in right there, then calls [onSignedIn] */
@Composable
fun SignInPrompt(
    @StringRes text: Int,
    /** Opens the account screen, which a TV signs in on */
    onNavigateToSignIn: () -> Unit,
    onDismiss: () -> Unit,
    onSignedIn: () -> Unit = {},
    /** What the user can do without an account instead, above the ways to sign in, so it shows without scrolling; null for nothing */
    alternative: SignInAlternative? = null,
) = AccountPrompt(text, needsPro = false, onOpenAccount = onNavigateToSignIn, onDismiss = onDismiss, onReady = onSignedIn, alternative = alternative)

/** A button of [SignInPrompt] that goes on without an account; [onClick] closes the popup */
class SignInAlternative(@StringRes val label: Int, val onClick: () -> Unit)

/** What [ProNeededPrompt] says about this feature; null for one that's never locked behind the popup */
@StringRes
internal fun ProFeature.proNeededText(): Int? = when (this) {
    ProFeature.SharePlaylist -> R.string.message_playlist_share_pro_needed
    ProFeature.ChordInstrument -> R.string.message_instrument_pro_needed
    ProFeature.ChordTuning, ProFeature.TunerTuning -> R.string.message_tuning_pro_needed
    ProFeature.Simplify -> R.string.simplify_plus_needed
    ProFeature.CustomTuning -> R.string.message_custom_tuning_pro_needed
    ProFeature.ReferencePitch -> R.string.message_reference_pitch_pro_needed
    ProFeature.Immersive -> R.string.message_immersive_pro_needed
    ProFeature.ButtonOpacity -> R.string.message_button_opacity_pro_needed
    ProFeature.PageTurner -> R.string.message_page_turner_pro_needed
    // these say so where they are, or are never offered without Pro
    ProFeature.Invite, ProFeature.Sync, ProFeature.Cast, ProFeature.PrioritySupport -> null
}

/**
 * Says what was just tapped needs Pro ([feature]), signs in right there if nobody is, and offers Pro if the account doesn't
 * have it. Calls [onUnlocked] if the account they signed in to does; it never buys anything by itself.
 */
@Composable
fun ProNeededPrompt(
    feature: ProFeature,
    /** Opens the account screen, to get Pro */
    onGetPro: () -> Unit,
    onDismiss: () -> Unit,
    onUnlocked: () -> Unit = {},
) {
    val text = feature.proNeededText() ?: return
    AccountPrompt(text, needsPro = true, onOpenAccount = onGetPro, onDismiss = onDismiss, onReady = onUnlocked, feature = feature)
}

/** [SignInPrompt] or, if it [needsPro], [ProNeededPrompt]; closes and calls [onReady] once the account has what's needed */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountPrompt(@StringRes text: Int, needsPro: Boolean, onOpenAccount: () -> Unit, onDismiss: () -> Unit, onReady: () -> Unit, alternative: SignInAlternative? = null, feature: ProFeature? = null) {
    val context = LocalContext.current
    val viewModel = signInPromptViewModel("sign-in-prompt")
    // turning the screen isn't running into it again
    var counted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!counted && feature != null) viewModel.onProNeeded(feature)
        counted = true
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    val wasSignedIn = remember { state.isSignedIn }
    // not while it's still busy: closing would cancel the end of signing in
    val isReady = state.isSignedIn && !state.isBusy && (!needsPro || state.isPlus)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnReady by rememberUpdatedState(onReady)
    LaunchedEffect(isReady) {
        if (!isReady) return@LaunchedEffect
        // the emailed link shows its own message
        if (!wasSignedIn && state.emailLinkSentTo == null) {
            Toast.makeText(context.applicationContext, R.string.account_email_sign_in_succeeded, Toast.LENGTH_SHORT).show()
        }
        viewModel.onDismiss()
        currentOnDismiss()
        currentOnReady()
    }

    val dismiss = { viewModel.onDismiss(); onDismiss() }
    // what they were doing is still done if they sign in there
    val openAccount = { onDismiss(); onOpenAccount() }
    if (LocalIsTv.current) {
        // typing on a TV is slow, so the account screen shows a code to approve on a phone
        AlertDialog(
            title = { Text(stringResource(if (needsPro) R.string.plus_title else R.string.account_free_title)) },
            text = { Text(stringResource(text)) },
            onDismissRequest = dismiss,
            confirmButton = { TextButton(onClick = openAccount) { Text(stringResource(if (needsPro) R.string.plus_action_get else R.string.action_sign_in)) } },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.generic_action_cancel)) } },
        )
        return
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        KeepSystemBarsHidden()
        // its email field isn't sent in error reports' screenshots
        MarkPrivateWhileShown()
        AccountPromptContent(
            state = state,
            text = stringResource(text),
            needsPro = needsPro,
            onSignInWithGoogle = { context.findActivity()?.let { viewModel.signInWithGoogle(ActivityUiHost(it)) } },
            onSignInWithPasskey = { context.findActivity()?.let { viewModel.signInWithPasskey(ActivityUiHost(it)) } },
            onSendEmailLink = viewModel::sendEmailLink,
            onGetPro = openAccount,
            alternative = alternative,
        )
    }
}

/** What the popup says, then the ways to sign in, or once signed in a button to get Pro */
@Composable
private fun AccountPromptContent(
    state: SignInPromptUiState,
    text: String,
    needsPro: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSignInWithPasskey: () -> Unit,
    onSendEmailLink: (email: String) -> Unit,
    onGetPro: () -> Unit,
    alternative: SignInAlternative? = null,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Text(
            text = stringResource(if (needsPro) R.string.plus_title else R.string.account_free_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(text)
        when {
            !state.isSignedIn -> {
                if (needsPro) {
                    val sponsoredUntil = state.proSponsoredUntil
                    // someone may be paying for everyone's Pro, so signing in is all it takes
                    Text(if (sponsoredUntil == null) stringResource(R.string.pro_prompt_sign_in_first) else stringResource(R.string.sponsor_sign_in_to_get, sponsoredUntil.formatLongDate()))
                }
                if (alternative != null) {
                    OutlinedButton(onClick = alternative.onClick, enabled = !state.isBusy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(alternative.label)) }
                }
                WaysToSignIn(state, onSignInWithGoogle, onSignInWithPasskey, onSendEmailLink)
            }
            state.isBusy || state.isCheckingPro -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            needsPro && !state.isPlus -> Button(onClick = onGetPro, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.plus_action_get)) }
        }
    }
}

/** The buttons that sign in, with why the last try failed over them and its progress under them; emitted into the column it's called from */
@Composable
private fun WaysToSignIn(state: SignInPromptUiState, onSignInWithGoogle: () -> Unit, onSignInWithPasskey: () -> Unit, onSendEmailLink: (email: String) -> Unit) {
    state.error?.let { ErrorCard(stringResource(it.stringRes())) }
    SignInOptions(
        isGoogleSignInAvailable = state.isGoogleSignInAvailable,
        arePasskeysAvailable = state.arePasskeysAvailable,
        isBusy = state.isBusy,
        emailLinkSentTo = state.emailLinkSentTo,
        onSignInWithGoogle = onSignInWithGoogle,
        onSignInWithPasskey = onSignInWithPasskey,
        onSendEmailLink = onSendEmailLink,
    )
    if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
}

/** The ways to sign in for a sheet that needs an account for something of its own, emitted into its column; not for a TV */
@Composable
internal fun SignInHere() {
    val context = LocalContext.current
    val viewModel = signInPromptViewModel("sign-in-here")
    val state by viewModel.state.collectAsStateWithLifecycle()
    MarkPrivateWhileShown()
    WaysToSignIn(
        state = state,
        onSignInWithGoogle = { context.findActivity()?.let { viewModel.signInWithGoogle(ActivityUiHost(it)) } },
        onSignInWithPasskey = { context.findActivity()?.let { viewModel.signInWithPasskey(ActivityUiHost(it)) } },
        onSendEmailLink = viewModel::sendEmailLink,
    )
}

/** Preview of the popup for rating a tab, signed out */
@Composable @Preview(showBackground = true)
private fun SignInPromptPreview() {
    AppTheme {
        AccountPromptContent(SignInPromptUiState(isGoogleSignInAvailable = true, arePasskeysAvailable = true), stringResource(R.string.sign_in_prompt_rate), needsPro = false, {}, {}, {}, {})
    }
}

/** Preview of the popup for a Pro feature, signed out */
@Composable @Preview(showBackground = true)
private fun ProNeededPromptSignedOutPreview() {
    AppTheme {
        AccountPromptContent(SignInPromptUiState(isGoogleSignInAvailable = true), stringResource(R.string.message_tuning_pro_needed), needsPro = true, {}, {}, {}, {})
    }
}

/** Preview of the popup for a Pro feature, signed in to a free account */
@Composable @Preview(showBackground = true)
private fun ProNeededPromptSignedInPreview() {
    AppTheme {
        AccountPromptContent(SignInPromptUiState(isSignedIn = true), stringResource(R.string.message_tuning_pro_needed), needsPro = true, {}, {}, {}, {})
    }
}
