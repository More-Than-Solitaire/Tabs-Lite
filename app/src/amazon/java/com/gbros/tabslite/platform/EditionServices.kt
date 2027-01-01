package com.gbros.tabslite.platform

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.gbros.tabslite.AppPlatform
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoPasskeys
import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.NoStoreReview
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.NoPushNotifications
import com.gbros.tabslite.data.PushNotifications
import com.gbros.tabslite.data.StoreReview
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.LanCastReceiverTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.cast.SavedTvs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map

/**
 * What the full edition for Fire TV (Amazon Appstore) is built with: Firestore and the backend's functions, Firebase
 * accounts and Sentry, without what needs Google Play. The other flavors' files of the same name have the same API.
 */
object EditionServices : FirebaseEditionServices() {
    /** Always a Fire TV, the only device this flavor is for */
    fun platform(context: Context): AppPlatform = AppPlatform.FIRE_TV

    /** None: a TV signs in with a code approved on a phone */
    fun googleSignIn(context: Context): GoogleSignIn = NoGoogleSignIn

    /** No passkeys: a TV signs in with a code */
    fun passkeys(context: Context): Passkeys = NoPasskeys

    /** None: Pro is bought elsewhere, and being cast to doesn't need it */
    fun purchases(context: Context, scope: CoroutineScope): ProPurchases = NoProPurchases

    /** None: the review sheet is Google Play's */
    fun storeReview(context: Context): StoreReview = NoStoreReview

    /** None: Firebase Cloud Messaging needs Google Play services */
    fun pushNotifications(context: Context): PushNotifications = NoPushNotifications

    /** None: this app is the TV */
    fun castTransport(context: Context, savedTvs: SavedTvs): CastTransport = NoCastTransport

    /** The link to the phone that casts, which ends when the app leaves the screen */
    fun castReceiverTransport(context: Context): CastReceiverTransport = LanCastReceiverTransport(
        SocketLineServer(ProcessLifecycleOwner.get().lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }),
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    /** Nothing: a TV is cast to */
    @Composable
    fun CastButton(modifier: Modifier = Modifier) = Unit
}
