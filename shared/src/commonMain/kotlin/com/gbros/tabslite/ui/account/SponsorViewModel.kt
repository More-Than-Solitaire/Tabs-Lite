package com.gbros.tabslite.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.OwnSponsorship
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SponsorPlan
import com.gbros.tabslite.data.Sponsorship
import com.gbros.tabslite.data.SponsorshipRepository
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.data.shownEnd
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/** What the screen for sponsoring Pro for everyone shows */
data class SponsorUiState(
    /** The ways to pay that this device's store sells, with their prices; empty if it sells none */
    val prices: Map<SponsorPlan, String> = emptyMap(),
    /** The way to pay that's picked */
    val plan: SponsorPlan = SponsorPlan.Once,
    /** The name typed */
    val name: String = "",
    /** Whether [name] is one that can't be shown, such as a link; false while it's empty */
    val isNameUnusable: Boolean = false,
    /** When the Pro someone already sponsors ends, or null if nobody does */
    val alreadySponsoredUntil: Instant? = null,
    /** The sponsorships this account paid for, newest first */
    val own: List<OwnSponsorship> = emptyList(),
    /** Progress of telling the backend about a purchase */
    val linkState: SponsorshipRepository.LinkState = SponsorshipRepository.LinkState.Idle,
    /** Whether the store waits for the payment of the last purchase */
    val isPaymentPending: Boolean = false,
    /** Whether the last purchase failed or couldn't be started (not set for a cancelled one) */
    val purchaseFailed: Boolean = false,
) {
    /** Whether a sponsorship can be bought: not by someone whose own renews, who'd pay twice a year */
    val canBuy: Boolean get() = prices.isNotEmpty() && own.none { it.isActive && it.renews }

    /** Whether the button that buys it works */
    val isReadyToBuy: Boolean get() = plan in prices && name.isNotBlank() && !isNameUnusable && linkState != SponsorshipRepository.LinkState.Linking
}

/** The screen for sponsoring Pro for everyone, and what the account's sponsorships have done */
class SponsorViewModel(
    /** The signed in account and the store */
    private val account: AccountRepository,
    /** Buys sponsorships, and knows who has */
    private val sponsorships: SponsorshipRepository,
    /** The time a sponsorship's end is checked against */
    private val clock: Clock = Clock.System,
) : ViewModel() {
    /** What the user has entered here */
    private data class Form(
        /** The way to pay picked, or null for the first one sold */
        val plan: SponsorPlan? = null,
        /** The name typed */
        val name: String = "",
        /** Whether the last purchase couldn't be started */
        val launchFailed: Boolean = false,
    )

    /** What the user has entered here */
    private val form = MutableStateFlow(Form())

    /** What the screen shows */
    val state: StateFlow<SponsorUiState> = combine(
        combine(account.sponsorProducts, account.sponsorPurchaseStatus, ::Pair),
        combine(sponsorships.active, sponsorships.own, sponsorships.linkState, ::Triple),
        form,
    ) { (products, purchase), (active, own, linkState), form -> uiState(products, purchase, active, own, linkState, form) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SponsorUiState())

    /** The screen's state from the store, the backend and what the user has entered */
    private fun uiState(
        products: Map<SponsorPlan, ProPurchases.Product>,
        purchase: ProPurchases.SponsorPurchaseStatus,
        active: List<Sponsorship>,
        own: List<OwnSponsorship>,
        linkState: SponsorshipRepository.LinkState,
        form: Form,
    ): SponsorUiState {
        val now = clock.now()
        val prices = products.mapNotNull { (plan, product) -> product.formattedPrice?.let { plan to it } }.toMap()
        return SponsorUiState(
            prices = prices,
            plan = form.plan ?: SponsorPlan.entries.firstOrNull { it in prices } ?: SponsorPlan.Once,
            name = form.name,
            isNameUnusable = form.name.isNotBlank() && !Sponsorship.isUsableName(form.name),
            alreadySponsoredUntil = active.filter { it.proUntil > now }.maxOfOrNull { it.shownEnd(now) },
            own = own,
            linkState = linkState,
            isPaymentPending = purchase == ProPurchases.SponsorPurchaseStatus.Pending,
            purchaseFailed = purchase == ProPurchases.SponsorPurchaseStatus.Failed || form.launchFailed,
        )
    }

    init {
        viewModelScope.launch { sponsorships.refresh(now = true) }
        viewModelScope.launch { sponsorships.refreshOwn() }
    }

    /** Picks a way to pay */
    fun onPlanSelected(plan: SponsorPlan) = form.update { it.copy(plan = plan) }

    /** Changes the name typed */
    fun onNameChange(name: String) = form.update { it.copy(name = name) }

    /** Opens the store's purchase sheet */
    fun buy(host: UiHost) {
        val shown = state.value
        if (!shown.isReadyToBuy) return
        viewModelScope.launch {
            val started = sponsorships.purchase(host, shown.plan, shown.name)
            form.update { it.copy(launchFailed = !started) }
        }
    }

    /** Tries again to tell the backend about this device's purchase */
    fun retryLink() = sponsorships.retryLink()
}
