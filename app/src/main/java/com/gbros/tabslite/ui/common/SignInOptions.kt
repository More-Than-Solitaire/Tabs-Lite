package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.utilities.AppLinks

/** Sign in with Google (if [isGoogleSignInAvailable]), a passkey (if the device has them) or an emailed link */
@Composable
fun SignInOptions(
    isGoogleSignInAvailable: Boolean,
    arePasskeysAvailable: Boolean,
    /** Whether signing in is under way, which disables the buttons */
    isBusy: Boolean,
    /** The address a sign-in link was emailed to, or null */
    emailLinkSentTo: String?,
    onSignInWithGoogle: () -> Unit,
    onSignInWithPasskey: () -> Unit,
    onSendEmailLink: (email: String) -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }

    if (isGoogleSignInAvailable) {
        Button(modifier = Modifier.fillMaxWidth(), onClick = onSignInWithGoogle, enabled = !isBusy) {
            Text(text = stringResource(id = R.string.account_action_sign_in_google))
        }
    }
    if (arePasskeysAvailable) {
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onSignInWithPasskey, enabled = !isBusy) {
            Text(text = stringResource(id = R.string.account_action_sign_in_passkey))
        }
    }

    val canSubmit = !isBusy && isPlausibleEmail(email)
    val submit = rememberSubmitAndHideKeyboard { onSendEmailLink(email) }

    EmailForm(email = email, onEmailChange = { email = it }, canSubmit = canSubmit, onSubmit = submit) {
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = submit,
            enabled = canSubmit
        ) {
            Text(text = stringResource(id = R.string.account_action_send_email_link))
        }
    }
    SignInTerms()
    emailLinkSentTo?.let { sentTo ->
        InfoCard(text = stringResource(id = R.string.account_email_link_sent, sentTo))
    }
}

/** Says that signing in agrees to the terms, with a link to them */
@Composable
internal fun SignInTerms() = NoticeWithLink(
    text = stringResource(id = R.string.terms_agree_sign_in),
    linkText = stringResource(id = R.string.terms_of_use),
    url = AppLinks.TERMS_OF_USE,
)

/** Whether [email] could be an address (has an `@`), to enable its button */
internal fun isPlausibleEmail(email: String) = email.contains('@')

/**
 * The email field with its [submitButton] below it, which the keyboard's Send key also submits. While focused, both
 * are kept in view above the keyboard: on its own, the field only scrolls itself into view, leaving the button behind the keyboard.
 */
@Composable
internal fun EmailForm(
    email: String,
    onEmailChange: (String) -> Unit,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    submitButton: @Composable () -> Unit
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    var isFocused by remember { mutableStateOf(false) }
    // the keyboard's height changes as it animates in, shrinking the screen, so ask again each time
    val keyboardHeight = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(isFocused, keyboardHeight) {
        if (isFocused) bringIntoViewRequester.bringIntoView()
    }

    Column(
        modifier = Modifier.bringIntoViewRequester(bringIntoViewRequester),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        EmailField(
            email = email,
            onEmailChange = onEmailChange,
            canSubmit = canSubmit,
            onSubmit = onSubmit,
            modifier = Modifier.onFocusChanged { isFocused = it.isFocused }
        )
        submitButton()
    }
}

/** The email address field; the keyboard's Send key calls [onSubmit] when [canSubmit] */
@Composable
private fun EmailField(
    email: String,
    onEmailChange: (String) -> Unit,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentType = ContentType.EmailAddress },
        value = email,
        onValueChange = onEmailChange,
        label = { Text(text = stringResource(id = R.string.account_email_label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Send
        ),
        keyboardActions = KeyboardActions(onSend = { if (canSubmit) onSubmit() })
    )
}

/**
 * Wraps [submit] so it closes the keyboard first, and what the submission shows (the link sent
 * message, an error) isn't hidden behind it
 */
@Composable
internal fun rememberSubmitAndHideKeyboard(submit: () -> Unit): () -> Unit {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    return {
        keyboardController?.hide()
        focusManager.clearFocus()
        submit()
    }
}
