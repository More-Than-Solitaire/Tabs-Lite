package com.gbros.tabslite

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.BackupStorage
import com.gbros.tabslite.data.DatabaseBackup
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.cast.BridgedLineServer
import com.gbros.tabslite.data.cast.LanCastReceiverTransport
import com.gbros.tabslite.data.cast.LineServerBridge
import com.gbros.tabslite.data.create
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemoteItemStore
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.MetricsSink
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSUserDefaults

/**
 * The [AppContainer] of the Apple TV app; call once, at app start. Phones cast to it through [server]. A null
 * [errorReporter] only logs. [purchases] is null in [Edition.FREE], which has no Pro to buy.
 */
fun createTvAppContainer(
    edition: Edition,
    server: LineServerBridge,
    backend: TabsBackend,
    auth: AccountAuth,
    entitlements: EntitlementSource,
    accountFunctions: AccountFunctions,
    purchases: ProPurchases?,
    remotePlaylists: RemotePlaylistStore,
    remoteTags: RemoteItemStore,
    feedback: FeedbackSender,
    errorReporter: ErrorReporter?,
    metrics: MetricsSink?,
): AppContainer {
    errorReporter?.let { ErrorReports.reporter = it }
    metrics?.let { UsageMetrics.sink = it }
    return TvAppContainer(edition, server, backend, auth, entitlements, accountFunctions, purchases, remotePlaylists, remoteTags, feedback)
}

/** The system may empty the folder the database is in, so [DatabaseBackup] keeps a copy of the user's data. */
private class TvAppContainer(
    edition: Edition,
    server: LineServerBridge,
    backend: TabsBackend,
    auth: AccountAuth,
    entitlements: EntitlementSource,
    accountFunctions: AccountFunctions,
    purchases: ProPurchases?,
    remotePlaylists: RemotePlaylistStore,
    remoteTags: RemoteItemStore,
    feedback: FeedbackSender,
) : AppContainer(
    edition = edition,
    platform = AppPlatform.APPLE_TV,
    database = AppDatabase.create(NSCachesDirectory),
    backend = backend,
    auth = auth,
    // an Apple TV signs in with a code
    googleSignIn = NoGoogleSignIn,
    entitlements = entitlements,
    accountFunctions = accountFunctions,
    purchases = { purchases ?: NoProPurchases },
    remotePlaylists = remotePlaylists,
    remoteTags = remoteTags,
    remoteSavedSearches = null,
    documents = NoDocuments,
    tabPdfWriter = { _, _, _ -> ByteArray(0) },
    feedback = feedback,
    newAudioInput = { NoMicrophone },
    newAudioOutput = { NoSpeaker },
    compactDatabase = {},
    castReceiverTransport = LanCastReceiverTransport(BridgedLineServer(server), CoroutineScope(SupervisorJob() + Dispatchers.Default)),
) {
    /** The copy of the user's data */
    private val backup = DatabaseBackup(database.dataAccess(), UserDefaultsBackupStorage())

    /** Restores the user's data first: the default rows and sync would take an emptied database for the real one */
    override fun startWork() {
        appScope.launch {
            backup.restoreIfEmptied()
            super.startWork()
            backup.keepUpdated()
        }
    }

    override fun onAppBackground() {
        super.onAppBackground()
        // the system may stop the app before a change has settled
        appScope.launch { backup.update() }
    }
}

/** The app's defaults, the only place tvOS keeps for good (500 KB at most) */
internal class UserDefaultsBackupStorage(
    /** The key the text is saved under */
    private val key: String = "databaseBackup",
) : BackupStorage {
    override fun read(): String? = NSUserDefaults.standardUserDefaults.stringForKey(key)

    override fun write(text: String) = NSUserDefaults.standardUserDefaults.setObject(text, key)
}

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
