package com.gbros.tabslite

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.gbros.tabslite.data.AppDatabase
import com.gbros.tabslite.data.NoAccountAuth
import com.gbros.tabslite.data.NoAccountFunctions
import com.gbros.tabslite.data.NoEntitlements
import com.gbros.tabslite.data.NoGoogleSignIn
import com.gbros.tabslite.data.NoProPurchases
import com.gbros.tabslite.data.proxy.ProxyRemotePlaylistStore
import com.gbros.tabslite.testing.FakeDocuments
import com.gbros.tabslite.testing.FakeMicrophone
import com.gbros.tabslite.testing.FakeSpeaker
import com.gbros.tabslite.testing.FakeTabPdfWriter
import com.gbros.tabslite.testing.FakeTabsBackend
import com.gbros.tabslite.utilities.FeedbackSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A tab screen's ViewModel as the iOS and tvOS apps build it, on their database and threads; the scenario tests run on Android's */
@OptIn(ExperimentalCoroutinesApi::class)
class AppleTabScreenTest {
    /** The tabs and chord shapes online */
    private val backend = FakeTabsBackend()

    /** The app, without accounts, as on Apple TV */
    private val app = AppContainer(
        edition = Edition.FOSS,
        platform = AppPlatform.APPLE_TV,
        database = Room.inMemoryDatabaseBuilder<AppDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build(),
        backend = backend,
        auth = NoAccountAuth,
        googleSignIn = NoGoogleSignIn,
        entitlements = NoEntitlements,
        accountFunctions = NoAccountFunctions,
        purchases = { NoProPurchases },
        remotePlaylists = ProxyRemotePlaylistStore(),
        remoteTags = null,
        remoteSavedSearches = null,
        documents = FakeDocuments(),
        tabPdfWriter = FakeTabPdfWriter(),
        feedback = FeedbackSender { _, _ -> false },
        newAudioInput = { FakeMicrophone() },
        newAudioOutput = { FakeSpeaker() },
        compactDatabase = {},
    )

    // nothing runs the main thread's queue while a test blocks it
    @BeforeTest
    fun useAnotherMainThread() = Dispatchers.setMain(Dispatchers.Default)

    @AfterTest
    fun close() {
        app.database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun aTabShowsItsChordsDiagrams() = runBlocking(Dispatchers.Default) {
        val tabId = backend.addTab(songName = "Creep", content = "[tab]{ch:G}When you were {ch:C}here before[/tab]").tabId
        backend.addChord("G", listOf(3, 0, 0, 0, 2, 3))
        backend.addChord("C", listOf(0, 1, 0, 2, 3, -1))
        val viewModel = IosViewModels(app).tab(tabId, openedWithInvite = false)
        val lifetime = ViewModelLifetime(viewModel)
        val shown = withTimeoutOrNull(15_000) { viewModel.state.first { it.chords.pinnedVariations.size == 2 } }
        val last = viewModel.state.value
        assertEquals(
            listOf("G", "C"),
            shown?.chords?.pinnedVariations?.map { it.chordId },
            "chords ${last.chordNames}, tuning ${last.chords.tuning}, instrument ${last.chords.instrument}, asked for ${backend.chordRequests}, loading ${last.loadingState}",
        )
        lifetime.clear()
    }
}
