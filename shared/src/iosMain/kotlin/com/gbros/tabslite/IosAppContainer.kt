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
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.create
import com.gbros.tabslite.data.media.NowPlaying
import com.gbros.tabslite.data.media.NowPlayingSource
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
 * @param errorReporter where [ErrorReports] and [UsageMetrics] send what they record (e.g. Sentry
 * Cocoa), or null to only log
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
    )
}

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
