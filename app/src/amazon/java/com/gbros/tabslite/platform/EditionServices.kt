package com.gbros.tabslite.platform

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.NoStoreReview
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.StoreReview
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.cast.SavedTvs
import com.gbros.tabslite.data.cast.WebRtcCastReceiverTransport
import com.gbros.tabslite.data.firebase.FirestoreCastAnswerSignaling
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * What the full edition for Fire TV (Amazon Appstore) is built with: Firestore and the backend's functions, Firebase
 * accounts and Sentry, without what needs Google Play. The other flavors' files of the same name have the same API.
 */
object EditionServices : FirebaseEditionServices() {
    /** None: a TV signs in with a code approved on a phone */
    fun googleSignIn(context: Context): GoogleSignIn = NoGoogleSignIn

    /** None: Pro is bought elsewhere, and being cast to doesn't need it */
    fun purchases(context: Context, scope: CoroutineScope): ProPurchases = NoProPurchases

    /** None: the review sheet is Google Play's */
    fun storeReview(context: Context): StoreReview = NoStoreReview

    /** None: this app is the TV */
    fun castTransport(context: Context, savedTvs: SavedTvs): CastTransport = NoCastTransport

    /** The link to the phone that launched the app over DIAL, which ends when the app leaves the screen */
    fun castReceiverTransport(context: Context): CastReceiverTransport {
        val firebase = CastSignalingFirebase(context)
        val transport = WebRtcCastReceiverTransport(
            FirestoreCastAnswerSignaling(FirebaseFirestoreBridge(firebase::firestore), firebase::signIn),
            WebRtcPeerChannelFactory(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) = transport.close()
        })
        return transport
    }

    /** Nothing: a TV is cast to */
    @Composable
    fun CastButton(modifier: Modifier = Modifier) = Unit

    /** What the phone that launched the app over DIAL sent with it, or null if [intent] isn't from Fire TV's DIAL service */
    fun castLaunchPayload(intent: Intent): String? = intent.getStringExtra("com.amazon.extra.DIAL_PARAM")
}
