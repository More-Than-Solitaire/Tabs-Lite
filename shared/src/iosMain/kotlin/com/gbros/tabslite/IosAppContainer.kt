package com.gbros.tabslite

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.NoAccountAuth
import com.gbros.tabslite.data.NoAccountFunctions
import com.gbros.tabslite.data.NoEntitlements
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.create
import com.gbros.tabslite.data.proxy.ProxyRemotePlaylistStore
import com.gbros.tabslite.data.proxy.ProxyTabsBackend
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.MetricsSink
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CoroutineScope

/** Call once, at app start. A null [errorReporter] only logs. */
fun createIosAppContainer(
    backend: TabsBackend,
    auth: AccountAuth,
    googleSignIn: GoogleSignIn,
    entitlements: EntitlementSource,
    accountFunctions: AccountFunctions,
    purchases: (CoroutineScope) -> ProPurchases,
    remotePlaylists: RemotePlaylistStore,
    documents: DocumentFiles,
    tabPdfWriter: TabPdfWriter,
    feedback: FeedbackSender,
    newAudioInput: () -> AudioInput,
    newAudioOutput: () -> AudioOutput,
    errorReporter: ErrorReporter?,
    metrics: MetricsSink?,
    castTransport: CastTransport,
): AppContainer {
    errorReporter?.let { ErrorReports.reporter = it }
    metrics?.let { UsageMetrics.sink = it }
    return AppContainer(
        edition = Edition.FULL,
        database = AppDatabase.create(),
        backend = backend,
        auth = auth,
        googleSignIn = googleSignIn,
        entitlements = entitlements,
        accountFunctions = accountFunctions,
        purchases = purchases,
        remotePlaylists = remotePlaylists,
        documents = documents,
        tabPdfWriter = tabPdfWriter,
        feedback = feedback,
        newAudioInput = newAudioInput,
        newAudioOutput = newAudioOutput,
        // the Android app clears cached tabs when storage is low; iOS doesn't (yet)
        compactDatabase = {},
        castTransport = castTransport,
    )
}

/**
 * Call once, at app start. This edition's screens send feedback as an email instead of through
 * [feedback] ([com.gbros.tabslite.ui.home.HomeUiState.sendsFeedbackByEmail]).
 */
fun createIosFossAppContainer(
    documents: DocumentFiles,
    tabPdfWriter: TabPdfWriter,
    feedback: FeedbackSender,
    newAudioInput: () -> AudioInput,
    newAudioOutput: () -> AudioOutput,
): AppContainer = AppContainer(
    edition = Edition.FOSS,
    database = AppDatabase.create(),
    backend = ProxyTabsBackend(),
    auth = NoAccountAuth,
    googleSignIn = NoGoogleSignIn,
    entitlements = NoEntitlements,
    accountFunctions = NoAccountFunctions,
    purchases = { NoProPurchases },
    remotePlaylists = ProxyRemotePlaylistStore(),
    documents = documents,
    tabPdfWriter = tabPdfWriter,
    feedback = feedback,
    newAudioInput = newAudioInput,
    newAudioOutput = newAudioOutput,
    compactDatabase = {},
)

/** [clear] ends its `viewModelScope` (and calls `onCleared`); `ViewModel`'s own `clear` isn't public. */
class ViewModelLifetime(viewModel: ViewModel) {
    /** Holds the ViewModel, so [clear] can clear it */
    private val store = ViewModelStore().apply { put(KEY, viewModel) }

    /** Ends the ViewModel's `viewModelScope` and calls its `onCleared` */
    fun clear() = store.clear()

    private companion object {
        /** The key the ViewModel is stored under in [store] */
        const val KEY = "viewModel"
    }
}
