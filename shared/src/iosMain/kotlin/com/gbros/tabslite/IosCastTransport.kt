package com.gbros.tabslite

import com.gbros.tabslite.data.cast.BridgedCastTransport
import com.gbros.tabslite.data.cast.BridgedPeerChannelFactory
import com.gbros.tabslite.data.cast.CastBridge
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.CompositeCastTransport
import com.gbros.tabslite.data.cast.PeerConnectionBridgeFactory
import com.gbros.tabslite.data.cast.WebRtcCastTransport
import com.gbros.tabslite.data.firebase.FirestoreBridge
import com.gbros.tabslite.data.firebase.FirestoreCastSignaling
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The phone's link to a TV: Google Cast to the Tabs Lite TV app, or WebRTC to a TV browser showing tabslite.com/tv/cast.
 * Fire TVs and Rokus aren't found, as iOS only lets apps with Apple's multicast entitlement search for them.
 */
fun createIosCastTransport(
    googleCast: CastBridge,
    peers: PeerConnectionBridgeFactory,
    firestore: FirestoreBridge,
    signedInUid: () -> String?,
): CastTransport {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    return CompositeCastTransport(
        listOf(
            BridgedCastTransport(googleCast),
            WebRtcCastTransport(FirestoreCastSignaling(firestore, signedInUid), BridgedPeerChannelFactory(peers), scope),
        ),
        scope,
    )
}
