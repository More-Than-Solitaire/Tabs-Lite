package com.gbros.tabslite.platform

import android.app.Application
import android.content.Context
import androidx.navigation.NavController
import com.gbros.tabslite.AppPlatform
import com.gbros.tabslite.Edition
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.NoCastReceiverTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.cast.SavedTvs
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.NoAccountAuth
import com.gbros.tabslite.data.NoAccountFunctions
import com.gbros.tabslite.data.NoEntitlements
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoPasskeys
import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.NoSponsorships
import com.gbros.tabslite.data.NoStoreReview
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SponsorshipSource
import com.gbros.tabslite.data.NoPushNotifications
import com.gbros.tabslite.data.PushNotifications
import com.gbros.tabslite.data.StoreReview
import com.gbros.tabslite.data.proxy.ProxyRemotePlaylistStore
import com.gbros.tabslite.data.proxy.ProxyTabsBackend
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemoteItemStore
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.RemoteSettings
import com.gbros.tabslite.data.ChordFollowRecordingStore
import com.gbros.tabslite.utilities.TabsBackend
import kotlinx.coroutines.CoroutineScope

/**
 * What the foss edition is built with: public data and search through tabslite.com's API, no accounts,
 * error reports or metrics. The full flavor's file of the same name has the same API, so `main` builds with either.
 */
object EditionServices {
    /** This build's edition */
    val edition = Edition.FOSS

    /** Only used in usage metrics, which this edition doesn't send, so a TV isn't told apart */
    fun platform(context: Context): AppPlatform = AppPlatform.ANDROID

    /** The [TabsBackend], on tabslite.com's API */
    val backend: TabsBackend by lazy { ProxyTabsBackend() }

    /** None: this edition has no accounts */
    fun auth(context: Context): AccountAuth = NoAccountAuth

    /** None: this edition has no accounts */
    fun googleSignIn(context: Context): GoogleSignIn = NoGoogleSignIn

    /** No accounts, so no passkeys */
    fun passkeys(context: Context): Passkeys = NoPasskeys

    /** None: this edition has no Pro */
    fun entitlements(): EntitlementSource = NoEntitlements

    /** Nobody sponsors Pro in an edition without it */
    fun sponsorships(): SponsorshipSource = NoSponsorships

    /** None: this edition has no accounts */
    fun accountFunctions(): AccountFunctions = NoAccountFunctions

    /** None: this edition has no Pro */
    fun purchases(context: Context, scope: CoroutineScope): ProPurchases = NoProPurchases

    /** Playlists shared with a link, read through tabslite.com's API */
    fun remotePlaylists(): RemotePlaylistStore = ProxyRemotePlaylistStore()

    /** None: without accounts, tags stay on the device */
    fun remoteTags(): RemoteItemStore? = null

    /** None, as for tags */
    fun remoteSavedSearches(): RemoteItemStore? = null

    /** None: this edition has no Firebase, so it records nothing */
    fun remoteSettings(): RemoteSettings = RemoteSettings.None

    /** None: rating needs an account, and this edition isn't in Google Play */
    fun storeReview(context: Context): StoreReview = NoStoreReview

    /** None: Firebase Cloud Messaging needs Google Play services */
    fun pushNotifications(context: Context): PushNotifications = NoPushNotifications

    /** Nowhere: this edition records nothing */
    fun recordingStore(): ChordFollowRecordingStore = ChordFollowRecordingStore.None

    /** Casting needs Google's Cast SDK, which this edition doesn't have */
    fun castTransport(context: Context, savedTvs: SavedTvs): CastTransport = NoCastTransport

    /** None: casting needs Google's Cast SDK, which this edition doesn't have */
    fun castReceiverTransport(context: Context): CastReceiverTransport = NoCastReceiverTransport

    /** Nothing: this edition can't cast */
    @Composable
    fun CastButton(modifier: Modifier = Modifier) = Unit

    /**
     * Nothing to send with: in this edition the screens open an email to support instead of the
     * feedback form
     */
    fun feedback(): FeedbackSender = FeedbackSender { _, _ ->
        AppLog.w(TAG, "Feedback can't be sent in the foss edition")
        false
    }

    /**
     * Nothing to do: nothing is cached on the device's storage but the app's database
     */
    fun keepCacheInMemory() = Unit

    /**
     * Nothing to do: this edition sends no error reports or metrics
     */
    fun initDiagnostics(app: Application) = Unit

    /**
     * Nothing to do: there's no performance tracing
     */
    fun reportFullyDisplayed() = Unit

    /**
     * Nothing to do: screens aren't reported
     */
    fun trackScreens(navController: NavController): () -> Unit = {}

    /** The log tag */
    private const val TAG = "EditionServices"
}
