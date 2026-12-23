package com.gbros.tabslite.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.gbros.tabslite.R
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.data.OwnSponsorship
import com.gbros.tabslite.data.SponsorPlan
import com.gbros.tabslite.data.SponsorshipRepository
import com.gbros.tabslite.platform.ActivityUiHost
import com.gbros.tabslite.ui.common.ErrorCard
import com.gbros.tabslite.ui.common.InfoCard
import com.gbros.tabslite.ui.common.PhoneAndTabletPreviews
import com.gbros.tabslite.ui.common.formatLongDate
import com.gbros.tabslite.ui.common.readableWidth
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AppLinks
import com.gbros.tabslite.utilities.findActivity
import com.gbros.tabslite.utilities.tryOpenUri
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** Sponsoring Pro for everyone, and what the account's sponsorships have done */
@Serializable
data object SponsorRoute

/** Opens the screen for sponsoring Pro for everyone */
fun NavController.navigateToSponsor() {
    navigate(SponsorRoute)
}

/** Registers the screen for sponsoring Pro for everyone */
fun NavGraphBuilder.sponsorScreen(onNavigateBack: () -> Unit) {
    composable<SponsorRoute> {
        val context = LocalContext.current
        val app = context.appContainer
        val viewModel = viewModel { SponsorViewModel(app.account, app.sponsorships) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val uriHandler = LocalUriHandler.current
        SponsorScreen(
            state = state,
            onNavigateBack = onNavigateBack,
            onPlanSelected = viewModel::onPlanSelected,
            onNameChange = viewModel::onNameChange,
            onBuy = { context.findActivity()?.let { viewModel.buy(ActivityUiHost(it)) } },
            onRetryLink = viewModel::retryLink,
            onManage = { uriHandler.tryOpenUri(AppLinks.playSubscription(SponsorPlan.Yearly.productId, context.packageName)) },
        )
    }
}

/** What sponsoring Pro does, buying it, and the account's own sponsorships */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SponsorScreen(
    state: SponsorUiState,
    onNavigateBack: () -> Unit,
    onPlanSelected: (SponsorPlan) -> Unit,
    onNameChange: (String) -> Unit,
    onBuy: () -> Unit,
    onRetryLink: () -> Unit,
    onManage: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        TopAppBar(
            title = { Text(text = stringResource(id = R.string.sponsor_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(id = R.string.generic_action_back))
                }
            },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .readableWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PurchaseProgress(state, onRetryLink)
            state.own.forEach { OwnSponsorshipCard(it, onManage) }
            if (state.canBuy) SponsorForm(state, onPlanSelected, onNameChange, onBuy)
        }
    }
}

/** How the last purchase is going, if there was one */
@Composable
private fun PurchaseProgress(state: SponsorUiState, onRetryLink: () -> Unit) {
    when (state.linkState) {
        SponsorshipRepository.LinkState.Idle -> {
            if (state.isPaymentPending) InfoCard(text = stringResource(id = R.string.sponsor_payment_pending))
            else if (state.purchaseFailed) ErrorCard(text = stringResource(id = R.string.sponsor_purchase_failed))
        }
        SponsorshipRepository.LinkState.Linking -> {
            Text(text = stringResource(id = R.string.sponsor_linking))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        SponsorshipRepository.LinkState.Linked -> InfoCard(text = stringResource(id = R.string.sponsor_linked))
        SponsorshipRepository.LinkState.BelongsToAnotherAccount -> ErrorCard(text = stringResource(id = R.string.sponsor_link_other_account))
        SponsorshipRepository.LinkState.Failed -> {
            ErrorCard(text = stringResource(id = R.string.sponsor_link_failed))
            Button(modifier = Modifier.fillMaxWidth(), onClick = onRetryLink) { Text(text = stringResource(id = R.string.account_action_retry)) }
        }
    }
}

/** One of the account's own sponsorships: its dates, its name and how many people said thanks */
@Composable
private fun OwnSponsorshipCard(own: OwnSponsorship, onManage: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val date = own.endsAt.formatLongDate()
            Text(
                text = when {
                    !own.isActive -> stringResource(id = R.string.sponsor_own_ended, date)
                    own.renews -> stringResource(id = R.string.sponsor_own_renews, date)
                    else -> stringResource(id = R.string.sponsor_own_active, date)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            val name = own.name
            when (own.nameStatus) {
                OwnSponsorship.NameStatus.Waiting -> if (name != null) Text(text = stringResource(id = R.string.sponsor_name_waiting, name))
                OwnSponsorship.NameStatus.Approved -> if (name != null) Text(text = stringResource(id = R.string.sponsor_name_approved, name))
                OwnSponsorship.NameStatus.NotShown -> Text(text = stringResource(id = R.string.sponsor_name_not_shown))
            }
            Text(text = pluralStringResource(id = R.plurals.sponsor_thanks_count, own.thanks, own.thanks))
            if (own.renews) {
                if (own.isFromGooglePlay) {
                    OutlinedButton(onClick = onManage) { Text(text = stringResource(id = R.string.account_action_manage_subscription)) }
                } else {
                    Text(text = stringResource(id = R.string.sponsor_manage_elsewhere))
                }
            }
        }
    }
}

/** What a sponsorship does, the name to show, the ways to pay and the button that buys it */
@Composable
private fun SponsorForm(state: SponsorUiState, onPlanSelected: (SponsorPlan) -> Unit, onNameChange: (String) -> Unit, onBuy: () -> Unit) {
    Text(text = stringResource(id = R.string.sponsor_intro))
    val until = state.alreadySponsoredUntil
    if (until != null) InfoCard(text = stringResource(id = R.string.sponsor_already, until.formatLongDate(), (Clock.System.now() + YEAR).formatLongDate()))

    var name by rememberSaveable { mutableStateOf(state.name) }
    OutlinedTextField(
        value = name,
        onValueChange = {
            name = it
            onNameChange(it)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(text = stringResource(id = R.string.sponsor_name_label)) },
        supportingText = { Text(text = stringResource(id = if (state.isNameUnusable) R.string.sponsor_name_unusable else R.string.sponsor_name_hint)) },
        isError = state.isNameUnusable,
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
    )

    Column(modifier = Modifier.selectableGroup()) {
        SponsorPlan.entries.forEach { plan ->
            val price = state.prices[plan] ?: return@forEach
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = plan == state.plan, role = Role.RadioButton, onClick = { onPlanSelected(plan) })
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = plan == state.plan, onClick = null)
                Column {
                    val (title, terms) = when (plan) {
                        SponsorPlan.Once -> R.string.sponsor_plan_once to R.string.sponsor_plan_once_terms
                        SponsorPlan.Yearly -> R.string.sponsor_plan_yearly to R.string.sponsor_plan_yearly_terms
                    }
                    Text(text = stringResource(id = title), style = MaterialTheme.typography.titleMedium)
                    Text(text = stringResource(id = terms, price), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    Button(modifier = Modifier.fillMaxWidth(), onClick = onBuy, enabled = state.isReadyToBuy) {
        val price = state.prices[state.plan].orEmpty()
        Text(text = stringResource(id = if (state.plan == SponsorPlan.Yearly) R.string.sponsor_action_buy_yearly else R.string.sponsor_action_buy, price))
    }
}

/** How long a sponsorship lasts, near enough to show its date before it's bought */
private val YEAR = 365.days

/** Preview of [SponsorScreen] while someone else sponsors Pro */
@Composable @PhoneAndTabletPreviews
private fun SponsorScreenPreview() {
    AppTheme {
        SponsorScreen(
            state = SponsorUiState(
                prices = mapOf(SponsorPlan.Once to "$500.00", SponsorPlan.Yearly to "$450.00"),
                name = "Sam",
                alreadySponsoredUntil = Clock.System.now() + 100.days,
            ),
            onNavigateBack = {}, onPlanSelected = {}, onNameChange = {}, onBuy = {}, onRetryLink = {}, onManage = {},
        )
    }
}

/** Preview of [SponsorScreen] for a sponsor whose sponsorship renews */
@Composable @PhoneAndTabletPreviews
private fun SponsorScreenOwnPreview() {
    AppTheme {
        SponsorScreen(
            state = SponsorUiState(
                own = listOf(
                    OwnSponsorship(
                        id = "1", endsAt = Clock.System.now() + 200.days, isActive = true, renews = true, isFromGooglePlay = true,
                        name = "Sam", nameStatus = OwnSponsorship.NameStatus.Approved, thanks = 1234,
                    ),
                ),
            ),
            onNavigateBack = {}, onPlanSelected = {}, onNameChange = {}, onBuy = {}, onRetryLink = {}, onManage = {},
        )
    }
}
