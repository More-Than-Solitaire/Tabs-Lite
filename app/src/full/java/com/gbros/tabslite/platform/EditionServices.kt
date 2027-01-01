package com.gbros.tabslite.platform

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.gbros.tabslite.AppPlatform
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.PushNotifications
import com.gbros.tabslite.data.StoreReview
import com.gbros.tabslite.data.cast.AppleTvs
import com.gbros.tabslite.data.cast.CastDeviceKind
import com.gbros.tabslite.data.cast.CastReceiverTransport
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.CompositeCastTransport
import com.gbros.tabslite.data.cast.DialTvs
import com.gbros.tabslite.data.cast.LanCastTransport
import com.gbros.tabslite.data.cast.LaunchedTvs
import com.gbros.tabslite.data.cast.NoCastReceiverTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.cast.SavedTvs
import com.gbros.tabslite.data.cast.WebRtcCastTransport
import com.gbros.tabslite.data.firebase.FirestoreCastSignaling
import com.gbros.tabslite.ui.cast.CastPickerButton
import com.gbros.tabslite.utilities.isTelevision
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.morethansolitaire.tinywebrtc.TinyWebRtc

/**
 * What the full edition is built with: Firestore and the backend's functions, Firebase accounts, Google sign-in,
 * Play Billing and Sentry. The foss flavor's file of the same name has the same API, so `main` builds with either.
 */
object EditionServices : FirebaseEditionServices() {
    /** Whether this is a phone or tablet, or a TV */
    fun platform(context: Context): AppPlatform = if (context.isTelevision()) AppPlatform.ANDROID_TV else AppPlatform.ANDROID

    /** Google sign-in through Credential Manager */
    fun googleSignIn(context: Context): GoogleSignIn = CredentialManagerGoogleSignIn(context)

    /** Passkeys through Credential Manager */
    fun passkeys(context: Context): Passkeys = CredentialManagerPasskeys(context)

    /** Pro purchases through Play Billing, whose work runs in [scope] */
    fun purchases(context: Context, scope: CoroutineScope): ProPurchases = PlayBillingPurchases(context, scope)

    /** Google Play's in-app review sheet */
    fun storeReview(context: Context): StoreReview = PlayStoreReview(context)

    /** Push notifications through Firebase Cloud Messaging */
    fun pushNotifications(context: Context): PushNotifications = FirebasePushNotifications(context)

    /**
     * The phone's link to a TV, with Google Cast, WebRTC (TV browsers) or a plain connection (Fire TV, Roku, and Apple TV, whose
     * TVs cast to are kept in [savedTvs]). A TV has none: it's the other end.
     */
    fun castTransport(context: Context, savedTvs: SavedTvs): CastTransport {
        if (context.isTelevision()) return NoCastTransport
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val signaling = FirestoreCastSignaling(firestore, signedInUid = { Firebase.auth.currentUser?.uid })
        val tvs = DialTvs(DialDiscovery(context), ::dialHttpClient, scope)
        val connector = SocketLineConnector(context)
        val webRtc = TinyWebRtc(context)
        return CompositeCastTransport(
            listOfNotNull(
                GoogleCastTransport(context),
                if (webRtc.isSupported) WebRtcCastTransport(signaling, TinyWebRtcPeerChannelFactory(webRtc), scope) else null,
                LanCastTransport(LaunchedTvs(tvs, CastDeviceKind.DIAL, scope, searches = true), connector, scope),
                LanCastTransport(LaunchedTvs(tvs, CastDeviceKind.ROKU, scope, searches = false), connector, scope),
                LanCastTransport(AppleTvs(NsdBonjourSearch(context), savedTvs, scope), connector, scope),
            ),
            scope,
        )
    }

    /**
     * The TV app's link to a phone remote. A phone has none.
     */
    fun castReceiverTransport(context: Context): CastReceiverTransport =
        if (context.isTelevision()) GoogleCastReceiverTransport(context) else NoCastReceiverTransport

    /**
     * The Cast button, whose picker lists the TVs, connects to a TV browser's code, and stops casting
     */
    @Composable
    fun CastButton(modifier: Modifier = Modifier) = CastPickerButton(modifier)
}
