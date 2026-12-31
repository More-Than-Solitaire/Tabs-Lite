package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds

/** Whether this device is told about the moderators' answers */
enum class ReviewPushStatus {
    /** This build or device has no push notifications */
    Unavailable,
    Off,
    On,

    /** The system doesn't show the app's notifications, whether or not the user wants these */
    Blocked,
}

/**
 * Telling the user what moderators answered about their tabs and fixes: on this device with push notifications, which
 * are off until they turn them on, and by email, which is on until they turn it off.
 */
class ReviewNotificationRepository(
    /** Whether the user turned the notifications on */
    private val settings: SettingsRepository,
    /** Remembers the installation ID the backend was given */
    private val dataAccess: DataAccess,
    /** Where the email choice is read */
    private val backend: TabsBackend,
    /** Registers this device and saves the email choice */
    private val functions: AccountFunctions,
    /** This device's notifications */
    private val push: PushNotifications,
    /** The signed in user straight from the account service, which knows it in a process that a push message started too */
    private val currentUser: StateFlow<AccountUser?>,
    /** For work that outlives the screens */
    private val scope: CoroutineScope,
    /** What this build runs on, for the usage metrics */
    private val platformName: String,
    /** Whether anything can be submitted here, so there are answers to be told about */
    val showsReviews: Boolean,
) {
    /** The signed in user's ID, or null */
    private val uid: String? get() = currentUser.value?.uid

    /** What [PushNotifications.permission] last said */
    private val permission = MutableStateFlow(PushPermission.NeedsAsking)

    /** Whether this device is told about answers; one that has to be asked for permission first is [ReviewPushStatus.Off] */
    val status: StateFlow<ReviewPushStatus> = combine(settings.observe { it.reviewNotifications }, permission) { on, permission ->
        when {
            !push.available -> ReviewPushStatus.Unavailable
            permission == PushPermission.Blocked -> ReviewPushStatus.Blocked
            on && permission == PushPermission.Allowed -> ReviewPushStatus.On
            else -> ReviewPushStatus.Off
        }
    }.stateIn(scope, SharingStarted.Eagerly, ReviewPushStatus.Unavailable)

    /** The account the device was last registered for, or is being; null to register again when the app next comes to the foreground */
    @Volatile
    private var registeredFor: String? = null

    /** Whether the user just turned the notifications on, and hasn't been counted in the usage metrics yet */
    @Volatile
    private var isOptingIn = false

    /** From when the account starts signing out until it has, while the device mustn't be registered to it again */
    @Volatile
    private var isSigningOut = false

    /** Makes the calls about this device run one at a time, so the last one asked for is the one that counts */
    private val deviceCalls = Mutex()

    /** Registers the device whenever an account signs in while the notifications are on, which each start of the app counts as */
    fun start() {
        if (!push.available) return
        scope.launch {
            permission.value = push.permission()
            var previous: String? = null
            currentUser.map { it?.uid }.distinctUntilChanged().collect { uid ->
                isSigningOut = false
                registeredFor = null
                when {
                    uid == null -> if (previous != null) stopOnDevice()
                    settings.current().reviewNotifications -> register()
                    else -> forgetDevice() // turned off while offline
                }
                previous = uid
            }
        }
    }

    /** Checks whether the system's settings changed, and registers the device if it couldn't be before */
    fun onAppForeground() {
        if (!push.available) return
        scope.launch {
            permission.value = push.permission()
            if (registeredFor != uid) register()
        }
    }

    /** Turns the notifications on, once the user has allowed them; if they're blocked, they start when the system's settings allow them */
    fun turnOn() {
        if (!push.available) return
        scope.launch {
            isOptingIn = true
            settings.setReviewNotifications(true)
            permission.value = push.permission()
            register()
        }
    }

    /** The user wanted the notifications but didn't allow the app to show any */
    fun onPermissionDenied() {
        UsageMetrics.reviewNotificationsOptIn(platformName, UsageMetrics.OptInOutcome.DENIED)
        scope.launch { permission.value = push.permission() }
    }

    /** Turns the notifications off on this device */
    fun turnOff() {
        scope.launch {
            isOptingIn = false
            registeredFor = null
            settings.setReviewNotifications(false)
            forgetDevice()
            stopOnDevice()
        }
    }

    /** Asks the push service to register the device, if it should be; [onDeviceRegistered] does the rest */
    private suspend fun register() {
        val uid = uid ?: return
        if (isSigningOut || !settings.current().reviewNotifications || push.permission() != PushPermission.Allowed) return
        registeredFor = uid
        try {
            push.register()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            onRegisterFailed(ex)
        }
    }

    /** The push service registered this device as [installationId], maybe a new one: tells the backend it's the signed in account's */
    suspend fun onDeviceRegistered(installationId: String) = deviceCalls.withLock {
        // before anything can fail: signing out has to know which device to take away
        dataAccess.upsert(Preference(Preference.PUSH_DEVICE, installationId))
        val uid = uid
        if (uid == null || isSigningOut || !settings.current().reviewNotifications) return@withLock
        try {
            functions.registerPushDevice(installationId)
            registeredFor = uid
            countOptIn(UsageMetrics.OptInOutcome.GRANTED)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            onRegisterFailed(ex)
        }
    }

    /** The device isn't registered: tried again when the app next comes to the foreground */
    private fun onRegisterFailed(ex: Exception) {
        registeredFor = null
        countOptIn(UsageMetrics.OptInOutcome.FAILED)
        ErrorReports.unexpected(TAG, "Couldn't register for review notifications", ex, "review_notifications.register")
    }

    /** Counts how turning the notifications on went, once each time the user does */
    private fun countOptIn(outcome: UsageMetrics.OptInOutcome) {
        if (!isOptingIn) return
        isOptingIn = false
        UsageMetrics.reviewNotificationsOptIn(platformName, outcome)
    }

    /**
     * Call before the account signs out, since only it can take its device away. Waits [SIGN_OUT_TIMEOUT] at most: if it
     * can't be reached, [isForThisDevice] leaves out what's still sent here for the account.
     */
    suspend fun onSigningOut() {
        if (!push.available) return
        isSigningOut = true
        withTimeoutOrNull(SIGN_OUT_TIMEOUT) { forgetDevice() }
    }

    /** Takes this device away from the signed in account, if the backend may know it; one that's left is tried again on the next start */
    private suspend fun forgetDevice() = deviceCalls.withLock {
        val device = dataAccess.getPreferenceValue(Preference.PUSH_DEVICE) ?: return@withLock
        try {
            functions.unregisterPushDevice(device)
            dataAccess.deletePreference(Preference.PUSH_DEVICE)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            ErrorReports.unexpected(TAG, "Couldn't stop review notifications", ex, "review_notifications.unregister")
        }
    }

    /** Stops push messages arriving here at all */
    private suspend fun stopOnDevice() {
        try {
            push.unregister()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // offline: what still arrives is left out by isForThisDevice
            AppLog.i(TAG, "Couldn't stop push messages", ex)
        }
    }

    /** Whether to show a push message sent to the account [recipientUid]: only while it's signed in and the notifications are on */
    suspend fun isForThisDevice(recipientUid: String): Boolean {
        // null at first if the message started the app and the session isn't restored yet
        val user = withTimeoutOrNull(SESSION_TIMEOUT) { currentUser.first { it != null } }
        return user?.uid == recipientUid && settings.current().reviewNotifications
    }

    /** The email choice last read or saved, and whose it is */
    private val loadedEmails = MutableStateFlow<Pair<String, Boolean>?>(null)

    /** Makes reading and saving the email choice run one at a time, so a slow read doesn't undo a change */
    private val emailCalls = Mutex()

    /** Whether the signed in user gets an email about answers; null until [refreshReviewEmails] has found out */
    val reviewEmails: Flow<Boolean?> = combine(loadedEmails, currentUser) { loaded, user ->
        loaded?.takeIf { it.first == user?.uid }?.second
    }.distinctUntilChanged()

    /** Reads the email choice again, which can change on the website or from an email */
    fun refreshReviewEmails() {
        if (!showsReviews) return
        scope.launch {
            emailCalls.withLock {
                val uid = uid ?: return@withLock
                try {
                    loadedEmails.value = uid to backend.fetchReviewEmails(uid)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    ErrorReports.unexpected(TAG, "Couldn't read whether review emails are on", ex, "review_notifications.emails")
                }
            }
        }
    }

    /** Turns the emails on or off; returns whether that worked. [reviewEmails] shows the choice meanwhile, and goes back if it didn't. */
    suspend fun setReviewEmails(on: Boolean): Boolean = emailCalls.withLock {
        val uid = uid ?: return@withLock false
        val before = loadedEmails.value
        loadedEmails.value = uid to on
        try {
            functions.setReviewEmails(on)
            true
        } catch (ex: CancellationException) {
            loadedEmails.value = before
            throw ex
        } catch (ex: Exception) {
            loadedEmails.value = before
            ErrorReports.unexpected(TAG, "Couldn't save whether review emails are on", ex, "review_notifications.emails")
            false
        }
    }

    companion object {
        /** How long signing out waits for the backend */
        val SIGN_OUT_TIMEOUT = 3.seconds

        /** How long a push message waits for the session to be restored; Android gives it about 20 seconds in all */
        val SESSION_TIMEOUT = 5.seconds
    }
}
