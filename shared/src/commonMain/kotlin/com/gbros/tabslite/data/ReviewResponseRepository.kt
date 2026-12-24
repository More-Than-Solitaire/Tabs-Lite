package com.gbros.tabslite.data

import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.SuggestedFix
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What moderators answered about the signed in user's tabs and suggested fixes, until the user is done with each answer */
@OptIn(ExperimentalCoroutinesApi::class)
class ReviewResponseRepository(
    /** Where the answers are stored */
    private val dataAccess: DataAccess,
    /** Where they come from */
    private val backend: TabsBackend,
    /** Downloads the tabs they're about again */
    private val tabs: TabRepository,
    /** The signed in user, or null */
    private val signedInUid: StateFlow<String?>,
    /** For work that outlives the screens */
    private val scope: CoroutineScope,
    /** The time, for [refreshIfDue] */
    private val clock: Clock = Clock.System,
) {
    /** Everything stored about the signed in user's tabs and fixes, latest first, with those a person still has to decide about */
    private val stored: Flow<List<ReviewResponse>> = signedInUid
        .flatMapLatest { uid -> if (uid == null) flowOf(emptyList()) else dataAccess.observeReviewResponses(uid) }

    /** Every answer to the signed in user, latest first; empty when signed out */
    val responses: Flow<List<ReviewResponse>> = stored.map { all -> all.filterNot { it.isEscalated } }.distinctUntilChanged()

    /** Those of [responses] the user hasn't seen */
    val unread: Flow<List<ReviewResponse>> = responses.map { all -> all.filterNot { it.isRead } }.distinctUntilChanged()

    /** The tabs [unread] is about */
    val unreadTabIds: Flow<Set<String>> = unread.map { all -> all.mapTo(mutableSetOf()) { it.tabId } }.distinctUntilChanged()

    /** When they were last fetched, or null if they haven't been since the account signed in */
    private var lastRefresh: Instant? = null

    /** Makes refreshes run one at a time */
    private val refreshing = Mutex()

    /** Goes up when the user is done with an answer, so a refresh that read it just before doesn't bring it back */
    private val changes = AtomicInt(0)

    /** The answer about the tab with [tabId], or null if there's none */
    fun observe(tabId: String): Flow<ReviewResponse?> = responses.map { all -> all.firstOrNull { it.tabId == tabId } }.distinctUntilChanged()

    /** What's stored about the tab with [tabId], or the user's fix to it, while a person still has to decide, or null */
    fun observeEscalated(tabId: String): Flow<ReviewResponse?> =
        stored.map { all -> all.firstOrNull { it.tabId == tabId && it.isEscalated } }.distinctUntilChanged()

    /** The stored answer to the signed in user about the tab with [tabId], or null if there's none */
    suspend fun find(tabId: String): ReviewResponse? =
        dataAccess.getReviewResponse(tabId)?.takeIf { it.accountUid == signedInUid.value && !it.isEscalated }

    /** Fetches the answers whenever an account signs in, and forgets them when it signs out */
    fun start() {
        scope.launch {
            var previous: String? = null
            signedInUid.collect { uid ->
                lastRefresh = null
                // null at first only means that the session isn't restored yet
                if (uid == null && previous != null) dataAccess.replaceReviewResponses(emptyList())
                if (uid != null) refreshIfDue()
                previous = uid
            }
        }
    }

    /** Fetches the answers in the background if they weren't in the last [REFRESH_INTERVAL]; moderators review daily, so that's soon enough */
    fun refreshIfDue() = refreshInBackground(isDue = false)

    /** Fetches the answers in the background, however recently they were, when there may be new ones */
    fun refreshNow() = refreshInBackground(isDue = true)

    /** Fetches the answers in the background if [isDue], or if they weren't in the last [REFRESH_INTERVAL] */
    private fun refreshInBackground(isDue: Boolean) {
        if (signedInUid.value == null) return
        scope.launch {
            refreshing.withLock {
                val last = lastRefresh
                if (!isDue && last != null && clock.now() - last < REFRESH_INTERVAL) return@withLock
                try {
                    refresh()
                    lastRefresh = clock.now()
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    // tried again when the app next comes to the foreground
                    ErrorReports.unexpected(TAG, "Couldn't fetch the moderators' answers", ex, "review.refresh")
                }
            }
        }
    }

    /** Stores the account's answers, downloading the tabs of new ones first, so lists don't say a reviewed tab is under review */
    private suspend fun refresh() {
        val uid = signedInUid.value ?: return
        do {
            val before = changes.load()
            val fetched = backend.fetchReviewResponses()
            val known = dataAccess.getReviewResponses(uid).associate { it.tabId to it.reviewedAt }
            // an escalated tab or fix hasn't changed, and still waits for review
            val new = fetched.filter { !it.isEscalated && known[it.tabId] != it.reviewedAt }
            val reviewedFixes = new.filter { it.isFix }.mapNotNull { dataAccess.getSuggestedFix(it.tabId, uid) }
            tabs.refresh(new.map { it.tabId })
            if (signedInUid.value != uid) return
            val upToDate = changes.load() == before
            if (upToDate) {
                dataAccess.replaceReviewResponses(fetched.map { it.copy(accountUid = uid) })
                // after the answers, which have the declined ones: the tab goes on showing the user's version
                reviewedFixes.forEach { dataAccess.deleteSuggestedFix(it.tabId, it.uid, it.content) }
            }
        } while (!upToDate)
    }

    /**
     * Stores the fix the signed in user suggested to the tab with [tabId] as the server has it, for the tab to show. If it
     * was reviewed since, its answer and the tab are fetched before it goes, so an approved fix doesn't vanish from the tab.
     */
    suspend fun refreshSuggestedFix(tabId: String) {
        val uid = signedInUid.value ?: return
        val stored = dataAccess.getSuggestedFix(tabId, uid)
        val fetched = tabs.fetchMyEdit(tabId)
        // signed out or in as someone else meanwhile: it could be theirs
        if (signedInUid.value != uid) return
        if (fetched != null) return dataAccess.saveSuggestedFix(SuggestedFix(fetched, uid))
        if (stored == null) return
        refreshing.withLock {
            refresh()
            lastRefresh = clock.now()
        }
        // withdrawn, or its answer was already dismissed on another device
        if (dataAccess.getSuggestedFix(tabId, uid) == stored) {
            tabs.load(tabId, forceDownload = true, viewerUid = uid)
            dataAccess.deleteSuggestedFix(tabId, uid, stored.content)
        }
    }

    /** The user has seen [response]: an approval is done with, and a declined tab or fix stays until they submit it again or [discardFix] it */
    fun onSeen(response: ReviewResponse) {
        if (response.isRead) return
        if (response.isApproved) return discard(response.tabId, response.isFix)
        changes.incrementAndFetch()
        scope.launch {
            dataAccess.markReviewResponseRead(response.tabId)
            send("mark read") { backend.markReviewResponseRead(response.tabId, response.isFix) }
        }
    }

    /** Forgets the answer about the user's fix to the tab with [tabId], and with it a declined fix */
    fun discardFix(tabId: String) = discard(tabId, isFix = true)

    /** Forgets the answer about the user's own tab with [tabId], or their fix to it if [isFix] */
    private fun discard(tabId: String, isFix: Boolean) {
        changes.incrementAndFetch()
        scope.launch {
            dataAccess.deleteReviewResponse(tabId)
            send("delete") { backend.deleteReviewResponse(tabId, isFix) }
        }
    }

    /** Runs [write], which offline waits for the connection; if it fails, the next refresh shows the answer as it was */
    private suspend fun send(what: String, write: suspend () -> Unit) {
        try {
            write()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: TabsBackend.NoInternetException) {
            AppLog.i(TAG, "Couldn't $what a moderators' answer offline", ex)
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't $what a moderators' answer", ex, "review.update")
        }
    }

    companion object {
        /** How often the answers are fetched while the app is used */
        val REFRESH_INTERVAL = 1.hours
    }
}
