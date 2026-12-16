package com.gbros.tabslite.ui.account

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.platform.ActivityUiHost
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.findActivity
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.openWebPage
import com.gbros.tabslite.utilities.tryOpenUri
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.supportEmailUri
import java.text.DateFormat
import java.util.Date
import kotlin.time.Clock
import kotlinx.serialization.Serializable

/**
 * The Tabs Lite Pro account screen
 */
@Serializable
data object AccountRoute

/**
 * The website's account page, where Pro can be bought with the same account
 */
private const val WEB_ACCOUNT_URL = "https://tabslite.com/account"

/**
 * Screens shorter than this (Material's compact height, a phone in landscape) hide the top bar while
 * the keyboard is open
 */
private const val SHORT_SCREEN_HEIGHT_DP = 480

fun NavController.navigateToAccount() {
    navigate(AccountRoute)
}

fun NavGraphBuilder.accountScreen(onNavigateBack: () -> Unit) {
    composable<AccountRoute> {
        val account = LocalContext.current.appContainer.account
        val viewModel = viewModel { AccountViewModel(account) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val context = LocalContext.current
        AccountScreen(
            state = state,
            // typing on a TV is slow, so it shows a code to approve on a phone instead
            tvSignIn = if (LocalIsTv.current) {
                {
                    // only collected here, as it asks the backend for as long as it is
                    val tvSignIn by viewModel.tvSignIn.collectAsStateWithLifecycle()
                    TvSignInCard(state = tvSignIn, onNewCode = viewModel::onNewTvCode)
                }
            } else null,
            isGoogleSignInAvailable = account.isGoogleSignInAvailable,
            onNavigateBack = onNavigateBack,
            onSubscribe = { context.findActivity()?.let { viewModel.subscribe(ActivityUiHost(it)) } },
            onSignInWithGoogle = { context.findActivity()?.let { viewModel.signInWithGoogle(ActivityUiHost(it)) } },
            onSendEmailLink = { email -> viewModel.sendEmailLink(email) },
            onFinishEmailSignIn = viewModel::finishEmailSignIn,
            onRetryLink = viewModel::retryLink,
            onSignOut = { viewModel.signOut() },
            onDeleteAccount = { viewModel.deleteAccount() },
            onDismissError = viewModel::dismissError
        )
    }
}

/**
 * Tabs Lite Pro: buying it, signing in, and managing the account
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountScreen(
    state: AccountUiState,
    isGoogleSignInAvailable: Boolean,
    onNavigateBack: () -> Unit,
    onSubscribe: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSendEmailLink: (email: String) -> Unit,
    onFinishEmailSignIn: (email: String) -> Unit,
    onRetryLink: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onDismissError: () -> Unit,
    /** On a TV, what it shows to sign in, in place of the other ways to */
    tvSignIn: (@Composable () -> Unit)? = null,
) {
    val isBusy = state.isBusy

    // on a short screen (a phone in landscape) the keyboard leaves room for the email field or the
    // top bar, not both with the button: hide the bar while typing. Back closes the keyboard first.
    val isShortScreen = LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_HEIGHT_DP
    val showTopBar = !(isShortScreen && WindowInsets.isImeVisible)

    // the app is edge to edge: shrink the screen above the keyboard, so the email field and its button
    // stay visible, and keep the content clear of the navigation bar
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        if (showTopBar) {
            TopAppBar(
                title = { Text(text = stringResource(id = R.string.plus_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(id = R.string.generic_action_back))
                    }
                }
            )
        } else {
            Spacer(modifier = Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
        }
        if (isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                // in the middle of a tablet's screen, still scrolling with a drag anywhere across it
                .readableWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.errorMessage?.let { message ->
                ErrorCard(text = stringResource(id = R.string.account_error, message))
                TextButton(onClick = onDismissError) { Text(stringResource(id = R.string.generic_action_dismiss)) }
            }

            if (state.isSignedIn) {
                SignedInContent(
                    state = state,
                    isBusy = isBusy,
                    onSubscribe = onSubscribe,
                    onRetryLink = onRetryLink,
                    onSignOut = onSignOut,
                    onDeleteAccount = onDeleteAccount
                )
            } else if (tvSignIn != null) {
                tvSignIn()
                PlusBenefits()
            } else {
                SignedOutContent(
                    state = state,
                    isBusy = isBusy,
                    isGoogleSignInAvailable = isGoogleSignInAvailable,
                    onSignInWithGoogle = onSignInWithGoogle,
                    onSendEmailLink = onSendEmailLink,
                    onFinishEmailSignIn = onFinishEmailSignIn
                )
            }
        }
    }
}

@Composable
private fun PlusBenefits() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = stringResource(id = R.string.plus_intro), style = MaterialTheme.typography.titleMedium)
            listOf(
                R.string.plus_benefit_sync,
                R.string.plus_benefit_share,
                R.string.plus_benefit_cast,
                R.string.plus_benefit_pedal,
                R.string.plus_benefit_tuner,
                R.string.plus_benefit_chord_tunings,
                R.string.plus_benefit_simplify,
                R.string.plus_benefit_support
            ).forEach { benefit ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(text = stringResource(id = benefit))
                }
            }
        }
    }
}

@Composable
private fun SubscribeButton(price: String?, purchaseFailed: Boolean, onSubscribe: () -> Unit, enabled: Boolean) {
    if (price != null) {
        Button(modifier = Modifier.fillMaxWidth(), onClick = onSubscribe, enabled = enabled) {
            Text(text = stringResource(id = R.string.plus_action_subscribe, price))
        }
        if (purchaseFailed) {
            BuyOnWebsite(message = stringResource(id = R.string.plus_purchase_failed_web))
        }
    } else {
        BuyOnWebsite(message = stringResource(id = R.string.plus_purchase_unavailable))
    }
}

/**
 * Points to buying Pro on tabslite.com, for when it can't be bought through Google Play on this
 * device. A subscription bought there applies here once the user is signed in to the same account.
 */
@Composable
private fun BuyOnWebsite(message: String) {
    val context = LocalContext.current
    InfoCard(text = message)
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { context.openWebPage(WEB_ACCOUNT_URL) }) {
        Text(text = stringResource(id = R.string.plus_action_buy_on_web))
    }
}

/**
 * Shown when a sign-in link opened the app on a device that didn't request it: Firebase needs the
 * address the link was sent to before it will sign in
 */
@Composable
private fun FinishEmailSignIn(isBusy: Boolean, onFinishEmailSignIn: (email: String) -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }

    val canSubmit = !isBusy && isPlausibleEmail(email)
    val submit = rememberSubmitAndHideKeyboard { onFinishEmailSignIn(email) }

    InfoCard(text = stringResource(id = R.string.account_email_link_confirm_prompt))
    EmailForm(email = email, onEmailChange = { email = it }, canSubmit = canSubmit, onSubmit = submit) {
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = submit,
            enabled = canSubmit
        ) {
            Text(text = stringResource(id = R.string.account_action_finish_sign_in))
        }
    }
}

@Composable
private fun SignedOutContent(
    state: AccountUiState,
    isBusy: Boolean,
    isGoogleSignInAvailable: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSendEmailLink: (email: String) -> Unit,
    onFinishEmailSignIn: (email: String) -> Unit
) {

    if (state.needsEmailToFinishSignIn) {
        FinishEmailSignIn(isBusy, onFinishEmailSignIn)
        return
    }

    PlusBenefits()

    // accounts are free; subscribing happens after signing in so the purchase belongs to the account
    InfoCard(
        text = stringResource(id = if (state.hasUnlinkedPurchase) R.string.plus_finish_setup else R.string.account_sign_in_prompt)
    )
    SignInOptions(state, isBusy, isGoogleSignInAvailable, onSignInWithGoogle, onSendEmailLink)
}

@Composable
private fun SignInOptions(
    state: AccountUiState,
    isBusy: Boolean,
    isGoogleSignInAvailable: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSendEmailLink: (email: String) -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }

    if (isGoogleSignInAvailable) {
        Button(modifier = Modifier.fillMaxWidth(), onClick = onSignInWithGoogle, enabled = !isBusy) {
            Text(text = stringResource(id = R.string.account_action_sign_in_google))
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
    state.emailLinkSentTo?.let { sentTo ->
        InfoCard(text = stringResource(id = R.string.account_email_link_sent, sentTo))
    }
}

private fun isPlausibleEmail(email: String) = email.contains('@')

/**
 * The email address field with its [submitButton] below it. The keyboard's Send key submits it too.
 *
 * While the field is focused, the field and the button are kept in view together, above the
 * keyboard: on its own, the text field only scrolls itself into view, leaving the button behind
 * the keyboard.
 */
@Composable
private fun EmailForm(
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
private fun rememberSubmitAndHideKeyboard(submit: () -> Unit): () -> Unit {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    return {
        keyboardController?.hide()
        focusManager.clearFocus()
        submit()
    }
}

@Composable
private fun SignedInContent(
    state: AccountUiState,
    isBusy: Boolean,
    onSubscribe: () -> Unit,
    onRetryLink: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val email = state.signedInEmail
    val isPlus = state.isPlus
    val expiresAt = state.plusExpiresAt
    val hasNoEndDate = state.plusHasNoEndDate
    val hasPlaySubscription = state.hasPlaySubscription
    val price = state.plusPrice
    val hasUnlinkedPurchase = state.hasUnlinkedPurchase
    val linkState = state.linkState
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    Text(text = stringResource(id = R.string.account_signed_in_as, email ?: ""), style = MaterialTheme.typography.titleMedium)

    if (isPlus) {
        if (hasNoEndDate) {
            InfoCard(text = stringResource(id = R.string.account_plus_active_no_end_date))
        } else {
            val formattedDate = expiresAt?.let { DateFormat.getDateInstance(DateFormat.LONG).format(Date(it.toEpochMilliseconds())) } ?: ""
            InfoCard(text = stringResource(id = R.string.account_plus_active, formattedDate))
        }
    } else if (hasUnlinkedPurchase) {
        when (linkState) {
            is AccountRepository.LinkState.BelongsToAnotherAccount -> ErrorCard(text = stringResource(id = R.string.account_link_other_account))
            is AccountRepository.LinkState.Failed -> {
                ErrorCard(text = stringResource(id = R.string.account_link_failed))
                Button(modifier = Modifier.fillMaxWidth(), onClick = onRetryLink) {
                    Text(text = stringResource(id = R.string.account_action_retry))
                }
            }
            else -> {
                Text(text = stringResource(id = R.string.account_linking))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    } else {
        InfoCard(text = stringResource(id = R.string.account_plus_inactive))
        PlusBenefits()
        SubscribeButton(price = price, purchaseFailed = state.purchaseFailed, onSubscribe = onSubscribe, enabled = !isBusy)
    }

    if (isPlus) {
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { uriHandler.tryOpenUri(proSupportEmailUri(context)) }
        ) {
            Text(text = stringResource(id = R.string.account_action_contact_support))
        }
    }

    // a manual grant has nothing for Play to manage
    if (hasPlaySubscription || hasUnlinkedPurchase) {
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                uriHandler.tryOpenUri("https://play.google.com/store/account/subscriptions?sku=${AccountRepository.PLUS_PRODUCT_ID}&package=${context.packageName}")
            }
        ) {
            Text(text = stringResource(id = R.string.account_action_manage_subscription))
        }
    }

    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onSignOut, enabled = !isBusy) {
        Text(text = stringResource(id = R.string.account_action_sign_out))
    }

    TextButton(modifier = Modifier.fillMaxWidth(), onClick = { showDeleteConfirmation = true }, enabled = !isBusy) {
        Text(text = stringResource(id = R.string.account_action_delete), color = MaterialTheme.colorScheme.error)
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text(text = stringResource(id = R.string.account_delete_confirm_title)) },
            text = { Text(text = stringResource(id = R.string.account_delete_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirmation = false
                    onDeleteAccount()
                }) {
                    Text(text = stringResource(id = R.string.generic_action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) {
                    Text(text = stringResource(id = R.string.generic_action_close))
                }
            }
        )
    }
}

/**
 * A mailto link to priority support, tagged so Pro requests can be answered first. Includes a
 * short account reference instead of the full account ID.
 */
private fun proSupportEmailUri(context: Context): String =
    supportEmailUri(context, subject = "[Pro] Tabs Lite support", accountReference = context.appContainer.account.currentUser.value?.uid?.take(8) ?: "")

@Composable @Preview
private fun AccountScreenSignedOutPreview() {
    AppTheme {
        AccountScreen(
            state = accountStateForPreview(signedIn = false),
            isGoogleSignInAvailable = true,
            onNavigateBack = {}, onSubscribe = {}, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
            onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {}
        )
    }
}

@Composable @Preview
private fun AccountScreenSignedInPreview() {
    AppTheme {
        AccountScreen(
            state = accountStateForPreview(signedIn = true),
            isGoogleSignInAvailable = true,
            onNavigateBack = {}, onSubscribe = {}, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
            onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {}
        )
    }
}

@Composable @Preview
private fun AccountScreenPurchaseUnavailablePreview() {
    AppTheme {
        AccountScreen(
            state = accountStateForPreview(signedIn = true).copy(isPlus = false, hasPlaySubscription = false, plusPrice = null),
            isGoogleSignInAvailable = false,
            onNavigateBack = {}, onSubscribe = {}, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
            onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {}
        )
    }
}

private fun accountStateForPreview(signedIn: Boolean) = AccountUiState(
    signedInEmail = if (signedIn) "player@example.com" else null,
    isSignedIn = signedIn,
    isPlus = signedIn,
    plusExpiresAt = Clock.System.now(),
    hasPlaySubscription = signedIn,
    plusPrice = "$7.00",
)
