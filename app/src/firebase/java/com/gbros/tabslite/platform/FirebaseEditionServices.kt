package com.gbros.tabslite.platform

import android.app.Application
import android.content.Context
import androidx.navigation.NavController
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.ChordFollowRecordingStore
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.firebase.BridgedAccountFunctions
import com.gbros.tabslite.data.firebase.BridgedEntitlementSource
import com.gbros.tabslite.data.SponsorshipSource
import com.gbros.tabslite.data.firebase.BridgedRemotePlaylistStore
import com.gbros.tabslite.data.firebase.BridgedRemoteSavedSearchStore
import com.gbros.tabslite.data.firebase.BridgedRemoteTagStore
import com.gbros.tabslite.data.firebase.BridgedSponsorshipSource
import com.gbros.tabslite.data.firebase.BridgedTabsBackend
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemoteSavedSearchStore
import com.gbros.tabslite.data.sync.RemoteTagStore
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.RemoteSettings
import com.gbros.tabslite.utilities.SentryFeedback
import com.gbros.tabslite.utilities.TabsBackend
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

/** What the full edition is built with whatever store it's for: Firestore and the backend's functions, Firebase accounts and Sentry */
abstract class FirebaseEditionServices {
    /** This build's edition */
    val edition = Edition.FULL

    /** Runs the Firestore queries and writes the shared code builds, with the Firebase SDK */
    protected val firestore = FirebaseFirestoreBridge()

    /** Calls the backend's functions for the shared code, with the Firebase SDK */
    private val functions = FirebaseFunctionsBridge()

    /** The [TabsBackend], on Firestore, the backend's functions and tabslite.com's search API */
    val backend: TabsBackend by lazy { BridgedTabsBackend(firestore, functions, signedInUid = { Firebase.auth.currentUser?.uid }) }

    /** Accounts on Firebase Auth */
    fun auth(context: Context): AccountAuth = FirebaseAccountAuth(context)

    /** The account's Pro status, from Firestore */
    fun entitlements(): EntitlementSource = BridgedEntitlementSource(firestore)

    /** Who sponsors Pro for everyone, from Firestore */
    fun sponsorships(): SponsorshipSource = BridgedSponsorshipSource(firestore)

    /** The backend's account functions (linking purchases, deleting the account, TV sign-in) */
    fun accountFunctions(): AccountFunctions = BridgedAccountFunctions(functions)

    /** Synced and shared playlists, in Firestore */
    fun remotePlaylists(): RemotePlaylistStore = BridgedRemotePlaylistStore(firestore)

    /** The account's tags in Firestore */
    fun remoteTags(): RemoteTagStore = BridgedRemoteTagStore(firestore)

    /** The account's saved searches in Firestore */
    fun remoteSavedSearches(): RemoteSavedSearchStore = BridgedRemoteSavedSearchStore(firestore)

    /** Firebase Remote Config, such as how many chord following sessions are recorded */
    fun remoteSettings(): RemoteSettings = FirebaseRemoteSettings()

    /** Cloud Storage for Firebase's default bucket */
    fun recordingStore(): ChordFollowRecordingStore = FirebaseStorageRecordingStore()

    /**
     * Feedback goes to Sentry's User Feedback
     */
    fun feedback(): FeedbackSender = SentryFeedback

    /**
     * Keep the backend's cache in memory instead of on the device's storage, which is full. Called
     * before anything uses Firestore.
     */
    fun keepCacheInMemory() = firestore.keepCacheInMemory()

    /**
     * Start Sentry, and send error reports, metrics and StrictMode violations to it
     */
    fun initDiagnostics(app: Application) = SentryDiagnostics.start(app)

    /**
     * Tell Sentry the screen that's starting is fully shown, ending its time to full display
     */
    fun reportFullyDisplayed() = SentryDiagnostics.reportFullyDisplayed()

    /**
     * Report [navController]'s screen changes until the returned function is called
     */
    fun trackScreens(navController: NavController): () -> Unit = SentryDiagnostics.trackScreens(navController)
}
