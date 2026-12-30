package com.gbros.tabslite.ui.account

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.onFocusChanged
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
import com.gbros.tabslite.ui.common.opaqueScreen
import androidx.navigation.toRoute
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.common.BackButton
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.platform.ActivityUiHost
import com.gbros.tabslite.ui.common.stringRes
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.findActivity
import com.gbros.tabslite.utilities.LocalIsTv
import com.gbros.tabslite.utilities.openWebPage
import com.gbros.tabslite.utilities.tryOpenUri
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.FeedbackSheet
import com.gbros.tabslite.ui.common.PlusBenefitList
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.NoticeWithLink
import com.gbros.tabslite.ui.common.SUPPORT_EMAIL
import com.gbros.tabslite.ui.common.SizeClass
import com.gbros.tabslite.ui.common.UserMessageSnackbarHost
import com.gbros.tabslite.ui.common.currentWindowSize
import com.gbros.tabslite.ui.common.formatLongDate
import com.gbros.tabslite.ui.common.sponsorNames
import com.gbros.tabslite.ui.common.supportEmailUri
import com.gbros.tabslite.utilities.AppLinks
import com.gbros.tabslite.utilities.Screenshot
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** The Tabs Lite Pro account screen */
@Serializable
data class AccountRoute(
    /** Whether the screen closes once the user has signed in, going back to what they needed an account for */
    val closeOnSignIn: Boolean = false,
)

/** Opens the account screen */
fun NavController.navigateToAccount() {
    navigate(AccountRoute())
}

/** Opens the account screen to sign in, which then closes by itself */
fun NavController.navigateToSignIn() {
    navigate(AccountRoute(closeOnSignIn = true))
}

/** Registers the account screen; [onSignedIn] closes one opened with [navigateToSignIn] */
fun NavGraphBuilder.accountScreen(onNavigateBack: () -> Unit, onSignedIn: () -> Unit, onNavigateToSponsor: () -> Unit) {
    opaqueScreen<AccountRoute> { navBackStackEntry ->
        val closeOnSignIn = navBackStackEntry.toRoute<AccountRoute>().closeOnSignIn
        val context = LocalContext.current
        val app = context.appContainer
        val account = app.account
        val viewModel = viewModel { AccountViewModel(account, app.sponsorships, app.feedback) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val signedInUid by account.signedInUid.collectAsStateWithLifecycle()
        // a TV stays on the account, as it always has
        if (closeOnSignIn && !LocalIsTv.current) CloseWhenSignedIn(state, onSignedIn)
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
            onSubscribe = { plan -> context.findActivity()?.let { viewModel.subscribe(ActivityUiHost(it), plan) } },
            onSignInWithGoogle = { context.findActivity()?.let { viewModel.signInWithGoogle(ActivityUiHost(it)) } },
            onSignInWithPasskey = { context.findActivity()?.let { viewModel.signInWithPasskey(ActivityUiHost(it)) } },
            onAddPasskey = { context.findActivity()?.let { viewModel.addPasskey(ActivityUiHost(it)) } },
            onRemovePasskey = viewModel::removePasskey,
            onSendEmailLink = { email -> viewModel.sendEmailLink(email) },
            onFinishEmailSignIn = viewModel::finishEmailSignIn,
            onRetryLink = viewModel::retryLink,
            onSignOut = { viewModel.signOut() },
            onDeleteAccount = { viewModel.deleteAccount() },
            onDismissError = viewModel::dismissError,
            // typing a name on a TV is slow, and what's bought on a phone counts there too
            onSponsor = if (LocalIsTv.current) null else onNavigateToSponsor,
            accountReference = signedInUid?.take(8),
            onSendFeedback = viewModel::sendFeedback,
            onUserMessageShown = viewModel::onUserMessageShown,
        )
    }
}

/** Calls [onSignedIn] once someone is signed in, with a message saying so unless the emailed link they used shows its own */
@Composable
internal fun CloseWhenSignedIn(state: AccountUiState, onSignedIn: () -> Unit) {
    val context = LocalContext.current
    // not while it's still busy: leaving the screen would cancel the end of signing in
    val isDone = state.isSignedIn && !state.isBusy
    LaunchedEffect(isDone) {
        if (!isDone) return@LaunchedEffect
        if (state.signedInHere) Toast.makeText(context.applicationContext, R.string.account_email_sign_in_succeeded, Toast.LENGTH_SHORT).show()
        onSignedIn()
    }
}

/** Tabs Lite Pro: buying it, signing in, and managing the account */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountScreen(
    state: AccountUiState,
    isGoogleSignInAvailable: Boolean,
    onNavigateBack: () -> Unit,
    onSubscribe: (ProPlan) -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSendEmailLink: (email: String) -> Unit,
    onFinishEmailSignIn: (email: String) -> Unit,
    onRetryLink: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onDismissError: () -> Unit,
    /** The passkey actions, only used if [AccountUiState.arePasskeysAvailable] */
    onSignInWithPasskey: () -> Unit = {},
    onAddPasskey: () -> Unit = {},
    onRemovePasskey: (id: String) -> Unit = {},
    /** On a TV, what it shows to sign in, in place of the other ways to */
    tvSignIn: (@Composable () -> Unit)? = null,
    /** Opens sponsoring Pro for everyone; null where it isn't offered */
    onSponsor: (() -> Unit)? = null,
    /** A short reference to the account for emails to support, never the full ID; null leaves it out */
    accountReference: String? = null,
    /** Sends what the user wrote to priority support; the screenshot is always null, as this screen shows their email address */
    onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit = { _, _, _ -> },
    /** Called once [AccountUiState.userMessage] has been shown */
    onUserMessageShown: () -> Unit = {},
) {
    // on a short window (a phone in landscape) the keyboard leaves room for the email field or the
    // top bar, not both with the button: hide the bar while typing. Back closes the keyboard first.
    val isShortScreen = currentWindowSize().heightClass == SizeClass.Compact
    val showTopBar = !(isShortScreen && WindowInsets.isImeVisible)

    // the app is edge to edge: shrink the screen above the keyboard, so the email field and its button
    // stay visible, and keep the content clear of the navigation bar
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        if (showTopBar) {
            TopAppBar(
                title = { Text(text = stringResource(id = R.string.account_title)) },
                navigationIcon = { BackButton(onClick = onNavigateBack) }
            )
        } else {
            Spacer(modifier = Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
        }
        if (state.isBusy) {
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
            state.error?.let { error ->
                ErrorCard(text = stringResource(error.stringRes()))
                TextButton(onClick = onDismissError) { Text(stringResource(id = R.string.generic_action_dismiss)) }
            }

            if (state.isSignedIn) {
                SignedInContent(
                    state = state,
                    onSubscribe = onSubscribe,
                    onRetryLink = onRetryLink,
                    onSignOut = onSignOut,
                    onDeleteAccount = onDeleteAccount,
                    onSponsor = onSponsor,
                    onAddPasskey = onAddPasskey,
                    onRemovePasskey = onRemovePasskey,
                    accountReference = accountReference,
                    onSendFeedback = onSendFeedback,
                )
            } else if (tvSignIn != null) {
                tvSignIn()
                PlusBenefits()
            } else {
                SignedOutContent(
                    state = state,
                    isGoogleSignInAvailable = isGoogleSignInAvailable,
                    onSignInWithGoogle = onSignInWithGoogle,
                    onSignInWithPasskey = onSignInWithPasskey,
                    onSendEmailLink = onSendEmailLink,
                    onFinishEmailSignIn = onFinishEmailSignIn
                )
            }
        }
    }

    UserMessageSnackbarHost(message = state.userMessage, onMessageShown = onUserMessageShown)
}

/** Says that Pro is sponsored until [until], for everyone or [isForAccount], and by whom, if there are names to show */
@Composable
private fun SponsoredCard(sponsors: List<String>, until: Instant, isForAccount: Boolean) = InfoCard(
    text = if (sponsors.isEmpty()) {
        stringResource(id = if (isForAccount) R.string.sponsor_active_account else R.string.sponsor_active, until.formatLongDate())
    } else {
        stringResource(id = if (isForAccount) R.string.sponsor_active_account_by else R.string.sponsor_active_by, sponsorNames(sponsors), until.formatLongDate())
    }
)

/** A card listing what Tabs Lite Pro adds */
@Composable
private fun PlusBenefits() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = stringResource(id = R.string.plus_intro), style = MaterialTheme.typography.titleMedium)
            PlusBenefitList()
        }
    }
}

/** The buttons to subscribe for [price] a year or [monthlyPrice] a month, or why there are none: a link to buy on the website if [offersWebPurchase], otherwise to try later */
@Composable
private fun SubscribeButtons(price: String?, monthlyPrice: String?, offersWebPurchase: Boolean, purchaseFailed: Boolean, onSubscribe: (ProPlan) -> Unit, enabled: Boolean) {
    if (price != null || monthlyPrice != null) {
        if (price != null) {
            Button(modifier = Modifier.fillMaxWidth(), onClick = { onSubscribe(ProPlan.Yearly) }, enabled = enabled) {
                Text(text = stringResource(id = R.string.plus_action_subscribe, price))
            }
        }
        if (monthlyPrice != null) {
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { onSubscribe(ProPlan.Monthly) }, enabled = enabled) {
                Text(text = stringResource(id = R.string.plus_action_subscribe_monthly, monthlyPrice))
            }
        }
        if (purchaseFailed) {
            InfoCard(text = stringResource(id = R.string.plus_purchase_failed))
        }
    } else if (offersWebPurchase) {
        BuyOnWebsite(message = stringResource(id = R.string.plus_purchase_unavailable))
    } else {
        InfoCard(text = stringResource(id = R.string.plus_purchase_try_later))
    }
}

/**
 * Points to buying Pro on tabslite.com, for a device without Google Play (which doesn't allow the
 * link where it's installed). A subscription bought there applies here once the user is signed in to the same account.
 */
@Composable
private fun BuyOnWebsite(message: String) {
    val context = LocalContext.current
    InfoCard(text = message)
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { context.openWebPage(AppLinks.WEB_ACCOUNT) }) {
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
    SignInTerms()
}

/** The signed-out content: Pro's benefits and the ways to sign in, or the email field that finishes an email link sign-in */
@Composable
private fun SignedOutContent(
    state: AccountUiState,
    isGoogleSignInAvailable: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSignInWithPasskey: () -> Unit,
    onSendEmailLink: (email: String) -> Unit,
    onFinishEmailSignIn: (email: String) -> Unit
) {

    if (state.needsEmailToFinishSignIn) {
        FinishEmailSignIn(state.isBusy, onFinishEmailSignIn)
        return
    }

    // first, as most come here for something a free account does (rating a tab, say)
    if (state.hasUnlinkedPurchase) {
        InfoCard(text = stringResource(id = R.string.plus_finish_setup))
    } else {
        Text(text = stringResource(id = R.string.account_free_title), style = MaterialTheme.typography.titleLarge)
        Text(text = stringResource(id = R.string.account_free_prompt))
    }
    SignInOptions(state, isGoogleSignInAvailable, onSignInWithGoogle, onSignInWithPasskey, onSendEmailLink)

    state.proSponsoredUntil?.let { until ->
        InfoCard(text = stringResource(id = R.string.sponsor_sign_in_to_get, until.formatLongDate()))
    }

    // subscribing happens after signing in, so the purchase belongs to the account
    Text(text = stringResource(id = R.string.plus_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
    PlusBenefits()
}

/** Sign in with Google (if [isGoogleSignInAvailable]), a passkey (if the device has them) or an emailed link */
@Composable
private fun SignInOptions(
    state: AccountUiState,
    isGoogleSignInAvailable: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSignInWithPasskey: () -> Unit,
    onSendEmailLink: (email: String) -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }

    if (isGoogleSignInAvailable) {
        Button(modifier = Modifier.fillMaxWidth(), onClick = onSignInWithGoogle, enabled = !state.isBusy) {
            Text(text = stringResource(id = R.string.account_action_sign_in_google))
        }
    }
    if (state.arePasskeysAvailable) {
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onSignInWithPasskey, enabled = !state.isBusy) {
            Text(text = stringResource(id = R.string.account_action_sign_in_passkey))
        }
    }

    val canSubmit = !state.isBusy && isPlausibleEmail(email)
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
    state.emailLinkSentTo?.let { sentTo ->
        InfoCard(text = stringResource(id = R.string.account_email_link_sent, sentTo))
    }
}

/** Says that signing in agrees to the terms, with a link to them */
@Composable
private fun SignInTerms() = NoticeWithLink(
    text = stringResource(id = R.string.terms_agree_sign_in),
    linkText = stringResource(id = R.string.terms_of_use),
    url = AppLinks.TERMS_OF_USE,
)

/** Whether [email] could be an address (has an `@`), to enable its button */
private fun isPlausibleEmail(email: String) = email.contains('@')

/**
 * The email field with its [submitButton] below it, which the keyboard's Send key also submits. While focused, both
 * are kept in view above the keyboard: on its own, the field only scrolls itself into view, leaving the button behind the keyboard.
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
private fun rememberSubmitAndHideKeyboard(submit: () -> Unit): () -> Unit {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    return {
        keyboardController?.hide()
        focusManager.clearFocus()
        submit()
    }
}

/** The signed-in content: Pro status or linking a purchase, subscribing, support, and signing out or deleting the account */
@Composable
private fun SignedInContent(
    state: AccountUiState,
    onSubscribe: (ProPlan) -> Unit,
    onRetryLink: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onSponsor: (() -> Unit)?,
    onAddPasskey: () -> Unit,
    onRemovePasskey: (id: String) -> Unit,
    accountReference: String?,
    onSendFeedback: (message: String, email: String?, screenshot: Screenshot?) -> Unit,
) {
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    Text(text = stringResource(id = R.string.account_signed_in_as, state.signedInEmail ?: ""), style = MaterialTheme.typography.titleMedium)

    if (state.isPlus) {
        val sponsoredUntil = state.proSponsoredUntil
        if (sponsoredUntil != null) {
            SponsoredCard(state.proSponsors, sponsoredUntil, state.isProSponsoredForAccount)
        } else if (state.plusHasNoEndDate) {
            InfoCard(text = stringResource(id = R.string.account_plus_active_no_end_date))
        } else {
            val formattedDate = state.plusExpiresAt?.formatLongDate().orEmpty()
            InfoCard(text = stringResource(id = R.string.account_plus_active, formattedDate))
        }
        WhatsIncluded()
    } else if (state.hasUnlinkedPurchase) {
        when (state.linkState) {
            AccountRepository.LinkState.BelongsToAnotherAccount -> ErrorCard(text = stringResource(id = R.string.account_link_other_account))
            AccountRepository.LinkState.Failed -> {
                ErrorCard(text = stringResource(id = R.string.account_link_failed))
                Button(modifier = Modifier.fillMaxWidth(), onClick = onRetryLink) {
                    Text(text = stringResource(id = R.string.account_action_retry))
                }
            }
            AccountRepository.LinkState.Idle,
            AccountRepository.LinkState.Linking,
            AccountRepository.LinkState.Linked -> {
                Text(text = stringResource(id = R.string.account_linking))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    } else {
        InfoCard(text = stringResource(id = R.string.account_plus_inactive))
        PlusBenefits()
        if (state.proNotSoldHere) {
            InfoCard(text = stringResource(id = R.string.plus_not_sold_here))
        } else {
            SubscribeButtons(price = state.plusPrice, monthlyPrice = state.plusMonthlyPrice, offersWebPurchase = state.offersWebPurchase, purchaseFailed = state.purchaseFailed, onSubscribe = onSubscribe, enabled = !state.isBusy)
        }
    }

    if (state.isPlus) {
        PrioritySupport(accountEmail = state.signedInEmail, accountReference = accountReference, onSend = onSendFeedback)
    }

    if (state.canSponsorPro && onSponsor != null) {
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onSponsor) { Text(text = stringResource(id = R.string.sponsor_title)) }
    }

    // a manual grant has nothing for Play to manage
    if (state.hasPlaySubscription || state.hasUnlinkedPurchase) {
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = { uriHandler.tryOpenUri(AppLinks.playSubscription(state.playProductId, context.packageName)) }
        ) {
            Text(text = stringResource(id = R.string.account_action_manage_subscription))
        }
    }

    if (state.arePasskeysAvailable) {
        PasskeysCard(state.passkeys, state.passkeysFailed, enabled = !state.isBusy, onAdd = onAddPasskey, onRemove = onRemovePasskey)
    }

    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onSignOut, enabled = !state.isBusy) {
        Text(text = stringResource(id = R.string.account_action_sign_out))
    }

    TextButton(modifier = Modifier.fillMaxWidth(), onClick = { showDeleteConfirmation = true }, enabled = !state.isBusy) {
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

/** A link that lists what Pro adds, for an account that already has it */
@Composable
private fun WhatsIncluded() {
    var isShown by rememberSaveable { mutableStateOf(false) }
    TextButton(modifier = Modifier.fillMaxWidth(), onClick = { isShown = true }) {
        Text(text = stringResource(id = R.string.sponsor_notice_whats_included))
    }
    if (isShown) {
        AlertDialog(
            onDismissRequest = { isShown = false },
            title = { Text(text = stringResource(id = R.string.plus_title)) },
            // scrolls, as the list is taller than a phone on its side
            text = { PlusBenefitList(modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { isShown = false }) { Text(text = stringResource(id = R.string.generic_action_close)) }
            },
        )
    }
}

/** The button that opens the feedback form, which starts with [accountEmail], and a link to an email with [accountReference] instead */
@Composable
private fun PrioritySupport(accountEmail: String?, accountReference: String?, onSend: (message: String, email: String?, screenshot: Screenshot?) -> Unit) {
    var showFeedbackSheet by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    Column {
        Button(modifier = Modifier.fillMaxWidth(), onClick = { showFeedbackSheet = true }) {
            Text(text = stringResource(id = R.string.account_action_contact_support))
        }
        TextButton(modifier = Modifier.fillMaxWidth(), onClick = { uriHandler.tryOpenUri(proSupportEmailUri(context, accountReference)) }) {
            Text(text = stringResource(id = R.string.account_action_email_support, SUPPORT_EMAIL))
        }
    }
    if (showFeedbackSheet) {
        FeedbackSheet(
            title = stringResource(id = R.string.account_action_contact_support),
            defaultEmail = accountEmail,
            isPro = true,
            // the account's email address is on this screen
            offersScreenshot = false,
            onSend = { message, email, screenshot ->
                showFeedbackSheet = false
                onSend(message, email, screenshot)
            },
            onDismiss = { showFeedbackSheet = false },
        )
    }
}

/** A mailto link to priority support, tagged so Pro requests can be answered first, with [accountReference] unless it's null */
private fun proSupportEmailUri(context: Context, accountReference: String?): String =
    supportEmailUri(context, subject = "[Pro] Tabs Lite support", accountReference = accountReference)

/** Preview of [AccountScreen] signed out */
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

/** Preview of [AccountScreen] signed in with Pro */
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

/** Preview of [AccountScreen] signed in without Pro, which can be bought yearly or monthly */
@Composable @Preview
private fun AccountScreenPurchasePreview() {
    AppTheme {
        AccountScreen(
            state = accountStateForPreview(signedIn = true).copy(isPlus = false, hasPlaySubscription = false),
            isGoogleSignInAvailable = true,
            onNavigateBack = {}, onSubscribe = {}, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
            onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {}
        )
    }
}

/** Preview of [AccountScreen] signed in on a device without Google Play */
@Composable @Preview
private fun AccountScreenPurchaseUnavailablePreview() {
    AppTheme {
        AccountScreen(
            state = accountStateForPreview(signedIn = true).copy(isPlus = false, hasPlaySubscription = false, plusPrice = null, offersWebPurchase = true),
            isGoogleSignInAvailable = false,
            onNavigateBack = {}, onSubscribe = {}, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
            onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {}
        )
    }
}

/** Preview of [AccountScreen] signed in where Google Play is installed but doesn't sell Pro now */
@Composable @Preview
private fun AccountScreenPurchaseTryLaterPreview() {
    AppTheme {
        AccountScreen(
            state = accountStateForPreview(signedIn = true).copy(isPlus = false, hasPlaySubscription = false, plusPrice = null),
            isGoogleSignInAvailable = true,
            onNavigateBack = {}, onSubscribe = {}, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
            onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {}
        )
    }
}

/** An account state for previews, signed in with Pro through Play when [signedIn] */
private fun accountStateForPreview(signedIn: Boolean) = AccountUiState(
    signedInEmail = if (signedIn) "player@example.com" else null,
    isSignedIn = signedIn,
    isPlus = signedIn,
    plusExpiresAt = Clock.System.now(),
    hasPlaySubscription = signedIn,
    plusPrice = "$7.00",
    plusMonthlyPrice = "$1.00",
)
