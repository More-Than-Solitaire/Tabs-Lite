package com.gbros.tabslite.view.account

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AccountManager
import com.gbros.tabslite.utilities.BillingManager
import com.gbros.tabslite.utilities.tryOpenUri
import com.gbros.tabslite.view.card.ErrorCard
import com.gbros.tabslite.view.card.InfoCard
import com.gbros.tabslite.viewmodel.AccountViewModel
import java.text.DateFormat
import java.util.Date

const val ACCOUNT_ROUTE = "account"
private const val SUPPORT_EMAIL = "support@tabslite.com"

fun NavController.navigateToAccount() {
    navigate(ACCOUNT_ROUTE)
}

fun NavGraphBuilder.accountScreen(onNavigateBack: () -> Unit) {
    composable(ACCOUNT_ROUTE) {
        val db = AppDatabase.getInstance(LocalContext.current)
        val viewModel: AccountViewModel = hiltViewModel<AccountViewModel, AccountViewModel.AccountViewModelFactory> { factory ->
            factory.create(dataAccess = db.dataAccess())
        }
        val context = LocalContext.current
        AccountScreen(
            viewState = viewModel,
            isGoogleSignInAvailable = AccountManager.isGoogleSignInAvailable(context),
            onNavigateBack = onNavigateBack,
            onSubscribe = { context.findActivity()?.let(viewModel::subscribe) },
            onSignInWithGoogle = { viewModel.signInWithGoogle(context) },
            onSendEmailLink = { email -> viewModel.sendEmailLink(context, email) },
            onFinishEmailSignIn = viewModel::finishEmailSignIn,
            onRetryLink = viewModel::retryLink,
            onSignOut = { viewModel.signOut(context) },
            onDeleteAccount = { viewModel.deleteAccount(context) },
            onDismissError = viewModel::dismissError
        )
    }
}

/**
 * Tabs Lite Plus: buying it, signing in, and managing the account
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    viewState: IAccountViewState,
    isGoogleSignInAvailable: Boolean,
    onNavigateBack: () -> Unit,
    onSubscribe: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSendEmailLink: (email: String) -> Unit,
    onFinishEmailSignIn: (email: String) -> Unit,
    onRetryLink: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onDismissError: () -> Unit
) {
    val isSignedIn by viewState.isSignedIn.observeAsState(false)
    val isBusy by viewState.isBusy.observeAsState(false)
    val errorMessage by viewState.errorMessage.observeAsState(null)

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(text = stringResource(id = R.string.plus_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(id = R.string.generic_action_back))
                }
            }
        )
        if (isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            errorMessage?.let { message ->
                ErrorCard(text = stringResource(id = R.string.account_error, message))
                TextButton(onClick = onDismissError) { Text(stringResource(id = R.string.generic_action_dismiss)) }
            }

            if (isSignedIn) {
                SignedInContent(
                    viewState = viewState,
                    isBusy = isBusy,
                    onSubscribe = onSubscribe,
                    onRetryLink = onRetryLink,
                    onSignOut = onSignOut,
                    onDeleteAccount = onDeleteAccount
                )
            } else {
                SignedOutContent(
                    viewState = viewState,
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
                R.string.plus_benefit_pedal,
                R.string.plus_benefit_tuner,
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
private fun SubscribeButton(price: String?, onSubscribe: () -> Unit, enabled: Boolean) {
    if (price != null) {
        Button(modifier = Modifier.fillMaxWidth(), onClick = onSubscribe, enabled = enabled) {
            Text(text = stringResource(id = R.string.plus_action_subscribe, price))
        }
    } else {
        InfoCard(text = stringResource(id = R.string.plus_purchase_unavailable))
    }
}

/**
 * Shown when a sign-in link opened the app on a device that didn't request it: Firebase needs the
 * address the link was sent to before it will sign in
 */
@Composable
private fun FinishEmailSignIn(isBusy: Boolean, onFinishEmailSignIn: (email: String) -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }

    InfoCard(text = stringResource(id = R.string.account_email_link_confirm_prompt))
    OutlinedTextField(
        modifier = Modifier.fillMaxWidth(),
        value = email,
        onValueChange = { email = it },
        label = { Text(text = stringResource(id = R.string.account_email_label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
    )
    Button(
        modifier = Modifier.fillMaxWidth(),
        onClick = { onFinishEmailSignIn(email) },
        enabled = !isBusy && email.contains('@')
    ) {
        Text(text = stringResource(id = R.string.account_action_finish_sign_in))
    }
}

@Composable
private fun SignedOutContent(
    viewState: IAccountViewState,
    isBusy: Boolean,
    isGoogleSignInAvailable: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSendEmailLink: (email: String) -> Unit,
    onFinishEmailSignIn: (email: String) -> Unit
) {
    val hasUnlinkedPurchase by viewState.hasUnlinkedPurchase.observeAsState(false)
    val needsEmailToFinishSignIn by viewState.needsEmailToFinishSignIn.observeAsState(false)

    if (needsEmailToFinishSignIn) {
        FinishEmailSignIn(isBusy, onFinishEmailSignIn)
        return
    }

    PlusBenefits()

    // accounts are free; subscribing happens after signing in so the purchase belongs to the account
    InfoCard(
        text = stringResource(id = if (hasUnlinkedPurchase) R.string.plus_finish_setup else R.string.account_sign_in_prompt)
    )
    SignInOptions(viewState, isBusy, isGoogleSignInAvailable, onSignInWithGoogle, onSendEmailLink)
}

@Composable
private fun SignInOptions(
    viewState: IAccountViewState,
    isBusy: Boolean,
    isGoogleSignInAvailable: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSendEmailLink: (email: String) -> Unit
) {
    val emailLinkSentTo by viewState.emailLinkSentTo.observeAsState(null)
    var email by rememberSaveable { mutableStateOf("") }

    if (isGoogleSignInAvailable) {
        Button(modifier = Modifier.fillMaxWidth(), onClick = onSignInWithGoogle, enabled = !isBusy) {
            Text(text = stringResource(id = R.string.account_action_sign_in_google))
        }
    }

    OutlinedTextField(
        modifier = Modifier.fillMaxWidth(),
        value = email,
        onValueChange = { email = it },
        label = { Text(text = stringResource(id = R.string.account_email_label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
    )
    OutlinedButton(
        modifier = Modifier.fillMaxWidth(),
        onClick = { onSendEmailLink(email) },
        enabled = !isBusy && email.contains('@')
    ) {
        Text(text = stringResource(id = R.string.account_action_send_email_link))
    }
    emailLinkSentTo?.let { sentTo ->
        InfoCard(text = stringResource(id = R.string.account_email_link_sent, sentTo))
    }
}

@Composable
private fun SignedInContent(
    viewState: IAccountViewState,
    isBusy: Boolean,
    onSubscribe: () -> Unit,
    onRetryLink: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val email by viewState.signedInEmail.observeAsState(null)
    val isPlus by viewState.isPlus.observeAsState(false)
    val expiresAt by viewState.plusExpiresAt.observeAsState(null)
    val hasNoEndDate by viewState.plusHasNoEndDate.observeAsState(false)
    val hasPlaySubscription by viewState.hasPlaySubscription.observeAsState(false)
    val price by viewState.plusPrice.observeAsState(null)
    val hasUnlinkedPurchase by viewState.hasUnlinkedPurchase.observeAsState(false)
    val linkState by viewState.linkState.observeAsState(AccountManager.LinkState.Idle)
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    Text(text = stringResource(id = R.string.account_signed_in_as, email ?: ""), style = MaterialTheme.typography.titleMedium)

    if (isPlus) {
        if (hasNoEndDate) {
            InfoCard(text = stringResource(id = R.string.account_plus_active_no_end_date))
        } else {
            val formattedDate = expiresAt?.let { DateFormat.getDateInstance(DateFormat.LONG).format(it) } ?: ""
            InfoCard(text = stringResource(id = R.string.account_plus_active, formattedDate))
        }
    } else if (hasUnlinkedPurchase) {
        when (linkState) {
            is AccountManager.LinkState.BelongsToAnotherAccount -> ErrorCard(text = stringResource(id = R.string.account_link_other_account))
            is AccountManager.LinkState.Failed -> {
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
        SubscribeButton(price = price, onSubscribe = onSubscribe, enabled = !isBusy)
    }

    if (isPlus) {
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = { uriHandler.tryOpenUri(supportEmailUri(context)) }
        ) {
            Text(text = stringResource(id = R.string.account_action_contact_support))
        }
    }

    // a manual grant has nothing for Play to manage
    if (hasPlaySubscription || hasUnlinkedPurchase) {
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                uriHandler.tryOpenUri("https://play.google.com/store/account/subscriptions?sku=${BillingManager.PLUS_PRODUCT_ID}&package=${context.packageName}")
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
 * A mailto link to priority support, tagged so Plus requests can be answered first. Includes a
 * short account reference instead of the full account ID.
 */
private fun supportEmailUri(context: Context): String {
    val accountReference = AccountManager.currentUser.value?.uid?.take(8) ?: ""
    val appVersion = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    } catch (_: Exception) {
        null
    }
    val subject = Uri.encode("[Plus] Tabs Lite support")
    val body = Uri.encode(
        "\n\n---\nApp version: ${appVersion ?: "unknown"}\nDevice: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})\nAccount: $accountReference\n"
    )
    return "mailto:$SUPPORT_EMAIL?subject=$subject&body=$body"
}

/**
 * Find the activity hosting a composable, which Play Billing needs to show its purchase sheet
 */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable @Preview
private fun AccountScreenSignedOutPreview() {
    AppTheme {
        AccountScreen(
            viewState = AccountViewStatePreview(signedIn = false),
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
            viewState = AccountViewStatePreview(signedIn = true),
            isGoogleSignInAvailable = true,
            onNavigateBack = {}, onSubscribe = {}, onSignInWithGoogle = {}, onSendEmailLink = {}, onFinishEmailSignIn = {},
            onRetryLink = {}, onSignOut = {}, onDeleteAccount = {}, onDismissError = {}
        )
    }
}

private class AccountViewStatePreview(signedIn: Boolean) : IAccountViewState {
    override val signedInEmail: LiveData<String?> = MutableLiveData(if (signedIn) "player@example.com" else null)
    override val isSignedIn: LiveData<Boolean> = MutableLiveData(signedIn)
    override val isPlus: LiveData<Boolean> = MutableLiveData(signedIn)
    override val plusExpiresAt: LiveData<Date?> = MutableLiveData(Date())
    override val plusHasNoEndDate: LiveData<Boolean> = MutableLiveData(false)
    override val hasPlaySubscription: LiveData<Boolean> = MutableLiveData(signedIn)
    override val plusPrice: LiveData<String?> = MutableLiveData("$7.00")
    override val hasUnlinkedPurchase: LiveData<Boolean> = MutableLiveData(false)
    override val linkState: LiveData<AccountManager.LinkState> = MutableLiveData(AccountManager.LinkState.Idle)
    override val emailLinkSentTo: LiveData<String?> = MutableLiveData(null)
    override val needsEmailToFinishSignIn: LiveData<Boolean> = MutableLiveData(false)
    override val isBusy: LiveData<Boolean> = MutableLiveData(false)
    override val errorMessage: LiveData<String?> = MutableLiveData(null)
}
