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
import com.gbros.tabslite.data.media.NowPlaying
import com.gbros.tabslite.data.media.NowPlayingSource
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The iOS app's [AppContainer], with the database in the app's Documents directory. Call once, at
 * app start, with the Swift implementations of the platform interfaces.
 *
 * @param purchases StoreKit subscriptions, given the container's app-wide scope
 * @param errorReporter where [ErrorReports] sends what it records (e.g. Sentry Cocoa), or null to
 * only log
 * @param metrics where [UsageMetrics] sends what it records, or null to only log
 * @param castTransport Google Cast, to show tabs on a TV ([com.gbros.tabslite.data.cast.BridgedCastTransport])
 */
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
        // Now Playing suggestions are Android only (iOS doesn't let apps read other apps' playback)
        nowPlayingSource = NoNowPlaying,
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
 * The iOS app's [AppContainer] for the edition without accounts ([Edition.FOSS], the `TabsLiteFoss`
 * target), with the database in the app's Documents directory. Call once, at app start, with the
 * Swift implementations of the platform interfaces it still needs.
 *
 * It reads tabs, songs, chord shapes and playlists shared with a link through the tabslite.com API
 * ([ProxyTabsBackend], [ProxyRemotePlaylistStore]) and searches ultimate-guitar.com, never Firebase.
 * Nobody signs in (the `No*` stand-ins in `data/NoAccounts.kt`), so there's no Pro, and nothing is
 * sent to an error reporter or metrics: [ErrorReports] and [UsageMetrics] only log.
 *
 * @param feedback where feedback written in the app goes; this edition's screens send feedback as
 * an email instead ([com.gbros.tabslite.ui.home.HomeUiState.sendsFeedbackByEmail])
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
    nowPlayingSource = NoNowPlaying,
    documents = documents,
    tabPdfWriter = tabPdfWriter,
    feedback = feedback,
    newAudioInput = newAudioInput,
    newAudioOutput = newAudioOutput,
    compactDatabase = {},
)

private object NoNowPlaying : NowPlayingSource {
    override fun hasAccess(): Boolean = false

    override val track: Flow<NowPlaying?> = flowOf(null)
}

/**
 * Holds a Kotlin ViewModel for as long as the Swift screen that uses it. [clear] ends its
 * `viewModelScope` (and calls `onCleared`), as Android does when a screen is closed; `ViewModel`'s
 * own `clear` isn't public.
 */
class ViewModelLifetime(viewModel: ViewModel) {
    private val store = ViewModelStore().apply { put(KEY, viewModel) }

    fun clear() = store.clear()

    private companion object {
        const val KEY = "viewModel"
    }
}
