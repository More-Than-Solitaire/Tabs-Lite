package com.gbros.tabslite

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.NoAccountAuth
import com.gbros.tabslite.data.NoAccountFunctions
import com.gbros.tabslite.data.NoEntitlements
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.cast.BridgedLineServer
import com.gbros.tabslite.data.cast.LanCastReceiverTransport
import com.gbros.tabslite.data.cast.LineServerBridge
import com.gbros.tabslite.data.create
import com.gbros.tabslite.data.proxy.ProxyRemotePlaylistStore
import com.gbros.tabslite.data.proxy.ProxyTabsBackend
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.FeedbackSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import platform.Foundation.NSCachesDirectory

/**
 * The Apple TV app's container; call once, at app start. It has no accounts, so it reads public tabs through
 * tabslite.com's API and needs no Firebase. Phones cast to it through [server].
 */
fun createTvAppContainer(server: LineServerBridge): AppContainer = AppContainer(
    edition = Edition.FOSS,
    database = AppDatabase.create(NSCachesDirectory),
    backend = ProxyTabsBackend(),
    auth = NoAccountAuth,
    googleSignIn = NoGoogleSignIn,
    entitlements = NoEntitlements,
    accountFunctions = NoAccountFunctions,
    purchases = { NoProPurchases },
    remotePlaylists = ProxyRemotePlaylistStore(),
    documents = NoDocuments,
    tabPdfWriter = { _, _, _ -> ByteArray(0) },
    feedback = FeedbackSender { _, _ -> false },
    newAudioInput = { NoMicrophone },
    newAudioOutput = { NoSpeaker },
    compactDatabase = {},
    castReceiverTransport = LanCastReceiverTransport(BridgedLineServer(server), CoroutineScope(SupervisorJob() + Dispatchers.Default)),
)

/** An Apple TV has no files to pick */
private object NoDocuments : DocumentFiles {
    override fun readText(document: String): String? = null
    override fun write(document: String, bytes: ByteArray) = Unit
    override fun delete(document: String) = Unit
}

/** An Apple TV has no microphone: nothing is ever heard */
private object NoMicrophone : AudioInput {
    override val sampleRate = 44_100
    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = emptyFlow()
}

/** The Apple TV app plays no sound */
private object NoSpeaker : AudioOutput {
    override fun play(samples: FloatArray, sampleRate: Int) = Unit
    override fun stop() = Unit
}
