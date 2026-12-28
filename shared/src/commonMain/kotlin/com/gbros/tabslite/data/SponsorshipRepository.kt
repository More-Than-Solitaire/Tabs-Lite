package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The dialog that says who sponsors the Pro the user has */
data class SponsorNotice(
    /** The approved names of everyone who sponsors Pro now, or of who sponsors it for this account; at least one */
    val names: List<String>,
    /** When the last of their sponsorships ends */
    val until: Instant,
    /** The sponsorships in it, which Thanks goes to */
    val sponsorshipIds: List<String>,
    /** Whether it's sponsored for only this account, rather than for everyone */
    val isForAccount: Boolean = false,
)

/**
 * Pro that someone sponsors for everyone, or an admin for one account: who sponsors it, the notice that says so, and
 * sponsoring it for everyone from this device. The Pro itself is part of the account's entitlement ([AccountRepository]).
 */
class SponsorshipRepository(
    /** Remembers which sponsors the notice has shown, and the name typed for a purchase under way */
    private val dataAccess: DataAccess,
    /** Runs [start]'s watchers and sends thanks */
    private val scope: CoroutineScope,
    /** Who's signed in, their entitlement, and the store */
    private val account: AccountRepository,
    /** Who sponsors Pro now */
    private val source: SponsorshipSource,
    /** The backend calls for new accounts, linking purchases and the account's own sponsorships */
    private val functions: AccountFunctions,
    /** The time a sponsorship's end is checked against */
    private val clock: Clock = Clock.System,
) {
    /** Whether [start] has run */
    private var started = false

    /** Backs [active] */
    private val _active = MutableStateFlow<List<Sponsorship>>(emptyList())

    /** Who sponsors Pro now, once something has asked ([refresh]); empty until then */
    val active: StateFlow<List<Sponsorship>> = _active.asStateFlow()

    /** When [active] was last loaded, or null */
    private var loadedAt: Instant? = null

    /** When loading [active] last failed, or null if it hasn't since it last worked */
    private var failedAt: Instant? = null

    /** Held while loading, so two askers read it once */
    private val loading = Mutex()

    /** Backs [notice] */
    private val _notice = MutableStateFlow<SponsorNotice?>(null)

    /** The notice to show now, until [dismissNotice] or [thank]; null for none */
    val notice: StateFlow<SponsorNotice?> = _notice.asStateFlow()

    /** Backs [own] */
    private val _own = MutableStateFlow<List<OwnSponsorship>>(emptyList())

    /** The sponsorships the signed in account paid for, newest first, once [refreshOwn] has loaded them */
    val own: StateFlow<List<OwnSponsorship>> = _own.asStateFlow()

    /** Progress of linking this device's sponsorship purchase to the signed in account */
    enum class LinkState {
        /** Nothing is being linked */
        Idle,

        /** The backend is verifying the purchase */
        Linking,

        /** Everyone has Pro from it, or will in a few minutes */
        Linked,

        /** It was bought while signed in to a different account */
        BelongsToAnotherAccount,

        /** Tried again with [retryLink], the next time the app starts, or when an account signs in */
        Failed,
    }

    /** Backs [linkState] */
    private val _linkState = MutableStateFlow(LinkState.Idle)

    /** Progress of linking this device's sponsorship purchase to the signed in account */
    val linkState: StateFlow<LinkState> = _linkState.asStateFlow()

    /** Raised to try linking the purchase again */
    private val linkAttempts = MutableStateFlow(0)

    /** Safe to call more than once; does nothing in an edition without Pro */
    fun start() {
        if (started || !account.proAvailable) return
        started = true

        scope.launch { account.proFeatureUses.collect { considerNotice() } }

        // whoever signs in next hasn't seen it, and may not have sponsored Pro
        scope.launch {
            account.signedInUid.collectLatest { uid ->
                _notice.value = null
                _own.value = emptyList()
                // here, so clearing the last account's notice can't take away this one's
                if (uid != null) combine(account.entitlement, account.isPlus) { _, _ -> }.collect { considerAccountNotice() }
            }
        }

        // an account made while Pro is sponsored has no entitlement (or only an admin's) until it's asked for
        scope.launch {
            combine(account.signedInUid, account.entitlement, account.isEntitlementLoaded) { uid, entitlement, loaded ->
                uid.takeIf { loaded && entitlement?.hasSources != true }
            }.distinctUntilChanged().collectLatest { uid -> if (uid != null) claim() }
        }

        scope.launch {
            combine(account.signedInUid, account.sponsorPurchase, linkAttempts) { uid, purchase, _ -> uid to purchase }
                .collectLatest { (uid, purchase) -> if (uid != null && purchase != null) link(purchase) }
        }
    }

    /** Loads [active], unless it was loaded in the last few hours or just failed; [now] loads it anyway */
    suspend fun refresh(now: Boolean = false) {
        if (!account.proAvailable) return
        loading.withLock {
            val time = clock.now()
            if (!now && loadedAt?.let { time - it < KEEP_FOR } == true) return
            if (!now && failedAt?.let { time - it < RETRY_AFTER } == true) return
            try {
                _active.value = source.active(time)
                loadedAt = time
                failedAt = null
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                failedAt = time
                ErrorReports.unexpected(TAG, "Couldn't load who sponsors Pro", ex, "sponsorship.load")
            }
        }
    }

    /** Loads [own]; keeps the last ones if that fails */
    suspend fun refreshOwn() {
        val uid = account.signedInUid.value
        if (uid == null || !account.proAvailable) return
        try {
            val loaded = functions.mySponsorships()
            if (account.signedInUid.value == uid) _own.value = loaded
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't load the account's sponsorships", ex, "sponsorship.own")
        }
    }

    /** Shows [notice] if the user has Pro only because it's sponsored for this account, by someone whose name they haven't seen */
    private suspend fun considerAccountNotice() {
        if (_notice.value != null || !hasOnlySponsoredPro()) return
        val sponsorship = account.entitlement.value?.accountSponsorshipAt(clock.now()) ?: return
        if (sponsorship.name == null || sponsorship.id in shownIds()) return
        // the account may have changed while the shown ones were read
        if (account.entitlement.value?.accountSponsorship != sponsorship) return
        show(SponsorNotice(listOf(sponsorship.name), sponsorship.until, listOf(sponsorship.id), isForAccount = true))
    }

    /** Shows [notice] if the user has Pro only because it's sponsored, and by someone whose name they haven't seen */
    private suspend fun considerNotice() {
        considerAccountNotice()
        if (_notice.value != null || !hasOnlySponsoredPro() || !hasProSponsoredForEveryone()) return
        refresh()
        val now = clock.now()
        // Pro that ended since it loaded, or a name that isn't approved yet, isn't shown
        val named = _active.value.filter { it.proUntil > now && it.name != null }
        val shown = shownIds()
        if (named.none { it.id !in shown } || !hasOnlySponsoredPro() || !hasProSponsoredForEveryone()) return
        show(SponsorNotice(names = named.mapNotNull { it.name }, until = named.maxOf { it.shownEnd(now) }, sponsorshipIds = named.map { it.id }))
    }

    /** Shows [notice], and counts that it was shown, unless one already shows */
    private fun show(notice: SponsorNotice) {
        if (!_notice.compareAndSet(null, notice)) return
        UsageMetrics.sponsorNoticeShown(notice.names.size)
    }

    /** Whether the signed in account has Pro that's sponsored, and none of its own */
    private fun hasOnlySponsoredPro(): Boolean = account.isPlus.value && account.entitlement.value?.isOnlySponsoredAt(clock.now()) == true

    /** Whether the signed in account has the Pro someone else sponsors for everyone */
    private fun hasProSponsoredForEveryone(): Boolean =
        account.entitlement.value?.let { entitlement -> !entitlement.isSponsor && entitlement.sponsoredUntil?.let { clock.now() < it } == true } == true

    /** The sponsorships the notice has shown on this device */
    private suspend fun shownIds(): Set<String> =
        dataAccess.getPreferenceValue(Preference.SPONSORS_SHOWN)?.split(',')?.filter { it.isNotEmpty() }.orEmpty().toSet()

    /** Closes [notice], which isn't shown again until someone else sponsors Pro */
    suspend fun dismissNotice() {
        val shown = _notice.value ?: return
        _notice.value = null
        dataAccess.upsert(Preference(Preference.SPONSORS_SHOWN, (shownIds() + shown.sponsorshipIds).toList().takeLast(MAX_REMEMBERED).joinToString(",")))
    }

    /** Closes [notice] and thanks everyone in it */
    suspend fun thank() {
        val shown = _notice.value ?: return
        val uid = account.signedInUid.value
        dismissNotice()
        if (uid == null) return
        UsageMetrics.sponsorThanked()
        shown.sponsorshipIds.forEach { id ->
            // each waits until the server has it, which offline can take until long after the dialog is gone
            scope.launch {
                try {
                    if (shown.isForAccount) source.thankForAccount(id, uid) else source.thank(id, uid)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    ErrorReports.unexpected(TAG, "Couldn't thank a sponsor", ex, "sponsorship.thank")
                }
            }
        }
    }

    /** Asks for the sponsored Pro everyone has, for the signed in account; its entitlement then arrives by itself */
    private suspend fun claim() {
        refresh()
        if (_active.value.isEmpty()) return
        try {
            functions.claimSponsoredPro()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // the backend goes through new accounts itself within the hour
            ErrorReports.unexpected(TAG, "Couldn't get sponsored Pro", ex, "sponsorship.claim")
        }
    }

    /** Buys a sponsorship to be shown as from [name]; returns false if the store's sheet couldn't be shown */
    suspend fun purchase(host: UiHost, plan: SponsorPlan, name: String): Boolean {
        // kept until it's linked: a purchase can stay pending for days, and the app may be restarted meanwhile
        dataAccess.upsert(Preference(Preference.SPONSOR_NAME, name.trim()))
        _linkState.value = LinkState.Idle
        return account.launchSponsorPurchase(host, plan)
    }

    /** Tries again to link this device's purchase */
    fun retryLink() = linkAttempts.update { it + 1 }

    /** Tells the backend about [purchase], which then gives everyone Pro; does nothing if it already has */
    private suspend fun link(purchase: ProPurchases.SponsorPurchase) {
        // a yearly purchase stays in the store's list for as long as it renews
        if (dataAccess.getPreferenceValue(Preference.SPONSOR_PURCHASE_LINKED) == purchase.purchaseToken) return
        _linkState.value = LinkState.Linking
        val name = dataAccess.getPreferenceValue(Preference.SPONSOR_NAME).orEmpty()
        _linkState.value = try {
            functions.linkPlaySponsorship(purchase.purchaseToken, purchase.plan.productId, name)
            dataAccess.upsert(Preference(Preference.SPONSOR_PURCHASE_LINKED, purchase.purchaseToken))
            dataAccess.upsert(Preference(Preference.SPONSOR_NAME, ""))
            // the backend has used up a one-time purchase, so another can be bought
            account.refreshPurchases()
            LinkState.Linked
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            if ((ex as? AccountFunctions.FunctionException)?.code == AccountFunctions.FunctionException.PERMISSION_DENIED) {
                AppLog.w(TAG, "The sponsorship was bought from another account", ex)
                LinkState.BelongsToAnotherAccount
            } else {
                ErrorReports.unexpected(TAG, "Couldn't link a sponsorship", (ex as? AccountFunctions.FunctionException)?.cause ?: ex, "sponsorship.link")
                LinkState.Failed
            }
        }
        if (_linkState.value == LinkState.Linked) {
            refreshOwn()
            refresh(now = true)
        }
    }

    companion object {
        /** How long [active] is used before it's read again, as a name may be approved or someone else sponsor Pro */
        private val KEEP_FOR = 6.hours

        /** How long after failing to load [active] using a Pro feature tries again */
        private val RETRY_AFTER = 1.minutes

        /** The most sponsorships remembered as shown */
        private const val MAX_REMEMBERED = 50
    }
}

/** The date to show for its end: while a renewal is late, the paid year is already over but Pro isn't */
fun Sponsorship.shownEnd(now: Instant): Instant = if (endsAt > now) endsAt else proUntil
