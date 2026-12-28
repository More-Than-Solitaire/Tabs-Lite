package com.gbros.tabslite

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.Passkeys
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.SponsorshipSource
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.NoCastTransport
import com.gbros.tabslite.data.create
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.RemoteSavedSearchStore
import com.gbros.tabslite.data.sync.RemoteTagStore
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.DocumentFolders
import com.gbros.tabslite.utilities.ErrorReporter
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.MetricsSink
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.UsageMetrics

/**
 * Call once, at app start. A null [errorReporter] only logs. [purchases] and [castTransport] are null in
 * [Edition.FREE], which has no Pro to buy or cast with.
 */
fun createIosAppContainer(
    edition: Edition,
    backend: TabsBackend,
    auth: AccountAuth,
    googleSignIn: GoogleSignIn,
    passkeys: Passkeys,
    entitlements: EntitlementSource,
    sponsorships: SponsorshipSource,
    accountFunctions: AccountFunctions,
    purchases: ProPurchases?,
    remotePlaylists: RemotePlaylistStore,
    remoteTags: RemoteTagStore,
    remoteSavedSearches: RemoteSavedSearchStore,
    documents: DocumentFiles,
    folders: DocumentFolders,
    tabPdfWriter: TabPdfWriter,
    feedback: FeedbackSender,
    newAudioInput: () -> AudioInput,
    newAudioOutput: () -> AudioOutput,
    errorReporter: ErrorReporter?,
    metrics: MetricsSink?,
    castTransport: CastTransport?,
): AppContainer {
    errorReporter?.let { ErrorReports.reporter = it }
    metrics?.let { UsageMetrics.sink = it }
    return AppContainer(
        edition = edition,
        platform = AppPlatform.IOS,
        database = AppDatabase.create(),
        backend = backend,
        auth = auth,
        googleSignIn = googleSignIn,
        passkeys = passkeys,
        entitlements = entitlements,
        sponsorshipSource = sponsorships,
        accountFunctions = accountFunctions,
        purchases = { purchases ?: NoProPurchases },
        remotePlaylists = remotePlaylists,
        remoteTags = remoteTags,
        remoteSavedSearches = remoteSavedSearches,
        documents = documents,
        folders = folders,
        tabPdfWriter = tabPdfWriter,
        feedback = feedback,
        newAudioInput = newAudioInput,
        newAudioOutput = newAudioOutput,
        // the Android app clears cached tabs when storage is low; iOS doesn't (yet)
        compactDatabase = {},
        castTransport = castTransport ?: NoCastTransport,
    )
}
