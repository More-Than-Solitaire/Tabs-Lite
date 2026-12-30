package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.RatingResult
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/** Something a signed out user asked for that needs a free account, done by [AccountActions] once they've signed in */
@Serializable
sealed interface AccountAction {
    /** Rates the tab [stars] (1-5) */
    @Serializable @SerialName("rate")
    data class RateTab(val tabId: String, val stars: Int) : AccountAction

    /** Turns Smart Scroll on */
    @Serializable @SerialName("smart_scroll")
    data object UseSmartScroll : AccountAction
}

/**
 * Remembers what the user was doing when they were asked to sign in, and does it once they have. It's saved on the device,
 * since an emailed sign-in link can open the app in a new process, with the screen that asked gone.
 */
class AccountActions(
    /** Where the action is saved */
    private val dataAccess: DataAccess,
    /** Who is signed in */
    private val account: AccountRepository,
    /** Rates tabs */
    private val tabs: TabRepository,
    /** Turns Smart Scroll on */
    private val settings: SettingsRepository,
    /** Runs the actions, whichever screen is open */
    private val scope: CoroutineScope,
    /** The time [KEEP_FOR] is counted on */
    private val clock: Clock = Clock.System,
) {
    /** An [action] and when it was asked for, in epoch milliseconds, as it's saved */
    @Serializable
    private data class Asked(val action: AccountAction, val atMs: Long)

    /** How a [AccountAction.RateTab] went: [result], or null if it couldn't be saved */
    class Rated(val action: AccountAction.RateTab, val result: RatingResult?)

    /** The action waiting for the user to sign in, or being done now that they have; null for none */
    private val asked = MutableStateFlow<Asked?>(null)

    /** What's waiting for the user to sign in, or being done now that they have; null for none */
    val pending: Flow<AccountAction?> = asked.map { it?.action }.distinctUntilChanged()

    /** Backs [ratings] */
    private val _ratings = MutableSharedFlow<Rated>(extraBufferCapacity = 8)

    /** Each rating given while signed out, once it was sent, for the tab's screen to show */
    val ratings: SharedFlow<Rated> = _ratings.asSharedFlow()

    /** Starts doing what's asked for as soon as someone is signed in, beginning with what was saved before the app was stopped */
    fun start() {
        scope.launch {
            var saved = load()
            // not over something asked for since
            asked.compareAndSet(null, saved)
            launch {
                asked.collect {
                    if (it != saved) save(it)
                    saved = it
                }
            }
            combine(asked, account.signedInUid) { asked, uid -> asked.takeIf { uid != null } }.collect { ready ->
                if (ready == null) return@collect
                if (!ready.isExpired()) run(ready.action)
                asked.compareAndSet(ready, null)
            }
        }
    }

    /** Does [action] once someone is signed in, in place of anything else still waiting */
    fun ask(action: AccountAction) {
        asked.value = Asked(action, clock.now().toEpochMilliseconds())
    }

    /** Forgets what's waiting, unless someone has signed in and it's being done */
    fun cancel() {
        if (account.signedInUid.value == null) asked.value = null
    }

    /** Does [action] for the signed in user */
    private suspend fun run(action: AccountAction) {
        when (action) {
            is AccountAction.RateTab -> {
                val result = try {
                    // the store's review sheet right after signing in would be one popup too many, so it waits for another rating
                    tabs.rateTab(action.tabId, action.stars, canAskForReview = false)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    AppLog.w(TAG, "Couldn't rate tab ${action.tabId} after signing in", ex)
                    null
                }
                _ratings.emit(Rated(action, result))
            }
            AccountAction.UseSmartScroll -> {
                settings.setAutoscrollMode(AutoscrollMode.FollowChords)
                UsageMetrics.tabAutoscrollModeChanged(AutoscrollMode.FollowChords)
            }
        }
    }

    /** Whether it's too old to still be what the user is signing in for */
    private fun Asked.isExpired(): Boolean = clock.now().toEpochMilliseconds() - atMs > KEEP_FOR.inWholeMilliseconds

    /** What was saved, or null if there's nothing or it's too old */
    private suspend fun load(): Asked? {
        val saved = dataAccess.getPreferenceValue(Preference.PENDING_ACCOUNT_ACTION)?.ifBlank { null } ?: return null
        return try {
            Json.decodeFromString(Asked.serializer(), saved).takeUnless { it.isExpired() }
        } catch (ex: SerializationException) {
            AppLog.w(TAG, "Couldn't read what was waiting for a sign-in", ex)
            null
        }
    }

    /** Saves [asked], or forgets what was saved if it's null */
    private suspend fun save(asked: Asked?) {
        if (asked == null) dataAccess.deletePreference(Preference.PENDING_ACCOUNT_ACTION)
        else dataAccess.upsert(Preference(Preference.PENDING_ACCOUNT_ACTION, Json.encodeToString(Asked.serializer(), asked)))
    }

    private companion object {
        /** How long an action waits for the user to sign in: as long as an emailed sign-in link works */
        val KEEP_FOR = 6.hours
    }
}
